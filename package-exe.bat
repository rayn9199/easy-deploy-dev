@echo off
chcp 65001 >nul
setlocal

echo ========================================
echo EasyDeploy EXE 打包脚本
echo ========================================
echo.

:: JAVA_HOME / MAVEN_HOME：环境变量优先，未设置时使用默认路径
if not defined JAVA_HOME set JAVA_HOME=C:\Program Files\Java\jdk-21
if not defined MAVEN_HOME set MAVEN_HOME=D:\software\apache-maven-3.6.3
set PATH=%JAVA_HOME%\bin;%MAVEN_HOME%\bin;%PATH%

:: 检查 Java 版本
echo [1/4] 检查 Java 版本...
java -version
if errorlevel 1 (
    echo 错误：找不到 Java 21
    if not defined CI pause
    exit /b 1
)

:: 从 pom 读取版本号（与 Maven 项目保持一致）
echo.
echo [2/4] 读取项目版本号...
set APP_VERSION=
for /f "delims=" %%v in ('call mvn -q help:evaluate -Dexpression=project.version -DforceStdout 2^>nul') do set APP_VERSION=%%v
if not defined APP_VERSION set APP_VERSION=0.1
echo 版本号：%APP_VERSION%

:: Maven 清理打包
echo.
echo [3/4] Maven 清理打包...
call mvn clean package -DskipTests
if errorlevel 1 (
    echo 错误：Maven 打包失败
    if not defined CI pause
    exit /b 1
)

:: 删除旧的打包结果
echo.
echo [4/4] 使用 jpackage 创建 EXE...
if exist "%~dp0EasyDeploy" (
    echo 删除旧的打包目录...
    rmdir /s /q "%~dp0EasyDeploy"
)

:: 执行 jpackage
call jpackage --type app-image ^
    --name EasyDeploy ^
    --input easy-deploy-app\target ^
    --main-jar easy-deploy-%APP_VERSION%.jar ^
    --main-class com.easy.deploy.EasyDeployApplication ^
    --app-version %APP_VERSION% ^
    --java-options "-Dfile.encoding=UTF-8" ^
    --icon easy-deploy-app\src\main\resources\icons\app_icon.ico

if errorlevel 1 (
    echo 错误：jpackage 打包失败
    if not defined CI pause
    exit /b 1
)

echo.
echo ========================================
echo 打包成功完成!
echo EXE 位置：%~dp0EasyDeploy\EasyDeploy.exe
echo ========================================
echo.
if not defined CI pause
