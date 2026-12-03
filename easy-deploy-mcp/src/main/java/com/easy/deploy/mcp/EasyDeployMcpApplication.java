package com.easy.deploy.mcp;

import com.easy.deploy.core.i18n.LanguageSettings;
import com.easy.deploy.core.util.AppPaths;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.jdbc.JdbcRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;

/**
 * EasyDeploy MCP Server 入口
 * 以 stdio 方式向 AI Agent 暴露部署能力
 */
@SpringBootApplication(scanBasePackages = "com.easy.deploy", exclude = {
    DataSourceAutoConfiguration.class,
    JdbcRepositoriesAutoConfiguration.class
})
public class EasyDeployMcpApplication {

    public static void main(String[] args) {
        // MCP 客户端启动时的工作目录不固定，与桌面端使用同一套数据目录规则
        AppPaths.applySpringDefaults("easy-deploy-mcp.log");
        // 与桌面端使用同一个语言设置；工具说明、返回给 Agent 的文字和日志都使用该语言
        LanguageSettings.applyAtStartup();
        SpringApplication app = new SpringApplication(EasyDeployMcpApplication.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.run(args);
    }
}
