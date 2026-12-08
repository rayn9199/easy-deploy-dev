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

:: 检查 Java 版本（必须为主版本 21 及以上，否则 javac 无法编译 Java 21 语法、jpackage 也不存在）
echo [1/4] 检查 Java 版本...
java -version
if errorlevel 1 (
    echo 错误：找不到 Java 21
    if not defined CI pause
    exit /b 1
)
set JAVA_VER=
for /f "tokens=3" %%j in ('java -version 2^>^&1 ^| findstr /i /c:"version"') do set JAVA_VER=%%~j
if not defined JAVA_VER (
    echo 错误：无法识别 Java 版本
    if not defined CI pause
    exit /b 1
)
for /f "tokens=1 delims=." %%m in ("%JAVA_VER%") do set JAVA_MAJOR=%%m
if %JAVA_MAJOR% LSS 21 (
    echo 错误：需要 JDK 21 或更高版本，但当前 JAVA_HOME 指向 %JAVA_VER%。请设置 JAVA_HOME 为 JDK 21 的安装路径。
    if not defined CI pause
    exit /b 1
)

:: 从 pom 读取版本号（与 Maven 项目保持一致）
:: help:evaluate 失败时（如镜像仓库无法解析 maven-help-plugin）会输出错误文本，
:: 必须用 findstr 过滤出合法版本号，否则垃圾内容会被带进 jpackage 参数
echo.
echo [2/4] 读取项目版本号...
set APP_VERSION=
for /f "delims=" %%v in ('call mvn -q help:evaluate -Dexpression=project.version -DforceStdout 2^>nul ^| findstr /r /c:"^[0-9][0-9A-Za-z._-]*$"') do set APP_VERSION=%%v
if not defined APP_VERSION (
    echo 警告：无法从 Maven 读取版本号，使用默认值 0.1
    set APP_VERSION=0.1
)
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
if not exist "easy-deploy-app\target\easy-deploy-%APP_VERSION%.jar" (
    echo 错误：找不到 easy-deploy-app\target\easy-deploy-%APP_VERSION%.jar（版本号读取有误，请检查 mvn help:evaluate 是否可用）
    if not defined CI pause
    exit /b 1
)
if exist "%~dp0EasyDeploy" (
    echo 删除旧的打包目录...
    rmdir /s /q "%~dp0EasyDeploy"
)

:: 执行 jpackage
call jpackage --type app-image ^
    --name EasyDeploy ^
    --input easy-deploy-app\target ^
    --main-jar easy-deploy-%APP_VERSION%.jar ^
    --main-class org.springframework.boot.loader.launch.JarLauncher ^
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
