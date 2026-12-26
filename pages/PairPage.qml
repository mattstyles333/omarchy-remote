pragma ComponentBehavior: Bound
import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui
import "../Model.js" as Model
import "../Qr.js" as Qr

Column {
  id: root
  property var context: null
  readonly property var svc: context?.svc ?? null
  readonly property var gaps: Commons.Style.spacing
  readonly property var activePair: svc?.activePair ?? null
  readonly property string pairUri: String(activePair?.uri ?? "")
  readonly property string pairCode: String(activePair?.code ?? "")
  property var qrMatrix: null
  width: parent ? parent.width : Commons.Style.space(400)
  spacing: gaps.panelGap

  function handle(event) {
    return false
  }

  function rebuildQr() {
    if (!pairUri) {
      qrMatrix = null
      qrCanvas.requestPaint()
      return
    }
    try {
      qrMatrix = Qr.encode(pairUri)
    } catch (err) {
      qrMatrix = null
    }
    qrCanvas.requestPaint()
  }

  onPairUriChanged: rebuildQr()
  Component.onCompleted: rebuildQr()

  Ui.PanelSectionHeader { text: "Pair Phone" }

  Text {
    visible: root.svc?.tunnelState === "missing"
    width: root.width
    text: "opentunnel is missing. Install with:\nyay -S opentunnel-bin"
    textFormat: Text.PlainText
    font.family: Commons.Style.font.family
    font.pixelSize: Commons.Style.space(12)
    color: Commons.Color.foreground
    wrapMode: Text.WordWrap
  }

  Rectangle {
    anchors.horizontalCenter: parent.horizontalCenter
    visible: root.qrMatrix !== null
    width: Commons.Style.space(220)
    height: width
    radius: Commons.Style.space(8)
    color: "#ffffff"

    Canvas {
      id: qrCanvas
      anchors.fill: parent
      anchors.margins: Commons.Style.space(12)
      onPaint: {
        const ctx = getContext("2d")
        ctx.fillStyle = "#ffffff"
        ctx.fillRect(0, 0, width, height)
        const qr = root.qrMatrix
        if (!qr || !qr.modules || !qr.size) return
        const quiet = 4
        const total = qr.size + quiet * 2
        const cell = Math.floor(Math.min(width, height) / total)
        if (cell <= 0) return
        const drawSize = cell * total
        const ox = Math.floor((width - drawSize) / 2)
        const oy = Math.floor((height - drawSize) / 2)
        ctx.fillStyle = "#000000"
        for (let r = 0; r < qr.size; r++) {
          const row = qr.modules[r]
          for (let c = 0; c < qr.size; c++) {
            if (row[c]) {
              ctx.fillRect(ox + (c + quiet) * cell, oy + (r + quiet) * cell, cell, cell)
            }
          }
        }
      }
    }
  }

  Text {
    visible: root.activePair === null
    width: root.width
    text: root.svc?.running
      ? "Generate a single-use QR code to pair your phone."
      : "Start omarchy-remoted to pair a phone."
    textFormat: Text.PlainText
    font.family: Commons.Style.font.family
    font.pixelSize: Commons.Style.space(13)
    color: Commons.Color.muted
    wrapMode: Text.WordWrap
  }

  Column {
    visible: root.activePair !== null
    width: root.width
    spacing: root.gaps.rowGap

    Text {
      width: root.width
      text: "Expires in " + Model.formatCountdown(root.svc?.pairCountdown ?? 0)
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(12)
      color: Commons.Color.muted
    }
    Text {
      width: root.width
      text: "Code: " + root.pairCode
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(13)
      font.bold: true
      color: Commons.Color.foreground
    }
    Text {
      visible: !!(root.svc?.tunnelUrl || root.svc?.lanUrl)
      width: root.width
      text: "URL: " + (root.svc?.tunnelUrl || root.svc?.lanUrl || "")
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(12)
      color: Commons.Color.muted
      wrapMode: Text.WrapAnywhere
    }
  }

  Row {
    spacing: root.gaps.controlGap
    Ui.Button {
      text: root.activePair ? "New QR Code" : "Generate QR Code"
      enabled: !!(root.svc?.running) && !root.svc?.busy
      onClicked: root.svc?.startPair()
    }
    Ui.Button {
      text: "Cancel"
      visible: root.activePair !== null
      enabled: !root.svc?.busy
      onClicked: root.svc?.cancelPair()
    }
  }
}
