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

## `/dev/uinput` vs `ydotool` / `wtype`

For smooth trackpad and keyboard input, `omarchy-remoted` prefers `/dev/uinput`. Check access:

```bash
test -w /dev/uinput && echo "writable" || echo "not writable"
```

If it is not writable, run these once and log out/back in:

```bash
echo 'KERNEL=="uinput", GROUP="input", MODE="0660", OPTIONS+="static_node=uinput"' | sudo tee /etc/udev/rules.d/99-omarchy-uinput.rules
sudo udevadm control --reload-rules && sudo udevadm trigger /dev/uinput
sudo usermod -aG input "$USER"
```

If you cannot grant `/dev/uinput` access, ensure `ydotool` or `wtype` is installed as a fallback.

## QR code & pairing tips

- Confirm the daemon is healthy (`curl -sf http://127.0.0.1:17842/health`).
- Open the **Remote** icon in the Omarchy bar → **Pair** tab to generate a fresh QR code.
- If the phone cannot reach the tunnel URL, check `opentunnel status` and verify your phone has internet access.
- Avoid pasting or sharing screenshots containing a live pairing QR code or `control.token`.

## Reloading the Omarchy shell

After updating or re-enabling the plugin:

```bash
omarchy plugin enable mattstyles333.remote
```

If the bar icon does not refresh, restart the Omarchy shell from your session menu or reload Quickshell.
