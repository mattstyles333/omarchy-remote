# AI Agent Install Guide — Omarchy Remote

Follow these steps in order to install and verify Omarchy Remote on an Omarchy Linux PC.

## Rules for the agent

- **Never print or log** `~/.local/state/omarchy-remote/control.token`, `devices.json`, or pairing codes.
- **Never edit** files inside `~/.config/omarchy/plugins/mattstyles333.remote` directly unless you are actively developing the plugin.
- Ask the user before running any `sudo` command (such as the optional `/dev/uinput` setup below).

## Steps

### 1. Check prerequisites

Verify required tools are available:

```bash
for cmd in opentunnel hyprctl wpctl brightnessctl wl-copy; do
  command -v "$cmd" >/dev/null && echo "[ok] $cmd" || echo "[missing] $cmd"
done
```

If `opentunnel` is missing, install it:

```bash
yay -S opentunnel-bin
```

### 2. Install or update the Omarchy plugin

Check whether `mattstyles333.remote` is already installed:

```bash
omarchy plugin list
```

- If **not installed**:
  ```bash
  omarchy plugin add https://github.com/mattstyles333/omarchy-remote.git --enable
  ```
- If **already installed**:
  ```bash
  omarchy plugin update mattstyles333.remote && omarchy plugin enable mattstyles333.remote
  ```

### 3. Run setup

```bash
~/.config/omarchy/plugins/mattstyles333.remote/bin/omarchy-remote-setup
```

This installs the bundled `bin/omarchy-remoted-linux-x86_64` to `~/.local/bin/omarchy-remoted` and enables `omarchy-remoted.service`. No Blood compiler is required on x86_64 Linux.

### 4. Verify daemon & admin status

Check the service and public health endpoint:

```bash
systemctl --user is-active omarchy-remoted
curl -sf http://127.0.0.1:17842/health
```

Check the local admin endpoint without printing the token:

```bash
curl -sf -H @<(printf 'X-Control-Token: %s\n' "$(cat ~/.local/state/omarchy-remote/control.token)") http://127.0.0.1:17843/admin/status
```

### 5. Check `/dev/uinput` writability

```bash
test -w /dev/uinput && echo "[ok] /dev/uinput writable" || echo "[missing] /dev/uinput not writable"
```

If `/dev/uinput` is **not** writable, give the user these three commands to run once themselves:

```bash
echo 'KERNEL=="uinput", GROUP="input", MODE="0660", OPTIONS+="static_node=uinput"' | sudo tee /etc/udev/rules.d/99-omarchy-uinput.rules
sudo udevadm control --reload-rules && sudo udevadm trigger /dev/uinput
sudo usermod -aG input "$USER"
```

Remind the user to log out and back in after adding themselves to the `input` group.

### 6. Hand back to the user

Share the Android APK download link and pairing steps:

- Download APK: `https://github.com/mattstyles333/omarchy-remote/releases/latest/download/omarchy-remote.apk`
- On the PC: click the **Remote** icon in the Omarchy bar and open the **Pair** tab.
- On the phone: open **Omarchy Remote**, tap **Scan QR Code**, and scan the code.
