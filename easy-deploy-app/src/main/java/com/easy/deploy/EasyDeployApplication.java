package com.easy.deploy;

import com.easy.deploy.core.i18n.LanguageSettings;
import com.easy.deploy.core.util.AppPaths;
import javafx.application.Application;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.jdbc.JdbcRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;

/**
 * Spring Boot + JavaFX 应用程序入口
 */
@SpringBootApplication(exclude = {
    DataSourceAutoConfiguration.class,
    JdbcRepositoriesAutoConfiguration.class
})
// 确保扫描所有子包
public class EasyDeployApplication {

    public static void main(String[] args) {
        // macOS 从 Finder 启动 .app 时工作目录是只读的 /，数据库和日志改放到用户数据目录
        AppPaths.applySpringDefaults("easy-deploy.log");
        // 语言设置要在 Spring 和 JavaFX 启动前生效：启动日志、对话框按钮也使用选定的语言
        LanguageSettings.applyAtStartup();
        Application.launch(JavaFxApplication.class, args);
    }
}
