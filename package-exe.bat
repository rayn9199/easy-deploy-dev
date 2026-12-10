@echo off
chcp 65001 >nul
setlocal

echo ========================================
echo EasyDeploy EXE packaging script
echo ========================================
echo.

:: JAVA_HOME / MAVEN_HOME: use environment variables if set, otherwise fall back to default paths
if not defined JAVA_HOME set JAVA_HOME=C:\Program Files\Java\jdk-21
if not defined MAVEN_HOME set MAVEN_HOME=D:\software\apache-maven-3.6.3
set PATH=%JAVA_HOME%\bin;%MAVEN_HOME%\bin;%PATH%

:: Check Java version (must be major version 21 or above; otherwise javac cannot compile Java 21 syntax and jpackage does not exist)
echo [1/4] Checking Java version...
java -version
if errorlevel 1 (
    echo Error: Java 21 not found
    if not defined CI pause
    exit /b 1
)
set JAVA_VER=
for /f "tokens=3" %%j in ('java -version 2^>^&1 ^| findstr /i /c:"version"') do set JAVA_VER=%%~j
if not defined JAVA_VER (
    echo Error: unable to detect Java version
    if not defined CI pause
    exit /b 1
)
for /f "tokens=1 delims=." %%m in ("%JAVA_VER%") do set JAVA_MAJOR=%%m
if %JAVA_MAJOR% LSS 21 (
    echo Error: JDK 21 or higher is required, but current JAVA_HOME points to %JAVA_VER%. Please set JAVA_HOME to the JDK 21 installation path.
    if not defined CI pause
    exit /b 1
)

:: Read version number from pom (keep consistent with the Maven project)
:: If help:evaluate fails (e.g. the mirror repo cannot resolve maven-help-plugin), it outputs error text,
:: so we must filter with findstr for a valid version number, otherwise garbage content will be passed into jpackage arguments
echo.
echo [2/4] Reading project version...
set APP_VERSION=
for /f "delims=" %%v in ('call mvn -q help:evaluate -Dexpression=project.version -DforceStdout 2^>nul ^| findstr /r /c:"^[0-9][0-9A-Za-z._-]*$"') do set APP_VERSION=%%v
if not defined APP_VERSION (
    echo Warning: unable to read version from Maven, using default 0.1
    set APP_VERSION=0.1
)
echo Version: %APP_VERSION%

:: Maven clean package
echo.
echo [3/4] Maven clean package...
call mvn clean package -DskipTests
if errorlevel 1 (
    echo Error: Maven package failed
    if not defined CI pause
    exit /b 1
)

:: Remove old packaging results
echo.
echo [4/4] Creating EXE with jpackage...
if not exist "easy-deploy-app\target\easy-deploy-%APP_VERSION%.jar" (
    echo Error: easy-deploy-app\target\easy-deploy-%APP_VERSION%.jar not found, version detection failed, please check whether mvn help:evaluate works
    if not defined CI pause
    exit /b 1
)
if exist "%~dp0EasyDeploy" (
    echo Removing old packaging directory...
    rmdir /s /q "%~dp0EasyDeploy"
)

:: Stage only the main jar into a clean input dir; otherwise everything under target
:: (classes, test-classes, maven-status, ...) would be copied into the app image
set JP_INPUT=%~dp0jpackage-input
if exist "%JP_INPUT%" rmdir /s /q "%JP_INPUT%"
mkdir "%JP_INPUT%"
copy /y "easy-deploy-app\target\easy-deploy-%APP_VERSION%.jar" "%JP_INPUT%" >nul

:: The jar is a Spring Boot fat jar: application classes live under BOOT-INF/classes,
:: so the main class must be Spring Boot's JarLauncher, which loads Start-Class from the manifest
call jpackage --type app-image ^
    --name EasyDeploy ^
    --input "%JP_INPUT%" ^
    --main-jar easy-deploy-%APP_VERSION%.jar ^
    --main-class org.springframework.boot.loader.launch.JarLauncher ^
    --app-version %APP_VERSION% ^
    --java-options "-Dfile.encoding=UTF-8" ^
    --icon easy-deploy-app\src\main\resources\icons\app_icon.ico
set JP_EXIT=%ERRORLEVEL%
rmdir /s /q "%JP_INPUT%"
if not "%JP_EXIT%"=="0" (
    echo Error: jpackage packaging failed
    if not defined CI pause
    exit /b 1
)

echo.
echo ========================================
echo Packaging completed successfully!
echo EXE location: %~dp0EasyDeploy\EasyDeploy.exe
echo ========================================
echo.
if not defined CI pause
