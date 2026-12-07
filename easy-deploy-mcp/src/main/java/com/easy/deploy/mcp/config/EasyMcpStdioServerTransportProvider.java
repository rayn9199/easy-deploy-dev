package com.easy.deploy.mcp.config;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.JSONRPCMessage;
import io.modelcontextprotocol.spec.McpServerSession;
import io.modelcontextprotocol.spec.McpServerTransport;
import io.modelcontextprotocol.spec.McpServerTransportProvider;
import io.modelcontextprotocol.util.Assert;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/**
 * 线程安全版 stdio 传输层
 *
 * 适配自 MCP Java SDK 的 StdioServerTransportProvider（Apache License 2.0），
 * 修复两个问题：
 * 1. 多个工具并行执行时，响应并发 tryEmitNext 触发 FAIL_NON_SERIALIZED 导致
 *    "Failed to enqueue message" 响应丢失 —— 改为加锁串行发射；
 * 2. stdin 解码由平台默认字符集改为显式 UTF-8（JSON-RPC over stdio 协议要求），
 *    避免中文参数在非 UTF-8 默认字符集环境下乱码。
 */
public class EasyMcpStdioServerTransportProvider implements McpServerTransportProvider {

    private static final Logger logger = LoggerFactory.getLogger(EasyMcpStdioServerTransportProvider.class);

    private final McpJsonMapper jsonMapper;

    private final InputStream inputStream;

    private final OutputStream outputStream;

    private McpServerSession session;

    private final AtomicBoolean isClosing = new AtomicBoolean(false);

    private final Sinks.One<Void> inboundReady = Sinks.one();

    public EasyMcpStdioServerTransportProvider(McpJsonMapper jsonMapper, InputStream inputStream,
                                               OutputStream outputStream) {
        Assert.notNull(jsonMapper, "The McpJsonMapper can not be null");
        Assert.notNull(inputStream, "The InputStream can not be null");
        Assert.notNull(outputStream, "The OutputStream can not be null");
        this.jsonMapper = jsonMapper;
        this.inputStream = inputStream;
        this.outputStream = outputStream;
    }

    @Override
    public void setSessionFactory(McpServerSession.Factory sessionFactory) {
        // stdio 连接只创建一个会话
        var transport = new StdioMcpSessionTransport();
        this.session = sessionFactory.create(transport);
        transport.initProcessing();
    }

    @Override
    public Mono<Void> notifyClients(String method, Object params) {
        if (this.session == null) {
            return Mono.error(new McpError("No session to close"));
        }
        return this.session.sendNotification(method, params)
                .doOnError(e -> logger.error("Failed to send notification: {}", e.getMessage()));
    }

    @Override
    public Mono<Void> closeGracefully() {
        if (this.session == null) {
            return Mono.empty();
        }
        return this.session.closeGracefully();
    }

    /**
     * stdio 会话传输实现
     */
    private class StdioMcpSessionTransport implements McpServerTransport {

        private final Sinks.Many<JSONRPCMessage> inboundSink;

        private final Sinks.Many<JSONRPCMessage> outboundSink;

        /**
         * 出站发射锁：unicast sink 不支持多线程并发 tryEmitNext，
         * 并发发射会失败丢响应，这里串行化所有出站发射
         */
        private final Object outboundEmitLock = new Object();

        private final AtomicBoolean isStarted = new AtomicBoolean(false);

        private final Scheduler inboundScheduler;

        private final Scheduler outboundScheduler;

        private final Sinks.One<Void> outboundReady = Sinks.one();

        StdioMcpSessionTransport() {
            this.inboundSink = Sinks.many().unicast().onBackpressureBuffer();
            this.outboundSink = Sinks.many().unicast().onBackpressureBuffer();
            this.inboundScheduler = Schedulers.fromExecutorService(Executors.newSingleThreadExecutor(),
                    "stdio-inbound");
            this.outboundScheduler = Schedulers.fromExecutorService(Executors.newSingleThreadExecutor(),
                    "stdio-outbound");
        }

        @Override
        public Mono<Void> sendMessage(McpSchema.JSONRPCMessage message) {
            return Mono.zip(inboundReady.asMono(), outboundReady.asMono()).then(Mono.defer(() -> {
                synchronized (outboundEmitLock) {
                    if (outboundSink.tryEmitNext(message).isSuccess()) {
                        return Mono.empty();
                    }
                    return Mono.error(new RuntimeException("Failed to enqueue message"));
                }
            }));
        }

