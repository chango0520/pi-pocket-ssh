# pi-pocket-ssh — Agent Instructions

## Build Rules (CRITICAL)
- This repo is designed to be edited on a low-spec server (`dev` user, ~836 MiB RAM + 2 GiB Swap) and compiled in **GitHub Actions** (`.github/workflows/build-apk.yml`).
- **DO NOT** run `./gradlew assembleDebug`, `gradle :app:assembleDebug`, Android SDK builds, or heavy JVM daemons on a low-RAM server.
- All APK compilation and CI tests run in GitHub Actions on `push` / `workflow_dispatch`.
- On low-RAM hosts, stick to editing code, syntax reviews, `git status` / `git diff`, and `git push`.

## Architecture
- `:core-rpc` — Pure Kotlin JVM module: strict LF-only UTF-8 JSONL framer, verified `pi --mode rpc` command/event types, `PiRpcClient`, and pure `TranscriptReducer`.
- `:core-ssh` — Pure Kotlin JVM module: `com.github.mwiede:jsch` SSH wrapper (Ed25519/OpenSSH key auth, Exec, Shell, SFTP) and `ServerOps` helpers.
- `:app` — Android Jetpack Compose (Material 3) UI, Android Keystore AES-GCM private key encryption, foreground service, and `MainViewModel`.

## Protocol Truth
- Always consult `docs/pi-rpc-protocol.md` before changing RPC commands, responses, or streaming event handling.
- Strict rule: **split stdout records on `\n` (LF) only**; never use readers that split on `U+2028`/`U+2029`.
- Never mix `stderr` into the JSONL parser.
- Never hardcode SSH private keys, API keys, host IPs, or tokens in code or tests.

## Language
- Default reply language: concise Simplified Chinese.
