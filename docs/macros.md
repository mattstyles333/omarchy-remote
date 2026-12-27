# Custom Macros

Omarchy Remote loads quick actions from `~/.config/omarchy-remote/macros.json`. The file is created with the defaults on first start.

## Schema

```json
{
  "macros": [
    { "id": "term", "label": "Terminal", "icon": "terminal", "command": "omarchy-launch-terminal" }
  ]
}
```

| Field | Type | Description |
|---|---|---|
| `id` | string | Unique name the phone sends to run the action |
| `label` | string | Name shown on the phone |
| `icon` | string | Icon name |
| `command` | string | Shell command, started inside the Hyprland session |

Hyprland dispatchers use the Lua form on Omarchy 4:

```json
{ "id": "full", "label": "Fullscreen", "icon": "maximize", "command": "hyprctl dispatch 'hl.dsp.window.fullscreen({ mode = \"fullscreen\" })'" }
```

Default actions written by 0.2.3 and older did not work on Omarchy 4. They are corrected when the file is loaded; commands you changed are left alone.

## Security Note

Macros are **allowlisted by `id`**: the phone can only run an `id` defined in this file. It cannot send shell commands over the network.

Keep `~/.config/omarchy-remote/` private (`0700`) and do not put secrets in commands.

Restart the daemon after editing the file:

```bash
systemctl --user restart omarchy-remoted
```
