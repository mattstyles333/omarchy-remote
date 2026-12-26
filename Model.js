.pragma library

function parse(text, fallback) {
  if (!text) return fallback
  try {
    const value = JSON.parse(text)
    return value === null || value === undefined ? fallback : value
  } catch (err) {
    return fallback
  }
}

function trimToken(text) {
  if (!text) return ""
  return String(text).replace(/^\s+|\s+$/g, "")
}

function adminBaseUrl(port) {
  const p = Number(port)
  const valid = Number.isInteger(p) && p >= 1024 && p <= 65535 ? p : 17843
  return "http://127.0.0.1:" + valid
}

function adminUrl(port, path) {
  const p = path && path.startsWith("/") ? path : "/" + (path || "")
  return adminBaseUrl(port) + p
}

function age(epochSecondsOrMs, nowMs) {
  const raw = Number(epochSecondsOrMs)
  if (!raw || raw <= 0) return "never"
  // Daemon stores unix epoch seconds; handle ms defensively.
  const thenMs = raw < 1e12 ? raw * 1000 : raw
  const now = nowMs || Date.now()
  const sec = Math.max(0, Math.floor((now - thenMs) / 1000))
  if (sec < 5) return "just now"
  if (sec < 60) return sec + "s ago"
  const min = Math.floor(sec / 60)
  if (min < 60) return min + "m ago"
  const hr = Math.floor(min / 60)
  if (hr < 24) return hr + "h ago"
  const days = Math.floor(hr / 24)
  return days + "d ago"
}

function formatCountdown(seconds) {
  const s = Math.max(0, Math.floor(Number(seconds) || 0))
  const m = Math.floor(s / 60)
  const rem = s % 60
  return m + ":" + (rem < 10 ? "0" + rem : String(rem))
}

function tunnelLabel(state) {
  switch (state) {
    case "up": return "Tunnel up"
    case "starting": return "Starting…"
    case "missing": return "opentunnel missing"
    case "down": return "Tunnel down"
    default: return state ? String(state) : "Unknown"
  }
}

function statusSummary(status) {
  if (!status || !status.running) return "Daemon stopped"
  const tunnel = tunnelLabel(status.tunnel_state)
  const count = Number(status.connected_count) || 0
  if (count > 0) return count + (count === 1 ? " phone connected · " : " phones connected · ") + tunnel
  return "Ready · " + tunnel
}

function initialStatus() {
  return {
    running: false,
    host: "",
    port: 17842,
    tunnel_state: "down",
    tunnel_url: "",
    lan_url: "",
    connected_count: 0,
    paired_count: 0,
    uinput_ready: false,
    active_pair: null
  }
}
