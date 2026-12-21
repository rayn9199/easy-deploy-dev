# EasyDeploy

English | [简体中文](README.zh-CN.md)

EasyDeploy is a small tool for deploying files to remote servers over SSH.
Pick the changed files from a Git or SVN repository, pick a server, and click Deploy.
EasyDeploy backs up the files it will overwrite, uploads only what changed, and can roll back later.

It comes in two forms:

- **Desktop app**: a JavaFX app on Spring Boot with an optional Streamable HTTP MCP service for clients such as Claude Code.
- **Standalone MCP server**: a stdio process for existing local integrations.

Both forms use the server configuration and backup records in `setting.db`.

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
- **English and Simplified Chinese**: the UI, deploy and compile messages, logs and standalone MCP tool text follow the selected language. See [Language](#language).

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
The choice is saved in `setting.db`. The standalone stdio server reads the same setting when it next starts.

The language applies to the desktop UI, including MCP settings and approvals, deploy and compile messages, log files, and stdio tool descriptions and results. Streamable HTTP protocol messages and tool descriptions use English.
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

### Desktop service (Streamable HTTP)

1. Open **Settings → MCP service** or click **MCP** in the toolbar. The service starts disabled. Choose **This computer only** and click **Start service** to listen at `http://127.0.0.1:17890/mcp` by default. Loopback can optionally start with EasyDeploy. Closing EasyDeploy stops the listener.
2. Under **Access management**, authorize each application separately. Choose a role, then select the **Tools**, hosts, optional environments and trusted **Git repositories** the client needs. Set an absolute remote root to enable remote operations within that scope. An empty environment selection allows any environment on the selected hosts.
3. Copy the client JSON when issuing the token and use it in a Streamable HTTP client that supports custom headers. The endpoint expects `Authorization: Bearer <token>`. Keep the copied configuration private.
4. Select a grant and choose **View token** to copy the token or configuration again. Tokens are encrypted with the machine key and verified by hash. Older grants only have a hash until the original token authenticates successfully once. If the token is lost and unavailable, revoke it and issue another. Protect the desktop account, database and `.easy-deploy.key`. Anyone with desktop access can view tokens.
5. Choose **Edit access** to change the role, tools and scope. Changes apply to the next request with the same token. **Select all** grants all tools for the current role. **Clear all** and save to disable every tool while retaining authentication. Revoke the grant to invalidate the token.

| Role | Tools it can be granted |
|---|---|
| Read only | Server, repository, backup, preset, task and deployment history queries. |
| Developer | Read-only tools plus file comparison, Java compilation, deployment, hot reload and task cancellation. |
| Operator | Developer tools plus rollback, backup creation and systemd restart. |

The role limits which tools can be granted. `tools/list` shows the schemas available to the current token after applying its scope and tool grants. Repository operations require selected checkouts. Remote operations require a remote root and selected hosts. Tools that accept `fileIds` also grant access to uploads. Existing tokens retain their original grants. Use **Edit access** to grant additional tools.

For a client with an `mcpServers` configuration, paste the JSON from EasyDeploy. The default loopback entry looks like this:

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

For SSH, verify and trust the host keys of the destination and any jump host in the desktop app first. For Relay, upgrade the remote EasyDeploy Agent alongside the desktop. Desktop MCP rejects file operations when an older agent cannot verify the path. Restrict write access to authorized directories and their parents to prevent other users from replacing paths after validation.

#### Private network access

In **Connection**, select **Private network (TLS)** and enter a specific private IPv4 address assigned to the EasyDeploy computer, the port, and a password-protected PKCS#12 file (`.p12` or `.pfx`) containing the server certificate and private key. The certificate must cover the selected IP address and be trusted by the client. Use the exact URL the app shows, such as `https://192.168.1.10:17890/mcp`. The service checks the request's host and any supplied origin against that URL.

LAN mode requires a manual start and the keystore password each time. The password is kept out of saved settings. All active tokens also work through the LAN listener. Keep the port on the private network and protect tokens as credentials.

#### Deploy files through the desktop service

With an authorized local root, a loopback client can pass absolute paths in `localFiles`. For LAN access, upload each file first. Uploads also work over loopback. In this example, `lan-ca.pem` is the CA certificate for the LAN service and `EASY_DEPLOY_MCP_TOKEN` holds the issued token.

```bash
curl --fail-with-body --cacert ./lan-ca.pem \
  -H "Authorization: Bearer ${EASY_DEPLOY_MCP_TOKEN}" \
  -H 'Content-Type: application/octet-stream' \
  --data-binary @./app.jar \
  'https://192.168.1.10:17890/upload?filename=app.jar'
```

Use the same token for the upload and MCP call. URL-encode the filename when needed. Each upload returns a `fileId` valid for 30 minutes or until the service stops. Each file can be up to 64 MiB. One deployment can include up to 16 files and 128 MiB total.

Call `list_servers` to find the host ID, then pass `host`, `remoteDir`, and one file source to `deploy_files`. For uploads, supply the returned IDs in `fileIds`. Start with `dryRun: true` to view the plan. For example, these are the arguments for a preview using an uploaded file:

```json
{
  "host": 7,
  "remoteDir": "/srv/my-app",
  "fileIds": ["<fileId from upload>"],
  "dryRun": true
}
```

A call with `dryRun: false` opens a desktop approval dialog with the target and the file snapshot's SHA-256 hashes. Approval applies to that request only. If declined or left unanswered for 90 seconds, the request is denied.

To roll back, an Operator uses `list_backups` and calls `rollback` with the `backupTaskId` and optional exact file paths in `files`. Every rollback needs desktop approval. Check recent requests and approval decisions in **MCP service → Audit log**.

#### Presets and background tasks

In **MCP service → Presets**, choose a name and host and configure the deployment directory, health URL, systemd unit or reload script. Blank fields disable the corresponding operations. For example, a preset named `staging-api` can fix the destination at `/srv/my-app` and the service at `my-app.service`. Clients with the required tool and host scope can discover it through `list_deploy_templates`. Use these arguments to preview `deploy_template`.

```json
{"template":"staging-api","fileIds":["<fileId from upload>"],"dryRun":true}
```

Use `list_repositories` to discover the opaque repository ID and `list_commits` for the full commit ID. To prepare a commit for host 7, pass the following arguments to `deploy_changes`. The preview prepares artifacts locally and leaves the remote files untouched.

```json
{"repository":"<repository ID>","commit":"<full commit ID>","host":7,"remoteDir":"/srv/my-app","dryRun":true}
```

Both calls return a `taskId`. Pass `{"taskId":"<task ID>"}` to `get_task_status` to see progress and the final `result`. `get_task_logs` shows recent events. Deployment tools default to previews. Submit a separate call with `dryRun: false` when ready for desktop approval. Batch deployment gathers approval for each host before writing and can return partial results if a later write fails.

Compilation, commit deployments, batch deployments, preset deployments, hot reload, restart and backup creation run in the background and require the `get_task_status` grant. `deploy_files` and `rollback` still return their results synchronously by default and support `async: true` with that grant. **Task center** shows recent work and can request cancellation. Cancellation stops at a safe point and leaves completed writes in place. Use backup IDs from the result to review or roll back those writes. The listener retains a bounded set of recent tasks and logs until it stops. Sanitized deployment history persists for `list_deployments` and `generate_deploy_report`. MCP clients can access only tasks and reports from their own authorization.

### Standalone server (stdio)

Run the standalone JAR locally:

```bash
java -jar easy-deploy-mcp/target/easy-deploy-mcp-0.1.jar
```

Add it to Claude Code:

```bash
claude mcp add easy-deploy -- java -jar /path/to/easy-deploy-mcp-0.1.jar
```

Other MCP clients (Claude Desktop, Cursor, and so on) accept the same command in their stdio server settings.

The stdio process has access to the local EasyDeploy configuration and local deployment files under the account that starts it. Use it with a trusted local client. The desktop service's tokens, per-client scopes, upload endpoint and approval dialog apply to Streamable HTTP.

### Tools

The desktop service offers 30 tools. These seven also work over stdio. The additional workflow tools and their approval and task features use Streamable HTTP.

| Tool | What it does |
|---|---|
| `list_servers` | List environment groups and servers. Passwords are masked. |
| `list_remote_dir` | List a remote directory. Read-only. |
| `read_remote_file` | Read a remote file. Read-only. |
| `tail_log` | Show the end of a remote log file. Read-only. |
| `deploy_files` | Deploy files. By default (`dryRun=true`) it only returns the plan. With `dryRun=false` it backs up first, then uploads. |
| `list_backups` | List backup records. |
| `rollback` | Roll back a backup task. Optional `files` parameter rolls back only the given files; files the deployment newly added are deleted on rollback. |

#### Additional desktop tools

| Tools | What they do |
|---|---|
| `list_repositories`, `list_commits`, `get_commit_changes` | Browse granted Git checkouts, recent commits and changed paths. |
| `compile_files` | Request approval to compile committed Java sources at HEAD and return staged artifact IDs. |
| `compare_files`, `deploy_changes`, `deploy_batch` | Compare staged files with the destination, deploy changed artifacts from a commit, or deploy the same files to up to 16 hosts. |
| `list_deploy_templates`, `deploy_template`, `hot_reload` | Discover presets, deploy to a fixed target, or deploy Java class files and run the preset reload script. |
| `check_connection`, `get_server_status`, `search_logs` | Test host access, read Linux metrics, and search recent log lines for literal text. |
| `health_check`, `get_service_status`, `restart_service` | Check a preset HTTP endpoint, query a systemd unit, or request approval to restart it. |
| `create_backup`, `compare_backup` | Request approval to back up specific files, or compare a backup with current remote files. |
| `get_task_status`, `get_task_logs`, `cancel_task` | Poll progress and results, read task events, or request cancellation. |
| `list_deployments`, `generate_deploy_report` | Read completed deployment history or retrieve the summary for a specific task. |

Git workflows use configured local checkouts. Commit selection is limited to the latest 100 commits reachable from HEAD. `deploy_changes` accepts up to 16 added or modified regular files and rejects commits with deletions. It compares each artifact with the remote file and skips identical content. Java compilation uses a desktop JDK and existing local class files and dependencies. Build scripts, dependency downloads and annotation processing are disabled. Compiling Java sources in a commit requires the `compile_files` grant and desktop approval, including during previews.

Linux metrics, systemd and hot reload require SSH. Hot reload requires a trusted absolute path ending in `/retransform.sh` outside client-writable directories. Use a health URL the desktop can reach over HTTP or HTTPS. The health check does not follow redirects. Log search reads a bounded tail and accepts optional local timestamps in `yyyy-MM-dd HH:mm:ss` format.

### Safety design

- **Dry run first**: `deploy_files` defaults to a preview. Over Streamable HTTP, a write request also requires desktop approval.
- **Path blocklist**: writes to `/etc`, `/usr`, `/bin`, `/sbin`, `/boot` (and everything under them) and to the root directory `/` itself are refused.
- **No arbitrary commands**: there is no tool that runs a shell command on a server.
- **Audit log**: the desktop service records redacted activity in the **Audit log** tab. The standalone server records tool calls in the `easy_mcp_audit_log` table.
- **Shared backups**: deployments made through MCP use the same backup records as the desktop app. Either side can roll back.

The standalone server writes logs to `logs/easy-deploy-mcp.log` and uses standard output for the MCP protocol.

## Configuration

EasyDeploy keeps its settings in a local SQLite database, `setting.db`.

`setting.db`, `logs/`, `easy-deploy-package/` (zip output), `.easy-deploy-cache/`, `.easy-deploy.key` (the per-machine credential key) and `.easy-deploy-known_hosts` (trusted SSH host keys) are stored in the data directory:

- If you set `-Deasy.deploy.home=<dir>`, that directory.
- Otherwise the working directory, if it can be written to. This is how earlier versions worked, so an existing `setting.db` keeps working.
- Otherwise, for example when you start the macOS `.app` from Finder, the user data directory: `~/Library/Application Support/EasyDeploy` on macOS, `%APPDATA%\EasyDeploy` on Windows, `~/.local/share/EasyDeploy` on Linux.

The desktop app and the standalone MCP server follow the same rule. To make them share one `setting.db`, start both from the same directory, or give both the same `-Deasy.deploy.home`. The desktop MCP service keeps its listener settings, encrypted tokens, token hashes, grants, presets, audit history and deployment history in `desktop-mcp.db` in the app's data directory.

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
- **SSH host keys must be trusted before using MCP.** Connect to a new SSH server in the desktop app and verify its fingerprint there. Both MCP transports use the trusted `.easy-deploy-known_hosts` in their data directory.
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
├── easy-deploy-app/              JavaFX desktop app and MCP listener lifecycle
├── easy-deploy-mcp-core/         Shared MCP tools, policy, audit and HTTP transport
├── easy-deploy-mcp/              Standalone stdio MCP server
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
