import QtQuick
import Quickshell
import Quickshell.Io
import "Model.js" as Model

Item {
  id: root
  property var manifest: null
  property var shell: null
  readonly property string home: Quickshell.env("HOME")
  readonly property string tokenPath: home + "/.local/state/omarchy-remote/control.token"
  readonly property string daemonBin: home + "/.local/bin/omarchy-remoted"

  property var settings: null
  readonly property int daemonPort: Number(settings?.daemonPort ?? manifest?.barWidget?.defaults?.daemonPort ?? 17842)
  readonly property int adminPort: Number(settings?.adminPort ?? manifest?.barWidget?.defaults?.adminPort ?? 17843)
  readonly property bool autoStartDaemon: Boolean(settings?.autoStartDaemon ?? manifest?.barWidget?.defaults?.autoStartDaemon ?? true)
  readonly property bool showConnectedCount: Boolean(settings?.showConnectedCount ?? manifest?.barWidget?.defaults?.showConnectedCount ?? true)

  property string controlToken: ""
  property var status: Model.initialStatus()
  property var devices: []
  property bool busy: false
  property bool hasToken: controlToken !== ""
  property bool panelOpen: false
  property string lastError: ""
  property bool startAttempted: false
  property int pairCountdown: 0
  property bool retryingAuth: false
  property var pendingAuthRetries: []

  readonly property bool running: Boolean(status?.running)
  readonly property bool dimmed: !running
  readonly property int connectedCount: Number(status?.connected_count ?? 0)
  readonly property string tunnelState: String(status?.tunnel_state ?? "down")
  readonly property string tunnelUrl: String(status?.tunnel_url ?? "")
  readonly property string lanUrl: String(status?.lan_url ?? "")
  readonly property bool inputReady: String(status?.input_mode ?? "none") !== "none"
  readonly property var activePair: status?.active_pair ?? null
  readonly property string summary: Model.statusSummary(status)

  FileView {
    id: tokenFile
    path: root.tokenPath
    preload: true
    watchChanges: true
    printErrors: false
    onFileChanged: reload()
    onLoaded: {
      root.controlToken = Model.trimToken(text())
      Qt.callLater(root.refresh)
    }
    onLoadFailed: {
      root.controlToken = ""
      root.maybeAutoStart()
    }
  }

  // Retry reading token file until daemon creates it.
  Timer {
    interval: 5000
    repeat: true
    running: !root.hasToken
    onTriggered: {
      tokenFile.reload()
      root.maybeAutoStart()
    }
  }

  Timer {
    id: pollTimer
    interval: root.panelOpen ? 3000 : 6000
    repeat: true
    running: root.hasToken
    onTriggered: root.refresh()
  }

  Timer {
    id: countdownTimer
    interval: 1000
    repeat: true
    running: root.pairCountdown > 0
    onTriggered: {
      root.pairCountdown = Math.max(0, root.pairCountdown - 1)
      if (root.pairCountdown === 0) root.refresh()
    }
  }

  Timer {
    id: startRetryTimer
    interval: 15000
    repeat: false
    onTriggered: root.startAttempted = false
  }

  Process {
    id: launchProc
    command: ["test", "-x", root.daemonBin]
    running: false
    onExited: (exitCode) => {
      if (exitCode === 0) {
        Quickshell.execDetached([root.daemonBin])
      }
      tokenFile.reload()
      Qt.callLater(root.refresh)
    }
  }

  Process {
    id: copyProc
    running: false
  }

  Timer {
    id: authRetryTimer
    interval: 150
    repeat: false
    onTriggered: {
      root.retryingAuth = false
      const queue = root.pendingAuthRetries
      root.pendingAuthRetries = []
      for (let i = 0; i < queue.length; i++) {
        const req = queue[i]
        root.adminRequest(req.method, req.path, req.body, req.onDone, true)
      }
    }
  }

  function maybeAutoStart() {
    if (!autoStartDaemon || startAttempted || launchProc.running) return
    startAttempted = true
    startRetryTimer.restart()
    launchProc.running = true
  }

  function adminRequest(method, path, body, onDone, retried) {
    if (!controlToken) {
      lastError = "Daemon token not found"
      maybeAutoStart()
      if (onDone) onDone(false, null)
      return
    }
    const xhr = new XMLHttpRequest()
    xhr.open(method, Model.adminUrl(adminPort, path), true)
    xhr.setRequestHeader("X-Control-Token", controlToken)
    if (body !== null && body !== undefined) {
      xhr.setRequestHeader("Content-Type", "application/json")
    }
    xhr.onreadystatechange = function() {
      if (xhr.readyState !== XMLHttpRequest.DONE) return
      if (xhr.status >= 200 && xhr.status < 300) {
        lastError = ""
        const parsed = Model.parse(xhr.responseText, {})
        if (onDone) onDone(true, parsed)
      } else if (xhr.status === 401 && !retried) {
        tokenFile.reload()
        pendingAuthRetries.push({method: method, path: path, body: body, onDone: onDone})
        retryingAuth = true
        authRetryTimer.restart()
      } else {
        lastError = xhr.status === 0 ? "Daemon unreachable" : ("HTTP " + xhr.status)
        if (xhr.status === 0) {
          status = Model.initialStatus()
          maybeAutoStart()
        }
        if (onDone) onDone(false, null)
      }
    }
    xhr.send(body !== null && body !== undefined ? JSON.stringify(body) : null)
  }

  function refresh() {
    if (!controlToken) {
      tokenFile.reload()
      return
    }
    adminRequest("GET", "/admin/status", null, function(ok, data) {
      if (ok && data) {
        status = data
        pairCountdown = Number(data.active_pair?.expires_in ?? 0)
      }
    })
    adminRequest("GET", "/admin/devices", null, function(ok, data) {
      if (ok && data && Array.isArray(data.devices)) {
        devices = data.devices
      }
    })
  }

  function startPair() {
    busy = true
    adminRequest("POST", "/admin/pair/start", {}, function(ok, data) {
      busy = false
      if (ok && data) {
        pairCountdown = Number(data.expires_in ?? 300)
        const next = Object.assign({}, status)
        next.active_pair = {
          code: data.code || "",
          uri: data.uri || "",
          expires_in: pairCountdown
        }
        status = next
      }
      refresh()
    })
  }

  function cancelPair() {
    busy = true
    adminRequest("POST", "/admin/pair/cancel", {}, function(ok) {
      busy = false
      if (ok) {
        pairCountdown = 0
        const next = Object.assign({}, status)
        next.active_pair = null
        status = next
      }
      refresh()
    })
  }

  function revokeDevice(id) {
    if (!id) return
    busy = true
    adminRequest("POST", "/admin/devices/revoke", {id: String(id)}, function() {
      busy = false
      refresh()
    })
  }

  function startTunnel() {
    busy = true
    adminRequest("POST", "/admin/tunnel/start", {}, function() {
      busy = false
      refresh()
    })
  }

  function stopTunnel() {
    busy = true
    adminRequest("POST", "/admin/tunnel/stop", {}, function() {
      busy = false
      refresh()
    })
  }

  function disconnectAll() {
    busy = true
    adminRequest("POST", "/admin/disconnect", {}, function() {
      busy = false
      refresh()
    })
  }

  function copyText(value) {
    if (!value) return
    copyProc.command = ["wl-copy", "--", String(value)]
    copyProc.running = true
  }

  Component.onCompleted: {
    tokenFile.reload()
  }
}
