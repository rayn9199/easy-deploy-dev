# EasyDeploy

English | [简体中文](README.zh-CN.md)

EasyDeploy is a small tool for deploying files to remote servers over SSH.
Pick the changed files from a Git or SVN repository, pick a server, and click Deploy.
EasyDeploy backs up the files it will overwrite, uploads only what changed, and can roll back later.

It comes in two forms:

- **Desktop app**: a JavaFX app on Spring Boot. Select files, select a server, deploy.
- **MCP server**: exposes the same deployment features to AI agents such as Claude Code, with safety guards (dry run, backup, rollback, audit log).

Both forms share one local config database (`setting.db`).
Set up your servers in the desktop app, and an AI agent can use them right away.

> Version 0.1. The desktop UI is currently in Chinese.

## Features

- **Repositories**: add and manage Git and SVN repositories.
- **Servers**: group servers by environment (for example dev, test).
- **Deploy over SSH/SFTP**: upload selected files to a server directory.
- **Incremental sync**: compare each file with the remote copy (size and modified time, plus MD5 for files of the same size) and upload only new or changed files. Enabled by default.
- **Hooks**: run a local command before deploying (for example `mvn package`) and a remote command after (for example `systemctl restart`).
- **Backup and rollback**: before overwriting, EasyDeploy backs up the remote files. You can roll back from the backup list.
- **Package-only mode**: collect the selected files into a zip, laid out like the remote directory, without connecting to any server.
- **Credential storage**: passwords are encrypted with AES/GCM. Old-format values are migrated on startup. See [Known limitations](#known-limitations).
- **Import and export**: export and import repository and server settings.

## Requirements

- Java 21 or later
- Maven 3.6 or later

## Quick start

Clone and build:

```bash
git clone https://github.com/rayn9199/easy-deploy-dev.git
cd easy-deploy-dev
mvn clean package -DskipTests
```

Run the desktop app:

```bash
java -jar easy-deploy-app/target/easy-deploy-0.1.jar
```

You can also run it without packaging:

```bash
mvn spring-boot:run -pl easy-deploy-app
```

On Windows, `package-exe.bat` builds a standalone EXE with `jpackage` (it bundles a JRE).
Edit `JAVA_HOME` and `MAVEN_HOME` at the top of the script first.

### First use

1. On first start, the app asks you to add a repository. Choose a local Git or SVN working copy. The type is detected for you.
2. Open **设置 (Settings) → 服务器管理 (Server management)**. Create an environment group, then add a server: IP, port, user name, password, project root directory, and backup directory.
3. Optional: set a pre-deploy hook, a post-deploy hook, the hook timeout, and the incremental sync switch for each server.
4. In the main window, select files, select a server, and click **发布 (Deploy)**.
   Click **仅打包 (Package only)** to build a zip without deploying.

## How a deployment works

1. Run the pre-deploy hook, if set. If it fails, the deployment stops.
2. Back up the remote files that will be overwritten.
3. Upload the files. With incremental sync on, unchanged files are skipped.
4. Optional hot reload: for each uploaded file, run `retransform.sh <remote file>` on the server. The script must already exist on the server.
5. Run the post-deploy hook, if set. If it fails, EasyDeploy shows a warning. It does not roll back.

Backups are stored per user. You can see your own deployment records and roll back from the **备份管理 (Backup management)** menu.

## MCP server

The MCP server lets an AI agent deploy to the servers you set up in the desktop app.
It runs over stdio.

Run it:

```bash
java -jar easy-deploy-mcp/target/easy-deploy-mcp-0.1.jar
```

Add it to Claude Code:

```bash
claude mcp add easy-deploy -- java -jar /path/to/easy-deploy-mcp-0.1.jar
```

Other MCP clients (Claude Desktop, Cursor, and so on) accept the same command in their stdio server settings.

### Tools

| Tool | What it does |
|---|---|
| `list_servers` | List environment groups and servers. Passwords are masked. |
| `list_remote_dir` | List a remote directory. Read-only. |
| `read_remote_file` | Read a remote file. Read-only. |
| `tail_log` | Show the end of a remote log file. Read-only. |
| `deploy_files` | Deploy files. By default (`dryRun=true`) it only returns the plan. With `dryRun=false` it backs up first, then uploads. |
| `list_backups` | List backup records. |
| `rollback` | Roll back a backup task. |

### Safety design

- **Dry run first**: `deploy_files` makes no change unless the agent passes `dryRun=false` after the plan is confirmed.
- **Path blocklist**: writes to `/etc`, `/usr`, `/bin`, `/sbin`, `/boot` (and everything under them) and to the root directory `/` itself are refused.
- **No arbitrary commands**: there is no tool that runs a shell command on a server.
- **Audit log**: each tool call (tool name, argument summary, result, duration) is written to the `easy_mcp_audit_log` table.
- **Shared backups**: deployments made through MCP use the same backup records as the desktop app. Either side can roll back.

Logs go to `logs/easy-deploy-mcp.log`. In stdio mode, standard output carries the MCP protocol, so logs are written to a file only.

## Configuration

EasyDeploy keeps its settings in a local SQLite database, `setting.db`.

| Table | Content |
|---|---|
| `easy_repo` | Repositories |
| `easy_host` | Servers |
| `easy_host_hook` | Hooks, hook timeout, incremental sync switch |
| `easy_backup_task` | Backup tasks |
| `easy_backup_file_list` | Files in each backup |
| `easy_repo_credential` | Repository credentials |
| `easy_mcp_audit_log` | MCP audit log |

Back up `setting.db` from time to time. While the app is running, copy `setting.db-wal` and `setting.db-shm` too, or close the app first.

## Known limitations

Please read this before you use EasyDeploy on important servers.

- **The encryption key is in the source code.** `SecurityConstant.RSA_KEY` is shared by every installation. Encryption keeps passwords from being readable at a glance in `setting.db`. It does not protect them from someone who has the file. Do not publish or share `setting.db`. Do not store high-privilege accounts. Pull requests are welcome, for example to generate a key for each machine.
- **SSH host keys are not checked.** EasyDeploy connects with `StrictHostKeyChecking=no`, so it cannot detect a fake server (man-in-the-middle). Use it on networks you trust.
- **The in-app compile step works on Windows only.** It compiles a changed `.java` file by running `cmd /c javac` with the IDEA module settings. Hooks use `cmd` on Windows and `sh` on other systems.
- **Hot reload needs a script on the server.** It calls `retransform.sh`, which EasyDeploy does not provide.
- **Servers sign in with a user name and password only.** Key-based login is not supported.
- **The desktop UI is in Chinese.**

## Project structure

```
easy-deploy-dev/                  Maven multi-module project
├── easy-deploy-core/             Shared core (used by the app and the MCP server)
│   └── deploy, hooks, incremental sync, backup and rollback,
│       SSH client, repository readers, config storage, credential encryption
├── easy-deploy-app/              JavaFX desktop app
└── easy-deploy-mcp/              MCP server (tools, security guard, audit)
```

## Tech stack

- Java 21, Spring Boot 3.2.0
- JavaFX 21.0.1 (desktop UI)
- Spring AI 1.0.0 (MCP server, stdio)
- SQLite
- JGit (Git) and SVNKit (SVN)
- JSch and Apache SSHD (SSH)

## Contributing

Issues and pull requests are welcome.

## License

[MIT](LICENSE)
