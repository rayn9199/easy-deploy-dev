# EasyDeploy

[English](README.md) | 简体中文

EasyDeploy 是一个轻量级的部署工具，主要用于管理代码仓库、服务器配置和部署流程。项目包含两种形态：

- **EasyDeploy 桌面端**：基于 Spring Boot + JavaFX 的图形化应用，选文件→选服务器→一键发布，自动备份、可回滚
- **EasyDeploy MCP Server**：把部署能力通过 MCP 协议暴露给 Claude Code 等 AI Agent，带安全带设计（预演、备份、回滚、审计）

两种形态共享同一个本地配置库（`setting.db`）：桌面端配好服务器，AI Agent 立即可用。

## 功能特性

- **仓库管理**：支持 Git 和 SVN 仓库的配置和管理
- **服务器管理**：支持多环境服务器配置和管理
- **部署功能**：支持文件部署和热部署
- **增量同步**：上传前与远程比对（大小+mtime+MD5），只传变更文件
- **部署钩子**：支持部署前置（本地执行）/后置（远程执行）命令，超时可控
- **备份管理**：自动创建备份并支持一键回退
- **凭证管理**：AES/GCM 加密存储，旧格式密文自动迁移
- **MCP Server**：7 个 MCP 工具，支持 dry-run 预演、路径黑名单、全量操作审计
- **导入导出**：支持仓库配置和服务器配置的导入导出

## 系统要求

- Java 21 或更高版本
- Maven 3.6+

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

### 4. 运行 MCP Server（可选）

```bash
java -jar easy-deploy-mcp/target/easy-deploy-mcp-0.1.jar
```

在 Claude Code 中接入：

```bash
claude mcp add easy-deploy -- java -jar /path/to/easy-deploy-mcp-0.1.jar
```

其他 MCP 客户端（Claude Desktop、Cursor 等）参考各自的 stdio server 配置方式，命令同上。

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

### 主要配置表

- `easy_repo`：仓库配置表
- `easy_host`：服务器配置表
- `easy_host_hook`：服务器钩子配置表（前置/后置钩子、超时、增量同步开关）
- `easy_backup_task`：备份任务表
- `easy_backup_file_list`：备份文件列表表
- `easy_repo_credential`：仓库凭证表
- `easy_mcp_audit_log`：MCP 工具调用审计表

## 安全特性

- **密码加密**：所有密码使用 AES/GCM 加密存储，启动时自动迁移旧格式密文
- **已知限制**：加密密钥目前写在源码中（`SecurityConstant.RSA_KEY`），所有安装共用同一个密钥。加密只能防止随手打开 `setting.db` 就看到明文，不能防御拿到该文件的攻击者。请不要把 `setting.db` 提交到仓库或发给他人，也不要在生产服务器上使用高权限账号。欢迎提交 PR 改进（例如每台机器独立生成密钥）。
- **SSH 连接**：使用 JSch 库建立安全 SSH 连接，远程命令带超时控制与参数转义
- **SQL 注入防护**：使用参数化查询防止 SQL 注入
- **权限控制**：用户只能访问自己的配置和备份记录

## 使用说明

### 仓库配置

1. 启动应用后，如果未配置仓库，会自动弹出仓库配置界面
2. 点击"新增仓库"，选择本地仓库目录
3. 系统会自动识别仓库类型（Git/SVN）
4. 填写必要的认证信息（SVN 需要用户名密码）

### 服务器配置

1. 通过"设置"菜单进入服务器管理界面
2. 创建环境分组（如 dev、test、prod）
3. 添加服务器配置，填写 IP、端口、用户名、密码等信息
4. 设置项目根目录和备份目录
5. 按需配置前置钩子（本地执行）、后置钩子（远程执行）、钩子超时时间与增量同步开关

### 部署流程

1. 在主界面选择要部署的文件
2. 选择目标服务器
3. 点击"发布"按钮开始部署
4. 系统先执行前置钩子（如配置），再自动创建备份，增量上传变更文件，最后执行后置钩子（如配置）

### MCP 部署流程（AI Agent）

1. Agent 调用 `list_servers` 查看可用服务器
2. Agent 调用 `deploy_files`（dryRun=true）生成变更计划并向你确认
3. 确认后 Agent 以 `dryRun=false` 重新调用：自动备份→上传→返回结果（含 backupTaskId）
4. 如需回滚，Agent 调用 `list_backups` 查询历史，再调用 `rollback` 恢复

## 故障排除

### 连接问题

- 检查服务器 IP、端口、用户名、密码是否正确
- 确认服务器 SSH 服务是否正常运行
- 检查防火墙设置

### 部署失败

- 检查目标目录权限
- 确认本地文件路径正确
- 查看日志信息定位具体错误

### 备份恢复失败

- 检查备份文件是否存在
- 确认目标路径权限
- 查看错误日志获取详细信息

## 日志管理

- 桌面端日志位于 `logs/easy-deploy.log`，MCP 日志位于 `logs/easy-deploy-mcp.log`
- 支持按日期滚动的日志文件
- 记录所有操作和错误信息

## 注意事项

1. **数据备份**：定期备份 `setting.db` 数据库文件（应用运行期间需连同 `setting.db-wal`、`setting.db-shm` 一起备份，或先正常关闭应用）
2. **权限管理**：确保应用程序有足够的文件系统权限
3. **网络连通性**：确保与目标服务器的网络连通性
4. **安全性**：妥善保管数据库文件和配置信息

## 技术栈

- **后端框架**：Spring Boot 3.2.0
- **桌面界面**：JavaFX 21.0.1
- **AI 接入**：Spring AI 1.0.0（MCP Server，stdio）
- **数据库**：SQLite
- **版本控制**：JGit（Git）、SVNKit（SVN）
- **SSH 连接**：JSch、Apache SSHD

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
└── easy-deploy-mcp/              # MCP Server（向 AI Agent 暴露部署能力）
    └── src/main/java/com/easy/deploy/mcp/
        ├── tool/                 # MCP 工具定义
        ├── service/              # 主机解析等
        ├── security/             # 安全护栏（路径黑名单、限额）
        └── audit/                # 操作审计
```

### 模块说明

- **easy-deploy-core**：部署执行、增量检测、钩子、备份回滚、统一 SSH 客户端、仓库读取、配置存储、凭证加密等核心能力，不含 UI 依赖
- **easy-deploy-app**：JavaFX 桌面界面与应用入口
- **easy-deploy-mcp**：MCP Server，与桌面端共享 `setting.db` 配置与备份账本

## 许可证

MIT License

## 贡献

欢迎提交 Issue 和 Pull Request 来改进项目。

---

*版本：0.1*  
*开发者：Rayn*  
*最后更新：2026年11月*
