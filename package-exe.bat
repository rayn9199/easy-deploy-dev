@echo off
chcp 65001 >nul
setlocal

echo ========================================
echo EasyDeploy EXE 打包脚本
echo ========================================
echo.

:: 设置 JAVA_HOME 和 PATH
set JAVA_HOME=C:\Program Files\Java\jdk-21
set PATH=%JAVA_HOME%\bin;%PATH%

:: 设置 Maven 路径
set MAVEN_HOME=D:\software\apache-maven-3.6.3
set PATH=%MAVEN_HOME%\bin;%PATH%

:: 检查 Java 版本
echo [1/3] 检查 Java 版本...
java -version
if errorlevel 1 (
    echo 错误：找不到 Java 21
    pause
    exit /b 1
)

:: Maven 清理打包
echo.
echo [2/3] Maven 清理打包...
call mvn clean package -DskipTests
if errorlevel 1 (
    echo 错误：Maven 打包失败
    pause
    exit /b 1
)

:: 删除旧的打包结果
echo.
echo [3/3] 使用 jpackage 创建 EXE...
if exist "%~dp0EasyDeploy" (
    echo 删除旧的打包目录...
    rmdir /s /q "%~dp0EasyDeploy"
)

:: 执行 jpackage
call jpackage --type app-image ^
    --name EasyDeploy ^
    --input easy-deploy-app\target ^
    --main-jar easy-deploy-0.1.jar ^
    --main-class com.easy.deploy.EasyDeployApplication ^
    --app-version 0.1 ^
    --icon easy-deploy-app\src\main\resources\icons\app_icon.ico

if errorlevel 1 (
    echo 错误：jpackage 打包失败
    pause
    exit /b 1
)

echo.
echo ========================================
echo 打包成功完成!
echo EXE 位置：%~dp0EasyDeploy\EasyDeploy.exe
echo ========================================
echo.
pause
