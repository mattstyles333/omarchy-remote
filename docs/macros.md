# Custom Macros

Omarchy Remote loads quick-action macros from `~/.config/omarchy-remote/macros.json`.

## Schema

```json
[
  {
    "id": "open-terminal",
    "label": "Terminal",
    "cmd": ["hyprctl", "dispatch", "exec", "kitty"]
  }
]
```

| Field | Type | Description |
|---|---|---|
| `id` | string | Unique identifier used by the phone when triggering the macro |
| `label` | string | Display name shown on the phone |
| `cmd` | string[] | Command and arguments executed directly without a shell |

## Default Omarchy Macros

If no custom file exists, sensible Omarchy defaults are exposed (such as launching a terminal, opening the launcher, or toggling layout/window actions).

## Security Note

Macros are **allowlisted by `id`**: the phone can only request a macro `id` defined in `~/.config/omarchy-remote/macros.json`. It cannot send arbitrary shell commands over the network.

Keep `~/.config/omarchy-remote/` private (`0700`) and avoid placing secrets inside macro arguments.

## Examples

```json
[
  {
    "id": "terminal",
    "label": "Terminal",
    "cmd": ["hyprctl", "dispatch", "exec", "alacritty"]
  },
  {
    "id": "browser",
    "label": "Browser",
    "cmd": ["hyprctl", "dispatch", "exec", "chromium"]
  },
  {
    "id": "fullscreen",
    "label": "Fullscreen",
    "cmd": ["hyprctl", "dispatch", "fullscreen", "0"]
  }
]
```

Restart `omarchy-remoted` after editing `macros.json`:

```bash
systemctl --user restart omarchy-remoted
```
