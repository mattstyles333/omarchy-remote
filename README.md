# Omarchy Remote

Control your Omarchy PC from your Android phone over OpenTunnel with QR pairing. Built with a standalone Omarchy 4 shell plugin, a native Linux daemon (`omarchy-remoted`) in Blood `0.0.25`, and a standalone Android APK.

## Features

- **Trackpad & gestures:** tap, right-click, drag, scroll, and multi-finger gestures
- **Keyboard & IME:** text typing bar and direct key input
- **Media, volume & brightness:** playback controls, volume/mute, and display brightness
- **Hyprland control:** workspaces, windows (focus/close/float/fullscreen), and custom macros
- **Clipboard share:** push and pull clipboard text
- **Safe power actions:** hold-to-confirm Lock, Display Off, and Sleep
- **Themes:** Signal, Land, and Glass Blood UI themes
- **Multiple PCs:** pair and switch between multiple Omarchy computers from the top bar or Settings
- **Zero-config TLS:** OpenTunnel blind TLS forwarding + QR pairing

## Download Android APK

- **Latest release APK:** [omarchy-remote.apk](https://github.com/mattstyles333/omarchy-remote/releases/latest/download/omarchy-remote.apk)
- **All releases:** [GitHub Releases](https://github.com/mattstyles333/omarchy-remote/releases)

## Install with an AI Agent (1 prompt)

Paste this into your AI coding agent on your Omarchy PC:

> Install and verify Omarchy Remote on this machine by following `https://github.com/mattstyles333/omarchy-remote/blob/main/docs/agent-install.md`.

## Manual Install (Omarchy PC)

```bash
yay -S opentunnel-bin
omarchy plugin add https://github.com/mattstyles333/omarchy-remote.git --enable
~/.config/omarchy/plugins/mattstyles333.remote/bin/omarchy-remote-setup
```

Update later:

```bash
omarchy plugin update mattstyles333.remote && ~/.config/omarchy/plugins/mattstyles333.remote/bin/omarchy-remote-setup
```

No Blood compiler is needed on x86_64 Linux — setup installs the bundled `bin/omarchy-remoted-linux-x86_64` binary.

## Pair Your Phone

1. Install [omarchy-remote.apk](https://github.com/mattstyles333/omarchy-remote/releases/latest/download/omarchy-remote.apk) on your Android phone.
2. Open the **Remote** icon in your Omarchy bar and switch to the **Pair** tab.
3. Tap **Scan QR Code** on your phone and scan the code.

## Documentation

- [AI Agent Install Guide](docs/agent-install.md)
- [Architecture](docs/architecture.md)
- [Custom Macros](docs/macros.md)
- [Troubleshooting](docs/troubleshooting.md)
- [AGENTS.md](AGENTS.md)

## Building from Source

Daemon (`omarchy-remoted`, requires Blood `0.0.25` and clang):

```bash
cd blood
../tools/blood.sh pkg fetch
../tools/blood.sh build remote_daemon.main -o ../build/omarchy-remoted
```

Android APK:

```bash
cd blood
../tools/blood.sh build remote_ui.load --emit cdylib --target android-arm64
cd ../android
./gradlew :app:assembleDebug
```

## License

[MIT](LICENSE)
