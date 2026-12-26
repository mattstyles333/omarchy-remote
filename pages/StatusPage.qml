pragma ComponentBehavior: Bound
import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui
import "../Model.js" as Model

Column {
  id: root
  property var context: null
  readonly property var svc: context?.svc ?? null
  readonly property var gaps: Commons.Style.spacing
  width: parent ? parent.width : Commons.Style.space(400)
  spacing: gaps.panelGap

  function handle(event) {
    return false
  }

  Column {
    width: root.width
    spacing: root.gaps.rowGap
    Ui.PanelSectionHeader { text: "Daemon" }
    Text {
      width: root.width
      text: root.svc ? root.svc.summary : "Daemon stopped"
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(14)
      font.bold: true
      color: root.svc?.running ? Commons.Color.foreground : Commons.Color.muted
      wrapMode: Text.WordWrap
    }
    Text {
      visible: !!(root.svc?.lastError)
      width: root.width
      text: root.svc?.lastError ?? ""
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(12)
      color: Commons.Color.muted
      wrapMode: Text.WordWrap
    }
    Text {
      width: root.width
      text: "Input (/dev/uinput): " + (root.svc?.uinputReady ? "ready" : "fallback (ydotool/wtype)")
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(12)
      color: Commons.Color.muted
    }
    Text {
      width: root.width
      text: "Connected phones: " + String(root.svc?.connectedCount ?? 0)
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(12)
      color: Commons.Color.foreground
    }
  }

  Column {
    width: root.width
    spacing: root.gaps.rowGap
    Ui.PanelSectionHeader { text: "OpenTunnel" }
    Text {
      width: root.width
      text: Model.tunnelLabel(root.svc?.tunnelState ?? "down")
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(13)
      color: Commons.Color.foreground
    }
    Text {
      visible: !!(root.svc?.tunnelUrl)
      width: root.width
      text: root.svc?.tunnelUrl ?? ""
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(12)
      color: Commons.Color.muted
      wrapMode: Text.WrapAnywhere
    }
    Text {
      visible: root.svc?.tunnelState === "missing"
      width: root.width
      text: "Install with: yay -S opentunnel-bin"
      textFormat: Text.PlainText
      font.family: Commons.Style.font.family
      font.pixelSize: Commons.Style.space(12)
      color: Commons.Color.muted
      wrapMode: Text.WordWrap
    }
    Row {
      spacing: root.gaps.controlGap
      Ui.Button {
        text: "Copy URL"
        enabled: !!(root.svc?.tunnelUrl)
        onClicked: root.svc?.copyText(root.svc.tunnelUrl)
      }
      Ui.Button {
        text: root.svc?.tunnelState === "up" || root.svc?.tunnelState === "starting" ? "Stop Tunnel" : "Start Tunnel"
        enabled: !!(root.svc?.running) && !root.svc?.busy && root.svc?.tunnelState !== "missing"
        onClicked: {
          if (root.svc.tunnelState === "up" || root.svc.tunnelState === "starting") root.svc.stopTunnel()
          else root.svc.startTunnel()
        }
      }
    }
  }

  Row {
    width: root.width
    spacing: root.gaps.controlGap
    Ui.Button {
      text: "Disconnect All"
      enabled: !!(root.svc?.running) && (root.svc?.connectedCount ?? 0) > 0 && !root.svc?.busy
      onClicked: root.svc?.disconnectAll()
    }
    Ui.Button {
      text: "Refresh"
      enabled: !root.svc?.busy
      onClicked: root.svc?.refresh()
    }
  }
}
