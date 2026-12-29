# Architecture

Omarchy Remote connects an Android phone to an Omarchy 4 Linux PC over HTTPS/WSS using OpenTunnel for TLS termination and a dual-port local daemon.

## Repository Layout

| Path | Role |
|---|---|
| `manifest.json`, `BarWidget.qml`, `Panel.qml`, `Service.qml`, `Model.js`, `Qr.js`, `pages/` | Omarchy v4.6.1 shell plugin (`mattstyles333.remote`) |
| `bin/omarchy-remote-setup` | Installs `omarchy-remoted` and configures `omarchy-remoted.service` |
| `blood/proto/` | Shared `remote_proto` structs, command constructors, JSON codecs, `build_pair_uri` |
| `blood/kit/` | Blood UI kit (`look`, `parts`, `hold`, `fonts`, `settings_rows`) |
| `blood/daemon/` | Native Linux PC daemon (`omarchy-remoted`) |
| `blood/phone/` | Android Blood UI (`libremote.so`) |
| `android/` | Kotlin + Gradle shell (`dev.mattstyles333.omarchyremote`) |
| `tools/blood.sh` | Wrapper pinning Blood `0.0.26` and `BLOOD_CC` |

## Dual-Port OpenTunnel Trust Boundary

`omarchy-remoted` listens on two separate localhost ports:

- **Public/tunneled port (`127.0.0.1:17842`)** — exposed by OpenTunnel (`https://<route>.<id>.opentunnel.xyz`).
  - Serves `GET /health`, `POST /v1/pair`, `GET /v1/state`, `POST /v1/cmd`, and `GET /v1/ws` (RFC 6455 WebSocket).
  - Never exposes admin routes or pairing-code creation.
  - All `/v1/*` and `/v1/ws` routes require a paired device bearer token except `GET /health` and `POST /v1/pair`.
- **Local admin port (`127.0.0.1:17843`)** — never tunneled by OpenTunnel.
  - Used by the Omarchy shell plugin (`Service.qml`).
  - Requires `X-Control-Token` matching `~/.local/state/omarchy-remote/control.token` (`0600`).

OpenTunnel terminates TLS so Blood does not handle transport cryptography directly.

## Protocol & WebSocket Framing

- Pairing QR URI format: `omarchy-remote://pair?u=<tunnel-url>&c=<pair-code>&n=<device-name>`
- Commands are sent as JSON ops over `POST /v1/cmd` or as RFC 6455 WebSocket text frames on `/v1/ws`.
- State snapshots (volume, brightness, media, workspaces, active window, macros) are returned by `GET /v1/state`.

## Controlling the PC

- `hypr.blood` finds the running Hyprland (it can start after the daemon, or restart) and sends requests over its socket. Omarchy 4 configures Hyprland in Lua, so commands are Lua dispatchers such as `hl.dsp.focus({ workspace = "2" })`; the older form is tried if that is refused. Anything but `ok` is reported to the phone.
- `wayland.blood` is a small Wayland client. It creates a virtual pointer and virtual keyboards, so no root setup or helper program is needed. Buttons are released when a phone disconnects.
- `os.blood` holds clock, random, and child process helpers. The daemon has no C sources.

## Android Kotlin ↔ Blood `BloodView` Bridge

- Kotlin handles Android platform services: OkHttp HTTPS/WSS transport, Camera2 + ZXing QR scanning, secure token storage, and lifecycle events.
- Blood renders the interactive UI (`libremote.so`) inside `BloodView` with Signal, Land, and Glass themes.

## Building from Source

```bash
# Daemon
cd blood
../tools/blood.sh pkg fetch
../tools/blood.sh build remote_daemon.main -o ../build/omarchy-remoted

# Android UI + APK
../tools/blood.sh build remote_ui.load --emit cdylib --target android-arm64
cd ../android
./gradlew :app:assembleDebug
```
