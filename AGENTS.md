# AGENTS.md — omarchy-remote

Standalone Omarchy 4 shell plugin, native Linux Blood daemon (`omarchy-remoted`), and Android APK (`Omarchy Remote`) using Lifeblood's Blood UI kit and OpenTunnel + QR pairing.

## Layout
- Repo root (`manifest.json`, `Service.qml`, `BarWidget.qml`, `Panel.qml`, `Model.js`, `Qr.js`, `pages/`): Omarchy v4.6.1 plugin (`mattstyles333.remote`).
- `bin/omarchy-remote-setup`: installs `omarchy-remoted` to `~/.local/bin/omarchy-remoted`.
- `blood/workspace.blood`: Blood 0.0.23 workspace (`members`: `proto`, `kit`, and later `daemon`, `phone`).
- `blood/proto/`: shared `remote_proto` package (`@derive(std.Json)` structs, command constructors, JSON codecs, `build_pair_uri`).
- `blood/kit/`: Lifeblood UI kit copied from `folio-launcher` (`look`, `parts`, `hold`, `fonts`, `settings_rows`, etc.).
- `blood/daemon/`: native Linux PC daemon (`omarchy-remoted`, added in c4).
- `blood/phone/`: Android Blood UI (`libremote.so`, added in c5).
- `android/`: standalone Gradle + Kotlin shell (`dev.mattstyles333.omarchyremote`, OkHttp HTTPS/WSS, Camera2+ZXing QR scanner, `BloodView`).
- `tools/blood.sh`: wrapper pinning Blood `0.0.23` and `BLOOD_CC`.

## Commands
- `cd blood && ../tools/blood.sh pkg fetch && ../tools/blood.sh check . && ../tools/blood.sh lint .`
- Do not commit `.blood/`, `build/`, `*.apk`, or `*.so`.

## Rules & Invariants
- **Dual-port trust boundary:** Public/tunneled port `127.0.0.1:17842` never exposes admin or pairing-code creation routes. All `/v1/*` and `/v1/ws` routes require a paired bearer token (except `GET /health` and `POST /v1/pair`).
- **Local admin isolation:** `127.0.0.1:17843` is never tunneled and requires `X-Control-Token` matching `~/.local/state/omarchy-remote/control.token` (`0600`).
- **Secrets hygiene:** Never log or pass tokens, pairing codes, typed text, or clipboard payloads in process argv. State dir `0700`, files `0600`.
- **Safe power actions:** Lock, display off, and sleep require explicit hold-to-confirm (`kit.hold_button`) on the phone.
- **No Blood pre-alpha TLS/crypto for transport:** OpenTunnel terminates real TLS; Android uses OkHttp HTTPS/WSS.
- **No new test suites** (owner rule); verify with `blood check`, `blood lint`, `blood build`, and Android compile checks.
