# AGENTS.md — omarchy-remote

Standalone Omarchy 4 shell plugin, native Linux Blood daemon (`omarchy-remoted`), and Android APK (`Omarchy Remote`) using a Blood UI kit and OpenTunnel + QR pairing.

**Installing on a user's Omarchy PC?** Follow [`docs/agent-install.md`](docs/agent-install.md).

## Layout
- Repo root (`manifest.json`, `Service.qml`, `BarWidget.qml`, `Panel.qml`, `Model.js`, `Qr.js`, `pages/`): Omarchy v4.6.1 plugin (`mattstyles333.remote`).
- `bin/omarchy-remote-setup`: installs `omarchy-remoted` to `~/.local/bin/omarchy-remoted` and configures `omarchy-remoted.service`.
- `blood/workspace.blood`: Blood `0.0.30` workspace (`proto`, `kit`, `daemon`, `phone`).
- `blood/proto/`: shared `remote_proto` package (structs, command constructors, JSON codecs, `build_pair_uri`).
- `blood/kit/`: Blood UI kit (`look`, `parts`, `hold`, `fonts`, `settings_rows`, etc.).
- `blood/daemon/`: native Linux PC daemon (`omarchy-remoted`).
- `blood/phone/`: Android Blood UI (`libremote.so`).
- `android/`: Gradle + Kotlin shell (`dev.mattstyles333.omarchyremote`, OkHttp HTTPS/WSS, Camera2+ZXing QR scanner, `BloodView`).
- `tools/blood.sh`: wrapper pinning Blood `0.0.30` and `BLOOD_CC`.
- `docs/`: `agent-install.md`, `architecture.md`, `macros.md`, `troubleshooting.md`.

## Fast Checks & Builds
- Repo check: `./scripts/check.sh`
- Blood check: `cd blood && ../tools/blood.sh pkg fetch && ../tools/blood.sh check . && ../tools/blood.sh lint .`
- Bandage check (additive; structural/dead-code/duplication/lint, not a type checker): `cd blood && bandage --fail-on warn .`
  - Trace a symbol before deleting: `cd blood && bandage trace --cut <sym>`
  - Preview lint autofixes: `cd blood && bandage lint --fix --dry-run .`
  - `blood/bandage.toml` declares the daemon entry, Android JNI/C-ABI exports, package boundaries, and suppression warnings; keep `blood check .` and `blood lint .` as the compiler checks.
- Pre-push hooks: `.pre-commit-config.yaml` runs `bandage`, `blood check` + `blood lint`, and `./scripts/check.sh` via `prek`. Install once per clone: `prek install --hook-type pre-push --allow-missing-config` (add `--scope repo` on Git < 2.54 or inside a worktree).
- Daemon build: `cd blood && ../tools/blood.sh build remote_daemon.main -o ../build/omarchy-remoted`
- Android UI build: `cd blood && ../tools/blood.sh build remote_ui.load --emit cdylib --target android-arm64`
- Do not commit `.blood/`, `build/`, `*.apk`, or `*.so`.

## Rules
- **Dual-port trust boundary:** Public/tunneled port `127.0.0.1:17842` never exposes admin or pairing-code creation routes. All `/v1/*` and `/v1/ws` routes require a paired bearer token (except `GET /health` and `POST /v1/pair`).
- **Local admin isolation:** `127.0.0.1:17843` is never tunneled and requires `X-Control-Token` matching `~/.local/state/omarchy-remote/control.token` (`0600`).
- **Secrets hygiene:** Never log or pass tokens, pairing codes, typed text, or clipboard payloads in process argv or output. State dir `0700`, files `0600`.
- **Safe power actions:** Lock, display off, and sleep require hold-to-confirm on the phone.
- **No Blood pre-alpha TLS/crypto for transport:** OpenTunnel terminates TLS; Android uses OkHttp HTTPS/WSS.
- **No new test suites & no Android emulator** in repo workflows; verify with `scripts/check.sh`, `blood check`, `blood lint`, and compile checks.
