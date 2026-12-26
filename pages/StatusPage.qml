pragma ComponentBehavior: Bound
import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui
import "../Model.js" as Model

ModuleList {
  id: root
  property var context: null
  readonly property var svc: context?.svc ?? null
  readonly property string headline: {
    if (!svc || !svc.running) return "Daemon stopped"
    if (svc.connectedCount > 0) {
      return "Connected · " + svc.connectedCount + (svc.connectedCount === 1 ? " phone" : " phones")
    }
    if (svc.tunnelState === "up" && svc.tunnelUrl) return "Ready · OpenTunnel live"
    return "Ready · LAN only"
  }

  Column {
    width: root.width
    spacing: root.gaps.panelGap

    Label {
      width: root.width
      title: true
      text: root.headline
    }

    Label {
      visible: !!(root.svc?.lastError)
      width: root.width
      strong: true
      text: root.svc?.lastError ?? ""
    }

    Column {
      width: root.width
      spacing: root.gaps.rowGap
      Ui.PanelSectionHeader { text: "Tunnel" }

      Label {
        width: root.width
        text: Model.tunnelLabel(root.svc?.tunnelState ?? "down")
      }

      Label {
        visible: !!(root.svc?.tunnelUrl)
        width: root.width
        caption: true
        text: "URL"
      }

      Label {
        visible: !!(root.svc?.tunnelUrl)
        width: root.width
        mono: true
        wrapMode: Text.WrapAnywhere
        text: root.svc?.tunnelUrl ?? ""
      }

      Label {
        visible: root.svc?.tunnelState === "missing"
        width: root.width
        strong: true
        text: "Install with: yay -S opentunnel-bin"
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

    Column {
      width: root.width
      spacing: root.gaps.rowGap
      Ui.PanelSectionHeader { text: "System" }

      Label {
        width: root.width
        caption: true
        text: "Input driver"
      }
      Label {
        width: root.width
        text: root.svc?.uinputReady ? "/dev/uinput active" : "Fallback (ydotool/wtype)"
      }

      Label {
        width: root.width
        caption: true
        text: "Connected phones"
      }
      Label {
        width: root.width
        strong: true
        text: String(root.svc?.connectedCount ?? 0)
      }
    }

    Column {
      width: root.width
      spacing: root.gaps.rowGap
      Ui.PanelSectionHeader { text: "Actions" }

      Row {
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
  }
}
