package com.easy.deploy.core.ssh;

import com.jcraft.jsch.ChannelDirectTCPIP;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SocketFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.net.Socket;
import java.net.UnknownHostException;

/**
 * 经跳板会话的 direct-tcpip 通道构造 Socket 流。
 * JSch 只通过该工厂取流；返回的 Socket 仅作占位（JSch 设置超时等属性用）。
 * 通道数据经管道流双向转发，JSch 关闭会话时由外层负责通道回收。
 */
class DirectTcpipSocketFactory implements SocketFactory {

    private final Session jumpSession;
    private final int connectTimeoutMs;

    private ChannelDirectTCPIP channel;
    private InputStream in;
    private OutputStream out;

    DirectTcpipSocketFactory(Session jumpSession, int connectTimeoutMs) {
        this.jumpSession = jumpSession;
        this.connectTimeoutMs = connectTimeoutMs;
    }

    @Override
    public Socket createSocket(String targetHost, int targetPort) throws IOException, UnknownHostException {
        try {
            channel = (ChannelDirectTCPIP) jumpSession.openChannel("direct-tcpip");
            channel.setHost(targetHost);
            channel.setPort(targetPort);
            // 远端->本地：JSch 读 in；本地->远端：JSch 写 out
            PipedInputStream remoteToLocal = new PipedInputStream();
            PipedOutputStream remoteToLocalSink = new PipedOutputStream(remoteToLocal);
            PipedInputStream localToRemote = new PipedInputStream();
            PipedOutputStream localToRemoteSink = new PipedOutputStream(localToRemote);
            channel.setOutputStream(remoteToLocalSink);
            channel.setInputStream(localToRemote);
            this.in = remoteToLocal;
            this.out = localToRemoteSink;
            channel.connect(connectTimeoutMs);
            return new Socket();
        } catch (JSchException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    @Override
    public InputStream getInputStream(Socket socket) {
        return in;
    }

    @Override
    public OutputStream getOutputStream(Socket socket) {
        return out;
    }

    /**
     * 关闭 direct-tcpip 通道（跳板会话由 JumpLinkedSession 统一回收）
     */
    void closeChannel() {
        if (channel != null && channel.isConnected()) {
            channel.disconnect();
        }
    }
}
