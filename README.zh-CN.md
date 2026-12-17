# EasyDeploy

[English](README.md) | 简体中文

EasyDeploy 是一个轻量级的部署工具，主要用于管理代码仓库、服务器配置和部署流程。项目包含两种形态：

- **EasyDeploy 桌面端**：基于 Spring Boot + JavaFX 的图形化应用，选文件→选服务器→一键发布，自动备份、可回滚
- **EasyDeploy MCP Server**：把部署能力通过 MCP 协议暴露给 Claude Code 等 AI Agent，带安全带设计（预演、备份、回滚、审计）

两种形态共享同一个本地配置库（`setting.db`）：桌面端配好服务器，AI Agent 立即可用。

## 功能特性

- **仓库管理**：支持 Git 和 SVN 仓库的配置和管理
- **服务器管理**：支持多环境服务器配置和管理，可同时向多台服务器发布
- **部署功能**：支持文件部署和热部署，单台服务器内多连接并发上传（默认 4，可配）
- **登录方式**：服务器支持密码或 SSH 私钥（可带口令）登录；首次连接的新主机指纹确认一次后记住（TOFU），指纹变更会被拒绝
- **增量同步**：上传前与远程比对（大小+mtime+MD5），只传变更文件
- **部署钩子**：支持部署前置（本地执行）/后置（远程执行）命令，超时可控
- **备份管理**：自动创建备份，支持整任务或按文件回滚；该次部署新增的文件回滚时会删除；过期备份自动清理（默认保留 30 天且每台服务器至少保留最近 10 次，可配）
- **凭证管理**：AES/GCM 加密存储，密钥为每台机器首次启动时独立生成，旧格式密文自动迁移
- **MCP Server**：7 个 MCP 工具，支持 dry-run 预演、路径黑名单、全量操作审计
- **导入导出**：支持仓库配置和服务器配置的导入导出
- **编译变更的 Java 文件**：右键文件选择“编译”。支持 Maven 多模块项目、只有 IDEA 配置的项目和 `src` + `lib` 结构的普通项目，见[支持的项目结构](#支持的项目结构)
- **Windows 和 macOS**：桌面端、编译、钩子和打包脚本在两个系统上都可以使用。Linux 也能用，但测试较少
- **简体中文和英文**：界面、发布和编译消息、日志文件和 MCP Server 都使用选定的语言，见[界面语言](#界面语言)

## 系统要求

- 运行 EasyDeploy 需要 Java 21 或更高版本
- 构建 EasyDeploy 需要 Maven 3.6+
- 在应用内编译 Maven 项目时，本机需要安装 `mvn`。查找顺序：项目的 Maven Wrapper（`mvnw`）、`MAVEN_HOME`、`PATH`、Homebrew（`/opt/homebrew/bin`、`/usr/local/bin`）、IntelliJ IDEA 自带的 Maven。可以用 `-Deasy.deploy.mvn=/path/to/mvn` 指定

## 快速开始

### 1. 克隆项目

```bash
git clone https://github.com/rayn9199/easy-deploy-dev.git
cd easy-deploy-dev
```

### 2. 编译项目

```bash
mvn clean compile
```

### 3. 运行桌面端

```bash
mvn spring-boot:run -pl easy-deploy-app
```

或打包后运行：

```bash
mvn package
java -jar easy-deploy-app/target/easy-deploy-0.1.jar
```

Windows 下也可使用 `package-exe.bat` 通过 jpackage 生成免安装 EXE（内嵌 JRE）。

macOS 下使用 `package-mac.sh` 通过 jpackage 生成 `dist/EasyDeploy.app`（内嵌 JRE），执行 `./package-mac.sh dmg` 生成 `.dmg`。
脚本使用 `JAVA_HOME`，没有设置时使用 `/usr/libexec/java_home` 找到的 JDK 21。
生成的应用没有签名，第一次打开时请在访达中右键点击它，选择“打开”。

桌面端已内置 Inter、Noto Sans SC 和 JetBrains Mono 字体，打包后的 EXE/App 不需要用户额外安装字体。

macOS 下刷新快捷键是 **Cmd+R**，**F5** 在两个系统上都可以用。

### 界面语言

默认跟随系统语言：中文系统显示中文，其他系统显示英文。
要指定语言，打开 **设置 → 语言**，选择“跟随系统”、“简体中文”或“English”。保存后桌面界面立即刷新，无需重启。
选择保存在 `setting.db` 中，MCP Server 会在下次启动时读取相同设置。

语言设置作用于界面、发布和编译日志面板中的消息、日志文件，以及 MCP 工具说明和返回结果。
数据不翻译：分组和服务器名称、文件路径，以及 `javac`、`mvn` 和服务器返回的输出。

新增或修改文字的方法见 [docs/i18n.md](docs/i18n.md)。

### 4. 运行 MCP Server（可选）

```bash
java -jar easy-deploy-mcp/target/easy-deploy-mcp-0.1.jar
```

在 Claude Code 中接入：

```bash
claude mcp add easy-deploy -- java -jar /path/to/easy-deploy-mcp-0.1.jar
```

其他 MCP 客户端（Claude Desktop、Cursor 等）参考各自的 stdio server 配置方式，命令同上。

## 支持的项目结构

选择仓库时，以及按 F5（Cmd+R）刷新时，EasyDeploy 会读取当前仓库的模块结构，按以下顺序取第一个适用的来源：

1. **Maven**（仓库根目录有 `pom.xml`）。直接解析 pom 文件，这一步不需要执行 `mvn`。支持：
   - 多模块、多层嵌套的聚合项目，包括只在 profile 中声明的模块
   - parent 继承：本地父 pom，或本地 Maven 仓库中的父 pom（例如 `spring-boot-starter-parent`）
   - `${...}` 属性
   - 自定义的 `sourceDirectory`、`outputDirectory`、`resources`
   - `build-helper-maven-plugin` 增加的源码目录和资源目录
   - `target/generated-sources` 下生成的源码
   - `maven-compiler-plugin` 的 `source`、`target`、`release`、`encoding`、`parameters`、`annotationProcessorPaths`（例如 Lombok）
   - `war` 模块（`src/main/webapp`）
2. **IntelliJ IDEA**（`.idea/modules.xml`）。读取每个 `.iml` 文件中的源码目录、资源目录、输出目录、JDK、模块依赖、模块库和项目库。与 Maven 模块目录相同的 IDEA 模块会合并，JDK 以 IDEA 中的设置为准
3. **普通结构**。两种配置都没有时，把仓库根目录当成一个模块：源码在 `src/main/java` 或 `src`，输出到 `out/production/<名称>`。`lib`、`libs`、`WEB-INF/lib` 目录下的 jar 会加入 classpath

### 编译

编译时用 `javac` 编译选中的那个 `.java` 文件。classpath 包括模块自己的输出目录，以及：

- **Maven 模块**：Maven 解析出的依赖。EasyDeploy 对整个项目执行一次 `mvn compile dependency:build-classpath -Dmaven.main.skip=true`，不会真正编译或 install。同项目的其他模块解析为它们的 `target/classes` 目录。结果缓存在 `.easy-deploy-cache` 中，任何 `pom.xml` 改动后自动重新解析。第一次解析可能比较慢
- **IDEA 模块**：所依赖模块的输出目录，以及模块的库

JDK 使用 IDEA 中为模块配置的 SDK；IDEA 中没有配置时，macOS 上用 `/usr/libexec/java_home` 查找，然后依次是 `JAVA_HOME`、运行 EasyDeploy 的 JDK。版本低于模块语言级别的 JDK 会被跳过。

引用其他模块的类时，那个模块需要至少编译过一次。如果被依赖模块的 `target/classes` 是空的，请先执行 `mvn compile`（或在 IDEA 中 Build）。

### 发布路径

远程路径相对于服务器的“项目根目录”，所有模块都发布到同一个根目录：

| 本地文件 | 远程路径 |
|---|---|
| 源码目录下的 `.java` | 对应的 `.class` 及其内部类，按包路径，例如 `com/acme/order/OrderService.class` |
| 源码目录或资源目录下的其他文件 | 相对该目录的路径，例如 `mapper/OrderMapper.xml` |
| `war` 模块 `src/main/webapp` 下的文件 | 相对 `webapp` 的路径，例如 `WEB-INF/web.xml` |
| 其他文件 | 相对仓库根目录的路径，去掉开头的 `src/` |

这种结构适合服务器上的项目根目录是解压后的 `WEB-INF/classes`（或应用优先于 jar 加载的 classes 目录）的部署方式。

## 主要功能

### 仓库管理

- **新增仓库**：支持 Git 和 SVN 仓库的添加
- **修改仓库**：编辑仓库配置信息
- **删除仓库**：删除仓库配置
- **切换仓库**：在多个仓库间切换
- **导入导出**：支持仓库配置的批量导入导出

### 服务器管理

- **环境分组**：支持多环境服务器分组管理
- **服务器配置**：配置服务器连接信息（IP、端口、用户名、密码、项目根目录、备份目录）
- **钩子与增量**：每台服务器可配置前置/后置钩子命令、钩子超时时间、增量同步开关
- **导入导出**：支持服务器配置的批量导入导出

### 部署功能

- **文件部署**：将本地文件部署到远程服务器
- **增量同步**：上传前与远程对比（大小+mtime，同尺寸文件比较 MD5，50MB 以上按大小+mtime），只上传新增/变更文件，跳过文件不占用上传时间
- **前置钩子**：备份前在本地仓库根目录执行（如 `mvn package`），失败则中止部署
- **后置钩子**：全部文件上传完成后在远程执行（如 `systemctl restart`），失败仅告警不回滚
- **热部署**：支持应用热部署（需服务器支持）
- **自动备份**：部署前自动创建文件备份（仅备份实际会被覆盖的远程文件）

### 部署通道

每台服务器在设置对话框中选择一种部署通道：

- **SFTP（默认，直连或经跳板）**：经典路径，SSH 直连 + SFTP 上传。目标机只能经堡垒机（跳板）到达时，在服务器设置中勾选"通过堡垒机（跳板）连接"并填写堡垒机地址与凭据——EasyDeploy 先连堡垒机，再经 `direct-tcpip` 通道串联到目标机（等价 ProxyJump 语义），无需安装任何 agent。堡垒机与目标机独立认证（各自支持密码/私钥），且都经过主机密钥校验（TOFU）：新密钥首次确认，密钥变更拒绝连接。适用于堡垒机允许 TCP 转发的场景（多数 SSH 网关与云堡垒机都支持）。
- **Agent（拉取模式，面向隔离网络）**：目标机完全不可直连（堡垒机仅提供交互菜单、禁止转发，或目标网段隔离）时使用。一个零依赖 jar（`easy-deploy-agent`，JRE 8+ 可运行）提供两个角色：
  - **Relay**（轻量任务队列）：部署在桌面端与目标网络双方可达的位置（典型：堡垒机或制品服务器）：`java -jar easy-deploy-agent.jar relay --port 8765 --token <共享密钥>`
  - **Agent**（拉取执行端）：部署在目标机，定期向 relay 拉取任务并回报：`java -jar easy-deploy-agent.jar agent --relay http://relay:8765 --token <共享密钥> --id agent-1 --roots /data/app,/data/backup`

  服务器设置中选择"Agent（relay 拉取）"，填写 relay 地址、agent 标识与 relay 令牌。部署、增量同步、备份、回滚与 SFTP 完全一致——每个远程操作转换为 relay 任务由 agent 本地执行。文件操作被限制在 agent 的 `--roots` 白名单目录内，命令仅限白名单（`md5sum`、`cp`、`rm`、`mkdir`、`retransform.sh`、`tail`）；MCP 远程读取工具在 agent 主机上同样受 `--roots` 限制。Relay 任务仅存内存（已完成任务保留 30 分钟），重启丢弃，重新部署即可重建；一个 relay 可挂多个 agent，agent 标识即地址。

### 备份管理

- **查看发布记录**：查看历史部署记录
- **一键回退**：将文件恢复到备份版本
- **权限控制**：用户只能看到自己的备份记录

### 凭证管理

- **安全存储**：使用 AES/GCM 加密存储密码，启动时自动迁移旧格式密文
- **凭证配置**：管理仓库访问凭证

### MCP Server

向 AI Agent 暴露 7 个工具：

| 工具 | 说明 |
|---|---|
| `list_servers` | 列出环境分组和服务器（密码脱敏） |
| `list_remote_dir` | 列出远程目录内容（只读，上限 500 条） |
| `read_remote_file` | 读取远程文件（只读，默认上限 64KB） |
| `tail_log` | 查看远程日志末尾内容（只读，默认 100 行） |
| `deploy_files` | 部署文件。默认 `dryRun=true` 只返回变更计划；显式传 `false` 时先自动备份再上传 |
| `list_backups` | 查询备份记录 |
| `rollback` | 按备份任务回滚 |

安全设计：

- **预演优先**：`deploy_files` 默认 dry-run，AI 确认计划后才真正执行
- **路径黑名单**：`/etc`、`/usr`、`/bin`、`/sbin`、`/boot`、`/` 禁止写入，在建立 SSH 连接前拦截
- **无任意命令执行**：不提供 exec 类工具，Agent 无法在生产服务器上执行任意命令
- **操作审计**：每次工具调用（工具名、参数摘要、结果、耗时）写入 `easy_mcp_audit_log` 表
- **共享备份账本**：MCP 部署产生的备份与桌面端同账，任一端均可回滚

日志文件位于 `logs/easy-deploy-mcp.log`（stdio 模式下 stdout 为协议通道，日志只写文件）。

## 配置说明

### 数据库配置

项目使用 SQLite 作为本地数据库，配置信息存储在 `setting.db` 文件中。

`setting.db`、`logs/`、`easy-deploy-package/`（打包输出的 zip）、`.easy-deploy-cache/`、`.easy-deploy.key`（本机凭证密钥）和 `.easy-deploy-known_hosts`（已信任的主机密钥）存放在数据目录中：

- 指定了 `-Deasy.deploy.home=<目录>` 时，使用该目录
- 否则，工作目录可写时使用工作目录（与旧版本一致，已有的 `setting.db` 不受影响）
- 否则（例如在 macOS 访达中打开 `.app`），使用用户数据目录：macOS 为 `~/Library/Application Support/EasyDeploy`，Windows 为 `%APPDATA%\EasyDeploy`，Linux 为 `~/.local/share/EasyDeploy`

桌面端和 MCP Server 使用同一套规则。要让两者共用一个 `setting.db`，请在同一个目录下启动，或为两者指定相同的 `-Deasy.deploy.home`。

### 主要配置表

- `easy_repo`：仓库配置表
- `easy_host`：服务器配置表（含认证方式、私钥路径）
- `easy_host_hook`：服务器钩子配置表（前置/后置钩子、超时、增量同步开关）
- `easy_backup_task`：备份任务表
- `easy_backup_file_list`：备份文件列表表（含新增文件标记）
- `easy_repo_credential`：仓库凭证表
- `easy_mcp_audit_log`：MCP 工具调用审计表

### 可调参数

在 `application.yml` 的 `easy-deploy` 节下配置（或以同名系统属性覆盖）：

| 参数 | 默认值 | 说明 |
|---|---|---|
| `upload-concurrency` | 4 | 单台服务器的上传/检测并发连接数 |
| `backup-retention-days` | 30 | 超过该天数的备份任务可被清理 |
| `backup-keep-min-count` | 10 | 每台服务器始终保留的最近任务数 |
| `agent-result-timeout-seconds` | 120 | 等待 agent 任务结果的超时时间 |

## 安全特性

- **密码加密**：所有密码使用 AES/GCM 加密存储，密钥为每台机器首次启动时随机生成（数据目录下的 `.easy-deploy.key`，仅当前用户可读），启动时自动迁移旧格式密文。注意：能同时读到密钥文件和 `setting.db` 的人仍可解密，请不要分享数据目录，也不要存储高权限账号
- **主机密钥校验**：SSH 连接启用 known_hosts 校验（数据目录下的 `.easy-deploy-known_hosts`）。首次连接新服务器时桌面端弹窗确认指纹（TOFU）；指纹变更会被拒绝（可能中间人攻击或服务器重装）。MCP 端无交互能力，对未知主机默认拒绝，请先在桌面端确认过该主机
- **私钥登录**：支持密码或 SSH 私钥（可带口令）登录服务器
- **SSH 连接**：使用维护中的 mwiede JSch 分支，远程命令带超时控制与参数转义。默认禁用 `ssh-rsa`（SHA-1）。目标服务器与堡垒机可分别开启兼容模式，仍校验主机密钥。兼容模式不启用 `ssh-dss`，也不改变用户认证算法。
- **SQL 注入防护**：使用参数化查询防止 SQL 注入
- **权限控制**：用户只能访问自己的配置和备份记录

## 使用说明

### 仓库配置

1. 首次启动时，选择“添加本地仓库”或“导入配置”
2. 选择本地项目目录，系统会自动识别 Git 或 SVN。使用 SVN 时请按需填写认证信息
3. 如需立即打开仓库，勾选“保存后用于当前工作区”再保存

### 服务器配置

1. 通过"设置"菜单进入服务器管理界面
2. 创建环境（如 dev、test、prod）；浏览环境不会改变当前部署环境，点击"用于部署"才会切换
3. 添加服务器配置，在"连接"页填写 IP、端口、用户名；认证方式选密码或私钥（私钥文件路径 + 可选口令）
4. 可用"测试连接"按钮验证连通性（首次连接会弹窗确认主机指纹）；测试失败时仍可保存暂时不可达的配置
5. 在"部署与钩子"页设置项目根目录和备份目录
6. 按需展开高级部署选项，配置前置钩子（本地执行）、后置钩子（远程执行）、钩子超时时间与增量同步开关

### 部署流程

1. 按 **Ctrl+F**（macOS 用 **Cmd+F**）搜索提交号、作者、提交说明或文件路径，按 **Esc** 清空搜索。选择一条或多条提交记录查看文件
2. 在“提交文件”和“本地变更”中勾选文件，也可以高亮多行后按空格批量勾选或取消。单条提交和本地变更支持双击文件查看差异。同一路径在两处勾选时，按当前工作区内容发布一次
3. 选择目标环境和一台或多台服务器。刷新或往返切换环境时会保留各环境已选择的服务器
4. 点击“发布”，核对将要上传的文件和各台服务器的部署目录，再确认执行。选择“仅打包”可以直接生成 ZIP，无需连接服务器
5. 系统先执行前置钩子（如配置），再自动创建备份，增量上传变更文件，最后执行后置钩子（如配置）。拖动分隔条可调整列表和运行日志的高度，点击日志右侧箭头可收起或展开

### MCP 部署流程（AI Agent）

1. Agent 调用 `list_servers` 查看可用服务器
2. Agent 调用 `deploy_files`（dryRun=true）生成变更计划并向你确认
3. 确认后 Agent 以 `dryRun=false` 重新调用：自动备份→上传→返回结果（含 backupTaskId）
4. 如需回滚，Agent 调用 `list_backups` 查询历史，再调用 `rollback` 恢复

## 故障排除

### 连接问题

- 检查服务器 IP、端口、用户名、密码/私钥是否正确
- 确认服务器 SSH 服务是否正常运行
- 检查防火墙设置
- 首次连接需要在弹窗中确认主机指纹；提示"密钥已变更"时，确认服务器是否重装过，属预期变更则从数据目录的 `.easy-deploy-known_hosts` 删除旧记录后重连
- 提示「SSH 主机密钥算法不兼容」时，优先升级报错主机的 SSH 服务，启用 Ed25519 或 RSA-SHA2。点击「查看技术详情」可对比双方支持的算法。
- 对于暂时无法升级且提供 `ssh-rsa` 的可信主机，点击「打开连接设置」，或进入「编辑服务器 → 连接 → 高级连接设置 · SSH 主机密钥」。仅将报错的目标服务器或堡垒机切换到「兼容模式」，重新测试、核对指纹后保存。升级后请恢复标准模式。
- 新建、复制或更改地址和端口时，对应主机默认使用标准模式。导入配置时请检查预览中的「兼容模式」列。

### 部署失败

- 检查目标目录权限
- 确认本地文件路径正确
- 查看日志信息定位具体错误

### 编译失败

- “不在任何模块的源码目录下”：检查 `pom.xml` 或 IDEA 模块配置，修改后按 F5（Cmd+R）刷新
- “无法解析 Maven 依赖”：在项目根目录执行 `mvn compile` 确认项目本身能构建；找不到 `mvn` 时用 `-Deasy.deploy.mvn` 指定
- “程序包 xxx 不存在”：被依赖的模块还没编译过，先执行 `mvn compile` 或在 IDEA 中 Build
- “找不到 javac”：安装 JDK，设置 `JAVA_HOME`，或在 IDEA 中为项目配置 SDK

### 备份恢复失败

- 检查备份文件是否存在
- 确认目标路径权限
- 查看错误日志获取详细信息

## 日志管理

- 桌面端日志位于数据目录下的 `logs/easy-deploy.log`，MCP 日志位于 `logs/easy-deploy-mcp.log`（数据目录见[配置说明](#配置说明)）
- 支持按日期滚动的日志文件
- 记录所有操作和错误信息

## 注意事项

1. **数据备份**：定期备份 `setting.db` 数据库文件（应用运行期间需连同 `setting.db-wal`、`setting.db-shm` 一起备份，或先正常关闭应用）
2. **权限管理**：确保应用程序有足够的文件系统权限
3. **网络连通性**：确保与目标服务器的网络连通性
4. **安全性**：妥善保管数据库文件和配置信息

## 技术栈

- **后端框架**：Spring Boot 3.5.x
- **桌面界面**：JavaFX 21.0.12
- **AI 接入**：Spring AI 1.0.x（MCP Server，stdio）
- **数据库**：SQLite
- **版本控制**：JGit（Git）、SVNKit（SVN）
- **SSH 连接**：JSch（mwiede 分支）、Apache SSHD

## 开发

### 项目结构

```
easy-deploy-dev/                  # 多模块 Maven 工程
├── easy-deploy-core/             # 公共内核（桌面端与 MCP Server 共享）
│   └── src/main/java/com/easy/deploy/
│       ├── core/                 # 核心业务逻辑
│       │   ├── deploy/           # 部署执行、增量检测、钩子、备份、同步部署核心
│       │   ├── reader/           # 仓库读取、配置存储、凭证加密
│       │   ├── ssh/              # 统一 SSH 客户端（会话/SFTP/exec/超时）
│       │   └── ...
│       ├── config/               # Spring 配置（数据源、线程池）
│       ├── util/                 # 工具类
│       └── update/               # 数据库升级管理
├── easy-deploy-app/              # JavaFX 桌面应用
│   └── src/main/
│       ├── java/com/easy/deploy/
│       │   ├── ui/               # 用户界面
│       │   └── ...               # 应用入口（EasyDeployApplication）
│       └── resources/            # 配置文件和资源
├── easy-deploy-mcp/              # MCP Server（向 AI Agent 暴露部署能力）
│   └── src/main/java/com/easy/deploy/mcp/
└── easy-deploy-agent/            # 独立 relay + 部署 agent（零依赖，JRE 8+）
        ├── tool/                 # MCP 工具定义
        ├── service/              # 主机解析等
        ├── security/             # 安全护栏（路径黑名单、限额）
        └── audit/                # 操作审计
```

### 模块说明

- **easy-deploy-core**：部署执行、增量检测、钩子、备份回滚、统一 SSH 客户端、仓库读取、配置存储、凭证加密等核心能力，不含 UI 依赖
- **easy-deploy-app**：JavaFX 桌面界面与应用入口
- **easy-deploy-mcp**：MCP Server，与桌面端共享 `setting.db` 配置与备份账本
- **easy-deploy-agent**：独立 relay 与部署 agent（零依赖，JRE 8+），用于堡垒机禁止转发或网段隔离时的拉取式部署

## 许可证

MIT License

## 贡献

欢迎提交 Issue 和 Pull Request 来改进项目。

---

*版本：0.1*  
*开发者：Rayn*  
*最后更新：2026年11月*
