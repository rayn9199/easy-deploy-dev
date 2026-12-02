package com.easy.deploy;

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
        Application.launch(JavaFxApplication.class, args);
    }
}
