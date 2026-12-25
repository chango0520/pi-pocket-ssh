# Architecture Overview

```text
Android App (:app, Kotlin + Compose + Material 3)
  ├─ KeystoreCipher (AES/GCM/NoPadding in AndroidKeyStore)
  ├─ HostRepository (encrypted private key + host metadata)
  ├─ SshForegroundService (keeps SSH active with notification)
  └─ MainViewModel
       ├─ :core-ssh (mwiede/jsch)
       │    ├─ SSH Exec ──► pi --mode rpc (cwd = ~/code/<project>)
       │    ├─ SSH Exec ──► ServerOps (probe, RAM/Swap, ls ~/code, git ops, sessions)
       │    └─ SSH Shell ─► Interactive emergency terminal (tmux / bash / /provider)
       └─ :core-rpc (pure Kotlin/JVM)
            ├─ JsonlFramer (strict LF byte framing + UTF-8 streaming decode)
            ├─ PiRpcClient (id correlation + event SharedFlow + stderr log flow)
            └─ TranscriptReducer (streaming text/thinking/tool-call reconstruction)
```

## Why This Design?
- **No Tailscale / VPN conflict**: Uses existing port 22 SSH key authentication.
- **No server daemon required in V1**: Pi saves sessions to `~/.pi/agent/sessions/*.jsonl`, so reconnects can resume with `--continue` or `--session <path>`.
- **V2 Evolution Path**: Add a tiny (<10 MB RSS) Go daemon bound strictly to `127.0.0.1` and connect through SSH local port forwarding so runs survive long offline periods.
- **Offloaded Builds**: All Gradle/Android builds run on GitHub Actions, never on the 1 GB cloud VM.
