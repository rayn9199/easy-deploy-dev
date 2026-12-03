package com.easy.deploy.core.support;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 测试用的示例项目
 */
public final class SampleProjects {

    private SampleProjects() {
    }

    public static void write(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    /**
     * 复杂 Maven 多模块项目：
     * shop（聚合，父 pom 为外部 spring-boot-starter-parent 或自带属性）
     * ├── shop-common        自定义资源目录 src/main/config，build-helper 增加源码目录 src/extra/java
     * ├── services（聚合）
     * │   └── order-service  依赖 shop-common；release=11；自定义 outputDirectory
     * └── shop-web           war，依赖 order-service，src/main/webapp
     */
    public static void createMavenMultiModule(Path root) throws IOException {
        write(root, "pom.xml", """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>demo</groupId>
                  <artifactId>shop</artifactId>
                  <version>1.0</version>
                  <packaging>pom</packaging>
                  <properties>
                    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
                    <maven.compiler.source>1.8</maven.compiler.source>
                    <maven.compiler.target>1.8</maven.compiler.target>
                    <extra.dir>src/extra/java</extra.dir>
                  </properties>
                  <modules>
                    <module>shop-common</module>
                    <module>services</module>
                  </modules>
                  <profiles>
                    <profile>
                      <id>web</id>
                      <modules><module>shop-web</module></modules>
                    </profile>
                  </profiles>
                </project>
                """);
        write(root, "shop-common/pom.xml", """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <parent><groupId>demo</groupId><artifactId>shop</artifactId><version>1.0</version></parent>
                  <artifactId>shop-common</artifactId>
                  <build>
                    <resources><resource><directory>src/main/config</directory></resource></resources>
                    <plugins>
                      <plugin>
                        <groupId>org.codehaus.mojo</groupId>
                        <artifactId>build-helper-maven-plugin</artifactId>
                        <executions>
                          <execution>
                            <goals><goal>add-source</goal></goals>
                            <configuration><sources><source>${project.basedir}/${extra.dir}</source></sources></configuration>
                          </execution>
                        </executions>
                      </plugin>
                    </plugins>
                  </build>
                </project>
                """);
        write(root, "shop-common/src/main/java/demo/common/Money.java", """
                package demo.common;
                public class Money {
                    public static String fmt(long cents) { return demo.extra.Extra.prefix() + (cents / 100); }
                    public static class Rounding { }
                }
                """);
        write(root, "shop-common/src/extra/java/demo/extra/Extra.java",
                "package demo.extra; public class Extra { public static String prefix() { return \"$\"; } }\n");
        write(root, "shop-common/src/main/config/app.properties", "currency=USD\n");
        write(root, "services/pom.xml", """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <parent><groupId>demo</groupId><artifactId>shop</artifactId><version>1.0</version></parent>
                  <artifactId>services</artifactId>
                  <packaging>pom</packaging>
                  <modules><module>order-service/pom.xml</module></modules>
                </project>
                """);
        write(root, "services/order-service/pom.xml", """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <parent><groupId>demo</groupId><artifactId>services</artifactId><version>1.0</version></parent>
                  <artifactId>order-service</artifactId>
                  <dependencies>
                    <dependency><groupId>${project.groupId}</groupId><artifactId>shop-common</artifactId><version>${project.version}</version></dependency>
                    <dependency><groupId>junit</groupId><artifactId>junit</artifactId><version>4.13.2</version><scope>test</scope></dependency>
                  </dependencies>
                  <build>
                    <outputDirectory>${project.build.directory}/custom-classes</outputDirectory>
                    <plugins>
                      <plugin>
                        <artifactId>maven-compiler-plugin</artifactId>
                        <configuration><release>11</release><parameters>true</parameters></configuration>
                      </plugin>
                    </plugins>
                  </build>
                </project>
                """);
        write(root, "services/order-service/src/main/java/demo/order/OrderService.java", """
                package demo.order;
                import demo.common.Money;
                public class OrderService {
                    public String total(long cents) {
                        Runnable r = new Runnable() { public void run() { } };
                        r.run();
                        return Money.fmt(cents);
                    }
                }
                """);
        write(root, "services/order-service/src/main/resources/mapper/OrderMapper.xml", "<mapper/>\n");
        write(root, "shop-web/pom.xml", """
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <parent><groupId>demo</groupId><artifactId>shop</artifactId><version>1.0</version></parent>
                  <artifactId>shop-web</artifactId>
                  <packaging>war</packaging>
                  <dependencies>
                    <dependency><groupId>demo</groupId><artifactId>order-service</artifactId><version>1.0</version></dependency>
                  </dependencies>
                </project>
                """);
        write(root, "shop-web/src/main/java/demo/web/OrderController.java", """
                package demo.web;
                public class OrderController {
                    public String show() { return new demo.order.OrderService().total(1234); }
                }
                """);
        write(root, "shop-web/src/main/webapp/WEB-INF/web.xml", "<web-app/>\n");
        write(root, "shop-web/src/main/webapp/js/app.js", "console.log(1);\n");
    }

    /**
     * 没有 pom.xml、只有 IDEA 配置的多模块项目：
     * app 模块依赖 core 模块和 lib/util.jar；模块输出目录继承项目的 out 目录
     */
    public static void createIdeaMultiModule(Path root) throws IOException {
        write(root, ".idea/modules.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <project version="4">
                  <component name="ProjectModuleManager">
                    <modules>
                      <module fileurl="file://$PROJECT_DIR$/core/core.iml" filepath="$PROJECT_DIR$/core/core.iml" />
                      <module fileurl="file://$PROJECT_DIR$/app/app.iml" filepath="$PROJECT_DIR$/app/app.iml" />
                    </modules>
                  </component>
                </project>
                """);
        write(root, ".idea/misc.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <project version="4">
                  <component name="ProjectRootManager" version="2" languageLevel="JDK_1_8" project-jdk-name="corretto-8" project-jdk-type="JavaSDK">
                    <output url="file://$PROJECT_DIR$/out" />
                  </component>
                </project>
                """);
        write(root, "core/core.iml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <module type="JAVA_MODULE" version="4">
                  <component name="NewModuleRootManager" inherit-compiler-output="true">
                    <content url="file://$MODULE_DIR$">
                      <sourceFolder url="file://$MODULE_DIR$/src" isTestSource="false" />
                      <sourceFolder url="file://$MODULE_DIR$/res" type="java-resource" />
                      <sourceFolder url="file://$MODULE_DIR$/test" isTestSource="true" />
                    </content>
                    <orderEntry type="inheritedJdk" />
                    <orderEntry type="sourceFolder" forTests="false" />
                  </component>
                </module>
                """);
        write(root, "core/src/demo/core/Greeter.java",
                "package demo.core; public class Greeter { public String hi() { return \"hi\"; } }\n");
        write(root, "core/res/core.properties", "a=1\n");
        write(root, "app/app.iml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <module type="JAVA_MODULE" version="4">
                  <component name="NewModuleRootManager" LANGUAGE_LEVEL="JDK_11">
                    <output url="file://$MODULE_DIR$/build/classes" />
                    <content url="file://$MODULE_DIR$">
                      <sourceFolder url="file://$MODULE_DIR$/src/main/java" isTestSource="false" />
                    </content>
                    <orderEntry type="jdk" jdkName="11" jdkType="JavaSDK" />
                    <orderEntry type="module" module-name="core" />
                    <orderEntry type="module-library">
                      <library>
                        <CLASSES><root url="jar://$MODULE_DIR$/../lib/util.jar!/" /></CLASSES>
                      </library>
                    </orderEntry>
                  </component>
                </module>
                """);
        write(root, "app/src/main/java/demo/app/App.java", """
                package demo.app;
                public class App {
                    public String run() { return new demo.core.Greeter().hi(); }
                }
                """);
    }
}
