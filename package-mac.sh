#!/usr/bin/env bash
# EasyDeploy macOS 打包脚本：用 jpackage 生成 EasyDeploy.app（内嵌 JRE），可选生成 dmg
#
# 用法：
#   ./package-mac.sh            生成 EasyDeploy.app
#   ./package-mac.sh dmg        生成 EasyDeploy-0.1.dmg
#
# 需要 JDK 21+（jpackage 随 JDK 提供）和 Maven。
# 可以用 JAVA_HOME 指定 JDK；不指定时使用 /usr/libexec/java_home -v 21 找到的 JDK。
set -euo pipefail

cd "$(dirname "$0")"
ROOT_DIR="$(pwd)"
APP_NAME="EasyDeploy"
MAIN_CLASS="org.springframework.boot.loader.launch.JarLauncher"
TYPE="app-image"
if [[ "${1:-}" == "dmg" ]]; then
    TYPE="dmg"
fi

echo "========================================"
echo "EasyDeploy macOS 打包脚本"
echo "========================================"

if [[ "$(uname -s)" != "Darwin" ]]; then
    echo "错误：此脚本只能在 macOS 上运行（Windows 请使用 package-exe.bat）"
    exit 1
fi

# [1/4] JDK
echo "[1/4] 检查 Java 版本..."
if [[ -z "${JAVA_HOME:-}" ]]; then
    JAVA_HOME="$(/usr/libexec/java_home -v 21+ 2>/dev/null || true)"
fi
if [[ -z "${JAVA_HOME:-}" || ! -x "$JAVA_HOME/bin/jpackage" ]]; then
    echo "错误：找不到 JDK 21+（需要其中的 jpackage）。请安装 JDK 21，或设置 JAVA_HOME"
    exit 1
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
java -version
JAVA_MAJOR="$(java -version 2>&1 | sed -nE 's/.*version "([0-9]+).*/\1/p' | head -n 1)"
if [[ -z "$JAVA_MAJOR" || "$JAVA_MAJOR" -lt 21 ]]; then
    echo "错误：需要 JDK 21 或更高版本，当前为 ${JAVA_MAJOR:-未知}。请设置 JAVA_HOME 为 JDK 21 的安装路径"
    exit 1
fi

# [2/4] Maven
echo
echo "[2/4] Maven 清理打包..."
if command -v mvn >/dev/null 2>&1; then
    MVN=mvn
elif [[ -x /opt/homebrew/bin/mvn ]]; then
    MVN=/opt/homebrew/bin/mvn
elif [[ -x /usr/local/bin/mvn ]]; then
    MVN=/usr/local/bin/mvn
else
    echo "错误：找不到 mvn。请安装 Maven（例如 brew install maven）"
    exit 1
fi

# 从 pom 读取版本号（与 Maven 项目保持一致）
# help:evaluate 失败时（如镜像仓库无法解析 maven-help-plugin）会输出错误文本，
# 必须用 grep 过滤出合法版本号，否则垃圾内容会被带进 jpackage 参数
APP_VERSION="$("$MVN" -q help:evaluate -Dexpression=project.version -DforceStdout 2>/dev/null | grep -E '^[0-9][0-9A-Za-z._-]*$' | tail -n 1 || true)"
if [[ -z "$APP_VERSION" ]]; then
    echo "警告：无法从 Maven 读取版本号，使用默认值 0.1"
    APP_VERSION="0.1"
fi
MAIN_JAR="easy-deploy-${APP_VERSION}.jar"
echo "版本号：$APP_VERSION"

"$MVN" clean package -DskipTests

if [[ ! -f "$ROOT_DIR/easy-deploy-app/target/$MAIN_JAR" ]]; then
    echo "错误：找不到 easy-deploy-app/target/$MAIN_JAR（版本号读取有误，请检查 mvn help:evaluate 是否可用）"
    exit 1
fi

# [3/4] 图标：从 app_icon.png 生成 .icns
echo
echo "[3/4] 生成应用图标..."
ICON_PNG="$ROOT_DIR/easy-deploy-app/src/main/resources/icons/app_icon.png"
BUILD_DIR="$ROOT_DIR/target/package-mac"
ICONSET="$BUILD_DIR/app_icon.iconset"
ICNS="$BUILD_DIR/app_icon.icns"
rm -rf "$BUILD_DIR"
mkdir -p "$ICONSET"
for size in 16 32 128 256 512; do
    sips -z $size $size "$ICON_PNG" --out "$ICONSET/icon_${size}x${size}.png" >/dev/null
    double=$((size * 2))
    sips -z $double $double "$ICON_PNG" --out "$ICONSET/icon_${size}x${size}@2x.png" >/dev/null
done
ICON_ARGS=()
if iconutil -c icns "$ICONSET" -o "$ICNS" 2>/dev/null; then
    ICON_ARGS=(--icon "$ICNS")
else
    echo "警告：生成 .icns 失败，使用默认图标"
fi

# [4/4] jpackage
echo
echo "[4/4] 使用 jpackage 创建 $TYPE..."
INPUT_DIR="$BUILD_DIR/input"
mkdir -p "$INPUT_DIR"
cp "$ROOT_DIR/easy-deploy-app/target/$MAIN_JAR" "$INPUT_DIR/"

OUTPUT_DIR="$ROOT_DIR/dist"
mkdir -p "$OUTPUT_DIR"
rm -rf "$OUTPUT_DIR/$APP_NAME.app" "$OUTPUT_DIR/$APP_NAME-$APP_VERSION.dmg"

jpackage --type "$TYPE" \
    --name "$APP_NAME" \
    --input "$INPUT_DIR" \
    --main-jar "$MAIN_JAR" \
    --main-class "$MAIN_CLASS" \
    --app-version "$APP_VERSION" \
    --dest "$OUTPUT_DIR" \
    --mac-package-identifier com.easy.deploy \
    --java-options "-Dfile.encoding=UTF-8" \
    ${ICON_ARGS[@]+"${ICON_ARGS[@]}"}

echo
echo "========================================"
echo "打包成功完成!"
if [[ "$TYPE" == "dmg" ]]; then
    echo "DMG 位置：$OUTPUT_DIR/$APP_NAME-$APP_VERSION.dmg"
else
    echo "APP 位置：$OUTPUT_DIR/$APP_NAME.app"
fi
echo "数据目录：~/Library/Application Support/$APP_NAME（setting.db、logs、打包输出）"
echo "========================================"
