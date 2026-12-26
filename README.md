# Omarchy Remote

Control your Omarchy PC from your Android phone over OpenTunnel with QR pairing. Built in Blood `0.0.23` with Lifeblood's UI kit, a standalone Omarchy 4 shell plugin, a native Linux daemon (`omarchy-remoted`), and a standalone Android APK.

## Features
- Trackpad with tap, right-click, drag, scroll, and 2-/3-finger multitouch gestures
- Keyboard and text typing bar
- Volume, mute, brightness, and media playback controls
- Hyprland workspace switching, window focus/close/float/fullscreen
- Clipboard sync (push/pull)
- Custom quick-action macros (`~/.config/omarchy-remote/macros.json`)
- Safe hold-to-confirm power actions (lock, display off, sleep)

## Architecture
- **Omarchy plugin** (repo root): `BarWidget.qml`, `Panel.qml`, `Service.qml` talking to the local admin listener on `127.0.0.1:17843` with `X-Control-Token`.
- **PC daemon** (`omarchy-remoted`): dual-port HTTP/1.1 + RFC 6455 WebSocket daemon. Public/tunneled port `127.0.0.1:17842` serves `/health`, `/v1/pair`, `/v1/state`, `/v1/cmd`, and `/v1/ws`. Local admin port `127.0.0.1:17843` is never routed by OpenTunnel.
- **OpenTunnel**: terminates TLS (`https://<route>.<id>.opentunnel.xyz`) and forwards to `127.0.0.1:17842`.
- **Android APK** (`Omarchy Remote`): Kotlin + OkHttp HTTPS/WSS + Camera2/ZXing QR scanner wrapping the Blood `libremote.so` UI.

## Install

### 1. Omarchy Plugin
```sh
omarchy plugin add <git-url> --enable
# Later updates:
omarchy plugin update mattstyles333.remote
```

### 2. Daemon (`omarchy-remoted`) & OpenTunnel
Install the bundled prebuilt `bin/omarchy-remoted-linux-x86_64` to `~/.local/bin/omarchy-remoted`, configure and start `omarchy-remoted.service`, and verify `/health` (no Blood compiler required on x86_64 Linux):
```sh
./bin/omarchy-remote-setup
```
To build from source instead (requires Blood `0.0.23` and clang):
```sh
./bin/omarchy-remote-setup --build
```
Install [OpenTunnel](https://github.com/anomalyco/opentunnel) (`yay -S opentunnel-bin`) if you want remote HTTPS access outside your LAN. Pair your phone from the Omarchy Remote bar panel by scanning the displayed QR code (`omarchy-remote://pair?u=...&c=...&n=...`).

### 3. Android APK
```sh
cd blood
../tools/blood.sh build remote_ui.load --emit cdylib --target android-arm64
cd ../android
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Development
```sh
cd blood
../tools/blood.sh pkg fetch
../tools/blood.sh check .
../tools/blood.sh lint .
```
