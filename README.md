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

> Version 0.1.

## Features

- **Repositories**: add and manage Git and SVN repositories.
- **Servers**: group servers by environment (for example dev, test). Deploy to several servers at once.
- **Deploy over SSH/SFTP**: upload selected files to a server directory. Files upload in parallel (4 connections per server by default).
- **Password or private-key login**: servers can sign in with a password or an SSH private key (with optional passphrase). New host keys are confirmed once (TOFU) and remembered in a `known_hosts` file; changed keys are refused.
- **Incremental sync**: compare each file with the remote copy (size and modified time, plus MD5 for files of the same size) and upload only new or changed files. Enabled by default.
- **Hooks**: run a local command before deploying (for example `mvn package`) and a remote command after (for example `systemctl restart`).
- **Backup and rollback**: before overwriting, EasyDeploy backs up the remote files. Roll back a whole deployment or just selected files; files a deployment newly added are deleted on rollback. Old backups are cleaned up automatically (keeps 30 days and at least the 10 most recent tasks per server, configurable).
- **Package-only mode**: collect the selected files into a zip, laid out like the remote directory, without connecting to any server.
- **Credential storage**: passwords are encrypted with AES/GCM using a per-machine key generated on first start. Old-format values are migrated on startup. See [Known limitations](#known-limitations).
- **Import and export**: export and import repository and server settings.
- **Compile changed Java files**: right-click a file and choose **Compile**. Works with Maven multi-module projects, IDEA-only projects and plain `src` + `lib` projects. See [Supported project layouts](#supported-project-layouts).
- **Windows and macOS**: the desktop app, compile step, hooks and packaging script work on both. Linux works too but is not tested as much.
- **English and Simplified Chinese**: the UI, deploy and compile messages, log files and the MCP server follow the selected language. See [Language](#language).

## Requirements

- Java 21 or later to run EasyDeploy
- Maven 3.6 or later to build it
- To compile Maven projects from inside the app, `mvn` must be installed on the same machine. EasyDeploy looks for the project's Maven Wrapper (`mvnw`) first, then `MAVEN_HOME`, `PATH`, Homebrew (`/opt/homebrew/bin`, `/usr/local/bin`) and the Maven bundled with IntelliJ IDEA. Set `-Deasy.deploy.mvn=/path/to/mvn` to choose one.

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

On macOS, `package-mac.sh` builds `dist/EasyDeploy.app` with `jpackage` (it bundles a JRE). Run `./package-mac.sh dmg` to build a `.dmg` instead.
It uses `JAVA_HOME`, or the JDK 21 that `/usr/libexec/java_home` finds.
The app is not signed. On first start, right-click it in Finder and choose **Open**.

The desktop app bundles its Inter, Noto Sans SC and JetBrains Mono fonts. Packaged EXE/App builds do not require separate font installation.

On macOS, press **Cmd+R** to refresh. **F5** still works on both systems.

### Language

EasyDeploy follows the system language by default: Chinese on a Chinese system, English everywhere else.
To choose one, open **Settings → Language** and pick Follow system, 简体中文 or English. The desktop interface refreshes immediately after saving; no restart is needed.
The choice is saved in `setting.db`. The MCP server reads the same setting when it next starts.

The language applies to the UI, messages in the deploy and compile log panels, log files, and MCP tool descriptions and results.
It does not apply to data: group and server names, file paths, and output from `javac`, `mvn` or the server.

To add or change text, see [docs/i18n.md](docs/i18n.md).

### First use

1. On first start, add a local Git or SVN working copy or import repository settings. EasyDeploy detects the repository type. Choose **Use for workspace after saving** to open it immediately.
2. Open **Settings → Servers**. Create an environment, then add a server on the **Connection** and **Deployment & hooks** tabs. Browsing environments does not change the deployment target; click **Use for deploy** to switch it explicitly. You can test the connection before saving, or save a temporarily unreachable server.
3. Optional: expand the advanced deployment options to set a pre-deploy hook, a post-deploy hook, the hook timeout, and the incremental sync switch for each server.
4. Use **Ctrl+F** (**Cmd+F** on macOS) to search commits by message, revision, author or path. Press **Esc** to clear the search. Select one or more commits to see their files.
5. Check files in **Commit files** and **Local changes**. You can also highlight rows and press **Space** to toggle their checkboxes. A double-click opens the diff when comparing a single commit or a local change. The same path checked in both tabs is included once, from the working copy.
6. Choose an environment and one or more servers. EasyDeploy remembers server selections per environment across refreshes. Review the deployment plan and click **Deploy** to check the actual files and destination directories before confirming. **Package only** builds a zip without connecting to a server.
7. Drag the dividers to resize the file area or the activity log. Use the arrow at the right of the log header to collapse or expand it.

## How a deployment works

1. Run the pre-deploy hook, if set. If it fails, the deployment stops.
2. Back up the remote files that will be overwritten. Files that do not exist yet are recorded as new.
3. Upload the files, in parallel (per-server concurrency is configurable). With incremental sync on, unchanged files are skipped.
4. Optional hot reload: for each uploaded file, run `retransform.sh <remote file>` on the server. The script must already exist on the server.
5. Run the post-deploy hook, if set. If it fails, EasyDeploy shows a warning. It does not roll back.
6. After a successful deployment, expired backups are cleaned up in the background.

Backups are stored per user. You can see your own deployment records and roll back — a whole task or selected files — from **File → Backups**.

## Deploy channels

Each server uses one of two deploy channels, chosen in its settings dialog:

### SFTP — direct or via a bastion (default)

The classic path: EasyDeploy connects over SSH and uploads with SFTP. When the target is only reachable through a bastion (jump host), enable **Connect via bastion** in the server settings and enter the bastion address and credentials. EasyDeploy then connects to the bastion first and tunnels to the target (`direct-tcpip`, the ProxyJump equivalent) — no agent needed. Bastion and target are authenticated independently (password or private key each), and both go through host-key verification (TOFU): a new key is confirmed on first use, a changed key is refused.

Use this when the bastion allows TCP forwarding — most SSH gateways and cloud bastions do. If the bastion only offers an interactive menu and forbids forwarding, use the agent channel below.

### Agent — pull mode for isolated networks

For targets that are unreachable inbound (menu-only bastion, fully isolated network segment), the agent channel needs no inbound connection at all. Two pieces, shipped as one dependency-free jar (`easy-deploy-agent`, runs on JRE 8+):

- **Relay** — a tiny task queue. Run it somewhere both your desktop and the target network can reach, typically on the bastion or an artifact server: `java -jar easy-deploy-agent.jar relay --port 8765 --token <shared-secret>`
- **Agent** — a small pull worker on the target host. It polls the relay, executes whitelisted operations, and reports back: `java -jar easy-deploy-agent.jar agent --relay http://relay:8765 --token <shared-secret> --id agent-1 --roots /data/app,/data/backup`

In the server settings choose **Agent (relay pull)**, enter the relay URL, the agent ID and the relay token. Deployment, incremental sync, backups and rollback then work exactly as with SFTP — each remote operation becomes a relay task the agent executes locally. File operations are confined to the agent's `--roots`, and commands are limited to a whitelist (`md5sum`, `cp`, `rm`, `mkdir`, `retransform.sh`, `tail`). MCP remote-read tools (list/read/tail) are likewise limited to the agent roots on agent hosts.

The relay holds tasks only in memory (finished tasks for 30 minutes) — a restart drops pending work; redeploy to recreate it. One relay can front many agents; each agent's ID is its address.

## Supported project layouts

EasyDeploy reads the structure of the current repository when you select it, and again when you press F5 (Cmd+R).
It uses the first source that applies:

1. **Maven** (`pom.xml` in the repository root). EasyDeploy reads the pom files directly, so `mvn` is not needed for this step. It supports:
   - multi-module and nested aggregator projects, including modules declared only in profiles
   - parent inheritance, from a local parent pom or from the local Maven repository (for example `spring-boot-starter-parent`)
   - `${...}` properties
   - custom `sourceDirectory`, `outputDirectory` and `resources`
   - extra source and resource directories from `build-helper-maven-plugin`
   - generated sources under `target/generated-sources`
   - `source`, `target`, `release`, `encoding`, `parameters` and `annotationProcessorPaths` (for example Lombok) from `maven-compiler-plugin`
   - `war` modules (`src/main/webapp`)
2. **IntelliJ IDEA** (`.idea/modules.xml`). EasyDeploy reads each `.iml` file: source and resource folders, output folder, JDK, module dependencies, module libraries and project libraries. IDEA modules with the same directory as a Maven module are merged, and the JDK chosen in IDEA wins.
3. **Plain layout**. With neither file, the repository root is one module: `src/main/java` or `src`, output to `out/production/<name>`. Jars in `lib`, `libs` and `WEB-INF/lib` directories are added to the classpath.

### Compile

The compile step builds one changed `.java` file with `javac`. The classpath is the module's own output directory, plus:

- **Maven modules**: the dependencies Maven resolves. EasyDeploy runs `mvn compile dependency:build-classpath -Dmaven.main.skip=true` once for the whole project. Nothing is compiled or installed. Sibling modules resolve to their `target/classes` directories. The result is cached in `.easy-deploy-cache` and is refreshed when any `pom.xml` changes. The first run can take a while.
- **IDEA modules**: the output directories of the modules it depends on, and its libraries.

The JDK comes from the module's SDK in IDEA. If IDEA has none, EasyDeploy uses `/usr/libexec/java_home` on macOS, then `JAVA_HOME`, then the JDK that runs EasyDeploy. It skips any JDK older than the module's language level.

A module can only use classes from another module after that module has been compiled once. If `target/classes` of a dependency is empty, run `mvn compile` (or Build in IDEA) first.

### Deployed paths

Paths are relative to the server's project root directory. Every module deploys into the same root.

| Local file | Remote path |
|---|---|
| `.java` in a source directory | the `.class` file and its inner classes, by package, for example `com/acme/order/OrderService.class` |
| Other file in a source or resource directory | its path inside that directory, for example `mapper/OrderMapper.xml` |
| File in a `war` module's `src/main/webapp` | its path inside `webapp`, for example `WEB-INF/web.xml` |
| Any other file | its path from the repository root, without a leading `src/` |

This layout fits a deployment where the server's project root is an exploded `WEB-INF/classes` (or a classes directory that the application loads before its jars).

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
| `rollback` | Roll back a backup task. Optional `files` parameter rolls back only the given files; files the deployment newly added are deleted on rollback. |

### Safety design

- **Dry run first**: `deploy_files` makes no change unless the agent passes `dryRun=false` after the plan is confirmed.
- **Path blocklist**: writes to `/etc`, `/usr`, `/bin`, `/sbin`, `/boot` (and everything under them) and to the root directory `/` itself are refused.
- **No arbitrary commands**: there is no tool that runs a shell command on a server.
- **Audit log**: each tool call (tool name, argument summary, result, duration) is written to the `easy_mcp_audit_log` table.
- **Shared backups**: deployments made through MCP use the same backup records as the desktop app. Either side can roll back.

Logs go to `logs/easy-deploy-mcp.log`. In stdio mode, standard output carries the MCP protocol, so logs are written to a file only.

## Configuration

EasyDeploy keeps its settings in a local SQLite database, `setting.db`.

`setting.db`, `logs/`, `easy-deploy-package/` (zip output), `.easy-deploy-cache/`, `.easy-deploy.key` (the per-machine credential key) and `.easy-deploy-known_hosts` (trusted SSH host keys) are stored in the data directory:

- If you set `-Deasy.deploy.home=<dir>`, that directory.
- Otherwise the working directory, if it can be written to. This is how earlier versions worked, so an existing `setting.db` keeps working.
- Otherwise, for example when you start the macOS `.app` from Finder, the user data directory: `~/Library/Application Support/EasyDeploy` on macOS, `%APPDATA%\EasyDeploy` on Windows, `~/.local/share/EasyDeploy` on Linux.

The desktop app and the MCP server follow the same rule. To make them share one `setting.db`, start both from the same directory, or give both the same `-Deasy.deploy.home`.

| Table | Content |
|---|---|
| `easy_repo` | Repositories |
| `easy_host` | Servers (including auth type, private key path) |
| `easy_host_hook` | Hooks, hook timeout, incremental sync switch |
| `easy_backup_task` | Backup tasks |
| `easy_backup_file_list` | Files in each backup (including the new-file marker) |
| `easy_repo_credential` | Repository credentials |
| `easy_mcp_audit_log` | MCP audit log |

Back up `setting.db` from time to time. While the app is running, copy `setting.db-wal` and `setting.db-shm` too, or close the app first.

### Tuning properties

Set in `application.yml` (or as system properties) under `easy-deploy`:

| Property | Default | What it does |
|---|---|---|
| `upload-concurrency` | 4 | Parallel upload/detect connections per server |
| `backup-retention-days` | 30 | Backup tasks older than this can be cleaned up |
| `backup-keep-min-count` | 10 | Newest tasks per server that are always kept |
| `agent-result-timeout-seconds` | 120 | How long to wait for an agent task result |

## Known limitations

Please read this before you use EasyDeploy on important servers.

- **The credential key sits next to the database.** Passwords are encrypted with a per-machine key in `.easy-deploy.key` (readable only by your user). Anyone who can read both that file and `setting.db` can decrypt the stored passwords. Do not publish or share the data directory, and do not store high-privilege accounts.
- **SSH host key mismatch.** Use **View technical details** to compare the client and server algorithms. Upgrade the affected SSH server to support Ed25519 or RSA-SHA2 whenever possible.
- **Temporary compatibility for trusted hosts.** If an upgrade must wait and the server offers `ssh-rsa`, choose **Go to connection settings** or open **Edit server → Connection → Advanced connection settings · SSH host keys**. Enable compatibility only for the affected target or jump host. Test again, verify its fingerprint and save. Return to standard mode after upgrading.
- Compatibility adds `ssh-rsa` (SHA-1) as a last resort for host signatures only. Host key verification stays on, user authentication algorithms stay unchanged and `ssh-dss` remains disabled. New and copied hosts start in standard mode. Changing an address or port resets that endpoint. Review the compatibility column when importing saved configurations.
- **The MCP server cannot confirm unknown host keys.** There is no UI in stdio mode, so the first connection to a new server must be made (and the key confirmed) from the desktop app. Both share the same `.easy-deploy-known_hosts` when they share a data directory.
- **The compile step builds one file at a time.** It does not compile the files that depend on the changed file. When you change a class that other modules use, compile those modules too, or run a full build.
- **Maven profiles are not evaluated.** Modules from every profile are included, and settings inside profiles are ignored. Build extensions that rewrite the project model are not supported.
- **Hooks** run with `cmd /c` on Windows, with your login shell (`$SHELL -l -c`) on macOS so that tools installed with Homebrew are on the `PATH`, and with `sh -c` on Linux.
- **Hot reload needs a script on the server.** It calls `retransform.sh`, which EasyDeploy does not provide.

## Project structure

```
easy-deploy-dev/                  Maven multi-module project
├── easy-deploy-core/             Shared core (used by the app and the MCP server)
│   └── deploy, hooks, incremental sync, backup and rollback,
│       deploy channels (SFTP/jump/agent), repository readers, config storage,
│       credential encryption
├── easy-deploy-app/              JavaFX desktop app
├── easy-deploy-mcp/              MCP server (tools, security guard, audit)
└── easy-deploy-agent/            Standalone relay + deploy agent (zero deps, JRE 8+)
```

## Tech stack

- Java 21, Spring Boot 3.5.x
- JavaFX 21.0.12 (desktop UI)
- Spring AI 1.0.x (MCP server, stdio)
- SQLite
- JGit (Git) and SVNKit (SVN)
- JSch (mwiede fork) and Apache SSHD (SSH)

## Contributing

Issues and pull requests are welcome.

## License

[MIT](LICENSE)
