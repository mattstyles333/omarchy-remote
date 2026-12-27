# Troubleshooting

## Daemon logs & status

```bash
systemctl --user status omarchy-remoted
journalctl --user -u omarchy-remoted -n 50 --no-pager
curl -sf http://127.0.0.1:17842/health
```

Restart the daemon:

```bash
systemctl --user restart omarchy-remoted
```

## OpenTunnel status

Check whether OpenTunnel is running and forwarding to `127.0.0.1:17842`:

```bash
opentunnel status
opentunnel route list
```

Make sure OpenTunnel forwards to `127.0.0.1:17842` (public port), **never** `127.0.0.1:17843` (local admin port).

## The phone connects but nothing moves

The daemon talks to the running Hyprland session directly. No root access, `ydotool` or `/dev/uinput` rule is needed.

1. Check the version: `~/.local/bin/omarchy-remoted --version` must be 0.3.0 or newer. Older versions cannot control Omarchy 4's Hyprland. Update with `bin/omarchy-remote-setup --download`.
2. Open the **Remote** panel. **Input** should say **Working**. If it says **Not available**, no Hyprland session answered: log in to the desktop, or restart the daemon.
3. When Hyprland refuses a command, the phone shows an error and the reason is in the log: `journalctl --user -u omarchy-remoted -n 50 --no-pager`.

## QR code & pairing tips

- Confirm the daemon is healthy (`curl -sf http://127.0.0.1:17842/health`).
- Open the **Remote** icon in the Omarchy bar → **Pair** tab to generate a fresh QR code.
- If the phone cannot reach the tunnel URL, check `opentunnel status` and verify your phone has internet access.
- Avoid pasting or sharing screenshots containing a live pairing QR code or `control.token`.

## Reloading the Omarchy shell

After updating or re-abling the plugin:

```bash
omarchy plugin enable mattstyles333.remote
```

If the bar icon does not refresh, restart the Omarchy shell from your session menu or reload Quickshell.

## Android APK says "package conflicts with an existing package"

Releases `v0.4.0` and earlier were signed with ephemeral debug keys. Uninstall the older app once, install `v0.4.1` or newer, and pair again. From `v0.4.1` onward, releases share a persistent signing key so updates install in place without uninstalling.