        @Override
        public <T> T unmarshalFrom(Object data, TypeRef<T> typeRef) {
            return jsonMapper.convertValue(data, typeRef);
        }

        @Override
        public Mono<Void> closeGracefully() {
            return Mono.fromRunnable(() -> {
                isClosing.set(true);
                logger.debug("Session transport closing gracefully");
                inboundSink.tryEmitComplete();
            });
        }

        @Override
        public void close() {
            isClosing.set(true);
            logger.debug("Session transport closed");
        }

        private void initProcessing() {
            handleIncomingMessages();
            startInboundProcessing();
            startOutboundProcessing();
        }

        private void handleIncomingMessages() {
            this.inboundSink.asFlux().flatMap(message -> session.handle(message)).doOnTerminate(() -> {
                // 出站处理在完成时释放其调度器
                this.outboundSink.tryEmitComplete();
                this.inboundScheduler.dispose();
            }).subscribe();
        }

        /**
         * 启动入站处理线程：从 stdin 按行读取 JSON-RPC 消息（显式 UTF-8 解码）
         */
        private void startInboundProcessing() {
            if (isStarted.compareAndSet(false, true)) {
                this.inboundScheduler.schedule(() -> {
                    inboundReady.tryEmitValue(null);
                    try {
                        Reader stdinReader = new InputStreamReader(inputStream, StandardCharsets.UTF_8);
                        BufferedReader reader = new BufferedReader(stdinReader);
                        while (!isClosing.get()) {
                            try {
                                String line = reader.readLine();
                                if (line == null || isClosing.get()) {
                                    break;
                                }
                                logger.debug("Received JSON message: {}", line);
                                try {
                                    McpSchema.JSONRPCMessage message = McpSchema.deserializeJsonRpcMessage(
                                            jsonMapper, line);
                                    if (!this.inboundSink.tryEmitNext(message).isSuccess()) {
                                        break;
                                    }
                                } catch (Exception e) {
                                    logIfNotClosing("Error processing inbound message", e);
                                    break;
                                }
                            } catch (IOException e) {
                                logIfNotClosing("Error reading from stdin", e);
                                break;
                            }
                        }
                    } catch (Exception e) {
                        logIfNotClosing("Error in inbound processing", e);
                    } finally {
                        isClosing.set(true);
                        if (session != null) {
                            session.close();
                        }
                        inboundSink.tryEmitComplete();
                    }
                });
            }
        }

        /**
         * 启动出站处理线程：把 JSON-RPC 消息序列化后写入 stdout
         */
        private void startOutboundProcessing() {
            Function<Flux<JSONRPCMessage>, Flux<JSONRPCMessage>> outboundConsumer = messages -> messages
                    .doOnSubscribe(subscription -> outboundReady.tryEmitValue(null))
                    .publishOn(outboundScheduler)
                    .handle((message, sink) -> {
                        if (message != null && !isClosing.get()) {
                            try {
                                String jsonMessage = jsonMapper.writeValueAsString(message);
                                // 按协议转义消息中的换行符
                                jsonMessage = jsonMessage.replace("\r\n", "\\n")
                                        .replace("\n", "\\n")
                                        .replace("\r", "\\n");
                                synchronized (outputStream) {
                                    outputStream.write(jsonMessage.getBytes(StandardCharsets.UTF_8));
                                    outputStream.write("\n".getBytes(StandardCharsets.UTF_8));
                                    outputStream.flush();
                                }
                                sink.next(message);
                            } catch (IOException e) {
                                if (!isClosing.get()) {
                                    logger.error("Error writing message", e);
                                    sink.error(new RuntimeException(e));
                                } else {
                                    logger.debug("Stream closed during shutdown", e);
                                }
                            }
                        } else if (isClosing.get()) {
                            sink.complete();
                        }
                    })
                    .doOnComplete(() -> {
                        isClosing.set(true);
                        outboundScheduler.dispose();
                    })
                    .doOnError(e -> {
                        if (!isClosing.get()) {
                            logger.error("Error in outbound processing", e);
                            isClosing.set(true);
                            outboundScheduler.dispose();
                        }
                    })
                    .map(msg -> (JSONRPCMessage) msg);

            outboundConsumer.apply(outboundSink.asFlux()).subscribe();
        }

        private void logIfNotClosing(String message, Exception e) {
            if (!isClosing.get()) {
                logger.error(message, e);
            }
        }

    }

}
