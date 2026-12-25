# pi-pocket-ssh

An Android client for the [Pi coding agent](https://pi.dev) that connects directly over **SSH** — no Tailscale, no extra server ports, no third-party relay.

Built with **Kotlin + Jetpack Compose (Material 3)**, **`com.github.mwiede:jsch`**, and **`pi --mode rpc`**.

## Features (V1 MVP)

- **Direct SSH Key Auth**: Import or paste OpenSSH / `.pem` / Ed25519 private keys, encrypted at rest using **Android Keystore (AES-256-GCM)**.
- **Server Probe & Live Memory Bar**: Test connectivity, check `pi --version`, and monitor `RAM / Swap` usage (handy on 1 GB cloud VMs).
- **Project Browser (`~/code`)**: List projects, create new folders with `git init`, and browse recent Pi sessions (`~/.pi/agent/sessions`).
- **Chat UI over `pi --mode rpc`**:
  - Streaming Markdown + fenced code blocks with one-tap copy
  - Collapsible `thinking` and tool-call cards (`read`, `write`, `edit`, `bash`)
  - Steer / Follow-up queuing during active runs + `Abort`
  - Model & thinking level switcher (`get_available_models`, `set_model`, `set_thinking_level`)
  - Extension UI dialog forwarding (`confirm`, `select`, `input`)
- **Quick Commands**: `/compact`, `git status`, `git diff`, `git push` (triggers GitHub Actions).
- **Emergency SSH Terminal Tab**: Interactive shell with mobile shortcut bar (`Esc`, `Ctrl+C`, `Tab`, `tmux`, `/provider`).
- **Zero Server-Side Compilation**: Push code and let **GitHub Actions** build the debug APK automatically.

## Modules

| Module | Type | Responsibility |
| :--- | :--- | :--- |
| `:core-rpc` | Kotlin JVM | Strict LF-only UTF-8 JSONL framing, Pi 1.x RPC protocol types, `PiRpcClient`, `TranscriptReducer`, unit tests |
| `:core-ssh` | Kotlin JVM | JSch SSH session manager, Exec / Shell / SFTP helpers, `ServerOps` |
| `:app` | Android Compose | UI screens, Keystore encryption, foreground keep-alive service, `MainViewModel` |

## Server Prerequisites

On your Linux server (recommended non-sudo user such as `dev`):
1. `pi` installed (`curl -fsSL https://pi.dev/install.sh | sh`)
2. At least one provider configured (`/login`, `~/.pi/agent/models.json`, or `@blueocean223/pi-provider`)
3. `tmux` installed (optional, for the terminal tab)
4. Workspace directory `~/code`

## Building (GitHub Actions — Recommended)

Push to `main` or manually trigger **Actions → Build Android APK**.
Download `pi-pocket-ssh-debug.apk` from the workflow Artifacts (or from Releases when pushing a tag like `v0.1.0`).

## Local Build (Optional, on a workstation with Android SDK)

```bash
gradle :core-rpc:test
gradle :app:assembleDebug
```

## Security Notes

- Keep SSH password authentication disabled on your server; use Ed25519 keys with a dedicated non-sudo user (`dev`).
- Never commit private keys, API keys, or `.env` files.
- Host key verification uses TOFU (`known_hosts` stored privately in app internal storage) with clear fingerprint display on first connection.

## License

MIT
