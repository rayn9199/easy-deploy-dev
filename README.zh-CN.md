# EasyDeploy

[English](README.md) | 简体中文

EasyDeploy 是一个轻量级的部署工具，主要用于管理代码仓库、服务器配置和部署流程。项目包含两种形态：

- **EasyDeploy 桌面端**：基于 Spring Boot 和 JavaFX 的图形化应用，内置可选的 Streamable HTTP MCP 服务，可接入 Claude Code 等客户端
- **独立 MCP Server**：通过 stdio 运行，供已有的本机客户端继续使用

两种形态均使用 `setting.db` 中的服务器配置和备份记录。

## 功能特性

- **仓库管理**：支持 Git 和 SVN 仓库的配置和管理
- **服务器管理**：支持多环境服务器配置和管理，可同时向多台服务器发布
- **部署功能**：支持文件部署和热部署，单台服务器内多连接并发上传（默认 4，可配）
- **登录方式**：服务器支持密码或 SSH 私钥（可带口令）登录；首次连接的新主机指纹确认一次后记住（TOFU），指纹变更会被拒绝
- **增量同步**：上传前与远程比对（大小+mtime+MD5），只传变更文件
- **部署钩子**：支持部署前置（本地执行）/后置（远程执行）命令，超时可控
- **备份管理**：自动创建备份，支持整任务或按文件回滚；该次部署新增的文件回滚时会删除；过期备份自动清理（默认保留 30 天且每台服务器至少保留最近 10 次，可配）
- **凭证管理**：AES/GCM 加密存储，密钥为每台机器首次启动时独立生成，旧格式密文自动迁移
- **MCP Server**：提供部署预演、路径黑名单和操作审计，桌面服务还支持客户端授权和逐次审批
- **导入导出**：支持仓库配置和服务器配置的导入导出
- **编译变更的 Java 文件**：右键文件选择“编译”。支持 Maven 多模块项目、只有 IDEA 配置的项目和 `src` + `lib` 结构的普通项目，见[支持的项目结构](#支持的项目结构)
- **Windows 和 macOS**：桌面端、编译、钩子和打包脚本在两个系统上都可以使用。Linux 也能用，但测试较少
- **简体中文和英文**：桌面界面、发布和编译消息、日志文件及独立 MCP 工具文本使用选定的语言，见[界面语言](#界面语言)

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
选择保存在 `setting.db` 中，独立的 stdio 服务会在下次启动时读取相同设置。

语言设置作用于桌面界面（含 MCP 设置和审批）、发布和编译消息、日志文件，以及 stdio 工具说明和返回结果。Streamable HTTP 协议消息和工具说明使用英文。
数据不翻译：分组和服务器名称、文件路径，以及 `javac`、`mvn` 和服务器返回的输出。

新增或修改文字的方法见 [docs/i18n.md](docs/i18n.md)。

### 4. 启用 MCP（可选）

在桌面端打开 **设置 → MCP 服务**，启动服务并授权客户端。内置 HTTP 服务和独立 stdio 进程的接入步骤见 [MCP Server](#mcp-server)。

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

#### 桌面服务（Streamable HTTP）

1. 打开 **设置 → MCP 服务**，也可以点击工具栏中的 **MCP**。服务默认关闭。选择 **仅此计算机**，点击 **启动服务**，默认地址为 `http://127.0.0.1:17890/mcp`。本机模式可设置为随 EasyDeploy 启动。退出 EasyDeploy 时服务随之停止。
2. 在 **授权管理** 中为每个应用单独授权，选择角色，再勾选所需的**工具权限**、主机、可选的**环境**和可信的 **Git 仓库**。填写绝对路径作为远程根目录，即可授权该范围内的远程操作。环境留空时，所选主机的环境不受额外限制。
3. 生成令牌后复制客户端 JSON，在支持自定义请求标头的 Streamable HTTP 客户端中使用。客户端通过 `Authorization: Bearer <令牌>` 发送令牌。请妥善保管复制的配置。
4. 选择已有授权，点击 **查看令牌** 可再次复制令牌或配置。新令牌由本机密钥加密保存，认证仍使用哈希。旧版仅保存了哈希，需用原令牌成功连接一次才能查看。若令牌丢失且无法查看，请撤销授权并重新生成。请保护本机账户、数据库及 `.easy-deploy.key`，能操作桌面的人可以查看令牌。
5. 点击 **修改权限** 可修改角色、工具和访问范围，保存后原令牌从下一次请求起使用新权限。**全选** 会勾选当前角色允许的所有工具。**全取消** 并保存后该令牌仍可认证，但不能调用工具。要让令牌完全失效，请点击 **撤销授权**。

| 角色 | 可授予的工具权限 |
|---|---|
| 只读 | 查询主机、仓库、备份、操作模板、任务和部署历史。 |
| 开发者 | 只读权限，以及文件比对、Java 编译、部署、热重载和任务取消。 |
| 运维人员 | 开发者权限，以及回滚、创建备份和 systemd 服务重启。 |

角色决定可勾选的工具上限。`tools/list` 根据当前令牌的工具权限和访问范围返回可用工具及参数。仓库操作需要勾选仓库，远程操作需要配置远程根目录并勾选主机。获得接受 `fileIds` 的工具权限后即可上传文件。旧令牌保留原有授权，可通过「修改权限」启用新增工具。

使用 SSH 时，请先在桌面端核实并信任目标机和跳板机的主机密钥。使用 Relay 接入时，请同步升级远端 EasyDeploy Agent。旧版 Agent 无法验证路径，桌面 MCP 会拒绝相关文件操作。请限制其他账户对授权目录及其父目录的写权限，防止路径在校验后被替换。

对于使用 `mcpServers` 配置的客户端，可粘贴 EasyDeploy 生成的 JSON。默认本机配置如下。

```json
{
  "mcpServers": {
    "easy-deploy": {
      "type": "http",
      "url": "http://127.0.0.1:17890/mcp",
      "headers": { "Authorization": "Bearer <token>" }
    }
  }
}
```

##### 局域网接入

在 **连接设置** 中选择 **局域网（TLS）**，填写 EasyDeploy 所在计算机的私有 IPv4 地址和端口，并选择含服务端证书与私钥的加密 PKCS#12 文件（`.p12` 或 `.pfx`）。证书必须适用于所选 IP 地址，并且受到客户端信任。客户端须使用界面显示的准确地址，例如 `https://192.168.1.10:17890/mcp`。服务会根据该地址检查请求的 Host 和客户端发送的 Origin。

每次使用局域网模式都需手动启动并输入密钥库密码，密码不会保存。所有有效令牌均可通过局域网监听地址使用。请将端口限制在私有网络内，并妥善保管令牌。

##### 上传部署文件

本机客户端在设置了本地根目录后，可通过 `localFiles` 传入该目录内的绝对文件路径。局域网客户端需先上传文件。本机客户端也可以使用上传接口。以下示例中，`lan-ca.pem` 是局域网服务的 CA 证书，`EASY_DEPLOY_MCP_TOKEN` 保存已签发的令牌。

```bash
curl --fail-with-body --cacert ./lan-ca.pem \
  -H "Authorization: Bearer ${EASY_DEPLOY_MCP_TOKEN}" \
  -H 'Content-Type: application/octet-stream' \
  --data-binary @./app.jar \
  'https://192.168.1.10:17890/upload?filename=app.jar'
```

上传和 MCP 调用使用同一个令牌。必要时对文件名进行 URL 编码。每次上传返回一个 `fileId`，有效期为 30 分钟，停止服务后立即失效。单个文件上限为 64 MiB，单次部署最多 16 个文件，合计上限为 128 MiB。部署和回滚步骤见 [MCP 部署流程](#mcp-部署流程ai-agent)。

使用已上传文件预览部署时，可向 `deploy_files` 传入以下参数。

```json
{
  "host": 7,
  "remoteDir": "/srv/my-app",
  "fileIds": ["<fileId from upload>"],
  "dryRun": true
}
```

##### 操作模板和后台任务

在 **MCP 服务 → 操作模板** 中设置名称和主机，再填写部署目录、健康检查 URL、systemd 单元或热重载脚本。留空的字段对应操作不可用。例如，可将 `staging-api` 的部署目录设为 `/srv/my-app`，服务设为 `my-app.service`。具有对应工具权限和主机访问权限的客户端可通过 `list_deploy_templates` 查看模板，并向 `deploy_template` 传入以下参数预演。

```json
{"template":"staging-api","fileIds":["<上传返回的 fileId>"],"dryRun":true}
```

调用 `list_repositories` 获取仓库 ID，再用 `list_commits` 获取完整提交 ID。将以下参数传给 `deploy_changes`，可预演向主机 7 部署该提交。预演会在本地准备产物，远端文件保持原样。

```json
{"repository":"<仓库 ID>","commit":"<完整提交 ID>","host":7,"remoteDir":"/srv/my-app","dryRun":true}
```

以上两个调用均返回 `taskId`。将 `{"taskId":"<任务 ID>"}` 传给 `get_task_status`，可查询进度和最终 `result`。`get_task_logs` 返回近期任务事件。部署工具默认预演。确认后用 `dryRun: false` 发起新的调用，等待桌面审批。批量部署会在写入前逐台取得审批，后续写入失败时可能返回部分成功的结果。

编译、按提交部署、批量部署、按模板部署、热重载、重启和创建备份在后台执行，需要授予 `get_task_status`。`deploy_files` 和 `rollback` 默认同步返回结果，有此权限时也可传 `async: true`。可在**任务中心**查看近期工作并申请取消。任务会在安全节点停止，已经完成的写入会保留。可根据结果中的备份 ID 核查或回滚这些写入。服务运行期间保留有限数量的近期任务和日志。脱敏后的部署历史会持久保存，可用 `list_deployments` 和 `generate_deploy_report` 查询。MCP 客户端只能访问由自身授权生成的任务和报告。

#### 独立服务（stdio）

在本机运行独立 JAR。

```bash
java -jar easy-deploy-mcp/target/easy-deploy-mcp-0.1.jar
```

在 Claude Code 中接入。

```bash
claude mcp add easy-deploy -- java -jar /path/to/easy-deploy-mcp-0.1.jar
```

其他 MCP 客户端可在各自的 stdio 服务设置中填写相同的启动命令。stdio 进程使用启动账户可访问的本机配置和部署文件，请仅用于可信的本机客户端。桌面服务的令牌、客户端权限范围、上传接口和审批弹窗适用于 Streamable HTTP。

#### 工具

桌面服务提供 30 个工具。下列 7 个工具也支持 stdio。新增工作流工具以及相应的授权、审批和任务功能通过 Streamable HTTP 提供。

| 工具 | 说明 |
|---|---|
| `list_servers` | 列出环境分组和服务器（密码脱敏） |
| `list_remote_dir` | 列出远程目录内容（只读，上限 500 条） |
| `read_remote_file` | 读取远程文件（只读，默认上限 64KB） |
| `tail_log` | 查看远程日志末尾内容（只读，默认 100 行） |
| `deploy_files` | 部署文件。默认 `dryRun=true` 只返回变更计划；显式传 `false` 时先自动备份再上传 |
| `list_backups` | 查询备份记录 |
| `rollback` | 按备份任务回滚 |

##### 桌面服务新增工具

| 工具 | 说明 |
|---|---|
| `list_repositories`、`list_commits`、`get_commit_changes` | 查看授权的本地 Git 仓库、近期提交和变更路径 |
| `compile_files` | 申请编译 HEAD 中已提交的 Java 源码，返回暂存产物的文件 ID |
| `compare_files`、`deploy_changes`、`deploy_batch` | 比对待部署文件、按提交增量部署，或将同一批文件部署到最多 16 台主机 |
| `list_deploy_templates`、`deploy_template`、`hot_reload` | 查看操作模板、部署到固定目标，或部署 Java 类文件并调用预设脚本 |
| `check_connection`、`get_server_status`、`search_logs` | 测试连接、读取 Linux 指标，以及在近期日志中按字面文本搜索 |
| `health_check`、`get_service_status`、`restart_service` | 检查预设 HTTP 端点、查询 systemd 服务，或申请重启该服务 |
| `create_backup`、`compare_backup` | 申请备份指定文件，或比对备份和远端当前文件 |
| `get_task_status`、`get_task_logs`、`cancel_task` | 查询进度与结果、查看任务事件，或申请取消任务 |
| `list_deployments`、`generate_deploy_report` | 查询已完成的部署历史或查看指定任务的摘要 |

Git 工作流使用配置好的本地检出目录。提交选择范围为 HEAD 可达的最近 100 个提交。`deploy_changes` 支持最多 16 个新增或修改的普通文件，含删除的提交会被拒绝。服务会逐个比对产物和远端文件，跳过内容相同的文件。包含 Java 源码的提交即使预演也需要单独授予 `compile_files` 并在桌面批准编译。Java 编译使用桌面端 JDK、已有的本地类文件和依赖。构建脚本、依赖下载和注解处理均不执行。

Linux 指标、systemd 和热重载需要 SSH。热重载脚本须使用以 `/retransform.sh` 结尾的可信绝对路径，且位于客户端可写范围之外。健康检查通过桌面端访问配置的 HTTP 或 HTTPS 地址，不跟随跳转。日志搜索仅扫描文件末尾的有限内容，可传入 `yyyy-MM-dd HH:mm:ss` 格式的本地时间进行筛选。

安全设计：

- **预演优先**：`deploy_files` 默认 dry-run。通过 Streamable HTTP 执行写操作还需在桌面端审批
- **路径黑名单**：`/etc`、`/usr`、`/bin`、`/sbin`、`/boot`、`/` 禁止写入，在建立 SSH 连接前拦截
- **无任意命令执行**：不提供 exec 类工具，Agent 无法在生产服务器上执行任意命令
- **操作审计**：桌面服务的脱敏活动记录可在 **审计日志** 中查看。独立服务的工具调用写入 `easy_mcp_audit_log` 表
- **共享备份账本**：MCP 部署产生的备份与桌面端同账，任一端均可回滚

独立服务将日志写入 `logs/easy-deploy-mcp.log`，并通过标准输出传输 MCP 协议消息。

## 配置说明

### 数据库配置

项目使用 SQLite 作为本地数据库，配置信息存储在 `setting.db` 文件中。

`setting.db`、`logs/`、`easy-deploy-package/`（打包输出的 zip）、`.easy-deploy-cache/`、`.easy-deploy.key`（本机凭证密钥）和 `.easy-deploy-known_hosts`（已信任的主机密钥）存放在数据目录中：

- 指定了 `-Deasy.deploy.home=<目录>` 时，使用该目录
- 否则，工作目录可写时使用工作目录（与旧版本一致，已有的 `setting.db` 不受影响）
- 否则（例如在 macOS 访达中打开 `.app`），使用用户数据目录：macOS 为 `~/Library/Application Support/EasyDeploy`，Windows 为 `%APPDATA%\EasyDeploy`，Linux 为 `~/.local/share/EasyDeploy`

桌面端和独立 MCP Server 使用同一套规则。要让两者共用一个 `setting.db`，请在同一个目录下启动，或为两者指定相同的 `-Deasy.deploy.home`。桌面 MCP 服务的监听设置、令牌密文及哈希、客户端授权、操作模板、审计和部署历史保存在数据目录下的 `desktop-mcp.db` 中。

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
- **主机密钥校验**：SSH 连接使用数据目录下的 `.easy-deploy-known_hosts`。首次连接新服务器时，请先在桌面端核对指纹，再使用 MCP。指纹变更会被拒绝（可能是中间人攻击或服务器重装）。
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

1. 调用 `list_servers` 获取已授权主机的 ID。
2. 调用 `deploy_files`，传入 `host`、`remoteDir`、一种文件来源（`fileIds` 或 `localFiles`），并使用 `dryRun: true` 查看变更计划。
3. 使用 `dryRun: false` 申请执行。桌面弹窗会显示目标和文件快照的 SHA-256 哈希。每次审批仅对当前请求有效，拒绝或 90 秒内未批准都会取消请求。批准后，服务先备份再部署，并返回 `backupTaskId`。
4. 如需恢复，运维人员可用 `list_backups` 查找备份，再以 `backupTaskId` 调用 `rollback`。可通过 `files` 指定需要恢复的准确路径。每次回滚都需桌面审批。在 **MCP 服务 → 审计日志** 中可查看近期操作和审批结果。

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
├── easy-deploy-mcp-core/         # 共享 MCP 工具、安全策略、审计和 HTTP 传输
├── easy-deploy-mcp/              # 独立 stdio MCP Server
└── easy-deploy-agent/            # 独立 relay + 部署 agent（零依赖，JRE 8+）
```

### 模块说明

- **easy-deploy-core**：部署执行、增量检测、钩子、备份回滚、统一 SSH 客户端、仓库读取、配置存储、凭证加密等核心能力，不含 UI 依赖
- **easy-deploy-app**：JavaFX 桌面界面、应用入口和 MCP 服务管理
- **easy-deploy-mcp-core**：共享的 MCP 工具、授权策略、审计和 Streamable HTTP 传输
- **easy-deploy-mcp**：独立 stdio MCP Server，与桌面端共享 `setting.db` 配置与备份账本
- **easy-deploy-agent**：独立 relay 与部署 agent（零依赖，JRE 8+），用于堡垒机禁止转发或网段隔离时的拉取式部署

## 许可证

MIT License

## 贡献

欢迎提交 Issue 和 Pull Request 来改进项目。

---

*版本：0.1*  
*开发者：Rayn*  
*最后更新：2026年11月*
