pragma ComponentBehavior: Bound
import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui
import "../Model.js" as Model

ModuleList {
  id: root
  property var context: null
  readonly property var svc: context?.svc ?? null
  readonly property string heroTitle: {
    if (!svc || !svc.running) return "Stopped"
    if (svc.connectedCount > 0) return "Connected"
    return "Ready"
  }
  readonly property string heroMeta: {
    if (!svc || !svc.running) return "Daemon not running"
    return svc.tunnelUrl ? "OpenTunnel live" : "LAN fallback"
  }
  readonly property string heroDetail: {
    if (!svc || !svc.running) return "Offline"
    return String(svc.connectedCount) + (svc.connectedCount === 1 ? " phone" : " phones")
  }
  readonly property color surfaceFill: Qt.rgba(
    Commons.Color.foreground.r,
    Commons.Color.foreground.g,
    Commons.Color.foreground.b,
    0.06
  )
  readonly property color surfaceBorder: Qt.rgba(
    Commons.Color.foreground.r,
    Commons.Color.foreground.g,
    Commons.Color.foreground.b,
    0.14
  )
  readonly property int cardRadius: Math.max(Commons.Style.cornerRadius, Commons.Style.space(6))

  Column {
    width: root.width
    spacing: root.gaps.panelGap

    Ui.PanelHero {
      width: root.width
      title: root.heroTitle
      meta: root.heroMeta
      detail: root.heroDetail
      foreground: Commons.Color.foreground
      iconComponent: Component {
        Ui.OpticalGlyph {
          text: "\uf10b"
          color: root.svc?.running
            ? Commons.Color.foreground
            : Qt.darker(Commons.Color.foreground, 1.5)
          paintedSize: Commons.Style.space(22)
        }
      }
      trailingControl: Component {
        Ui.Button {
          bordered: true
          iconText: "\uf021"
          text: ""
          tooltipText: "Refresh"
          enabled: !root.svc?.busy
          onClicked: root.svc?.refresh()
        }
      }
    }

    Rectangle {
      visible: !!(root.svc?.lastError)
      width: root.width
      implicitHeight: errLabel.implicitHeight + Commons.Style.space(14)
      radius: root.cardRadius
      color: Qt.rgba(Commons.Color.urgent.r, Commons.Color.urgent.g, Commons.Color.urgent.b, 0.1)
      border.width: 1
      border.color: Commons.Color.urgent

      Label {
        id: errLabel
        anchors.fill: parent
        anchors.margins: Commons.Style.space(7)
        urgent: true
        strong: true
        text: root.svc?.lastError ?? ""
      }
    }

    Ui.PanelSeparator { width: root.width }

    Column {
      width: root.width
      spacing: root.gaps.rowGap
      Ui.PanelSectionHeader { text: "OpenTunnel" }

      Label {
        width: root.width
        text: Model.tunnelLabel(root.svc?.tunnelState ?? "down")
      }

      Rectangle {
        visible: !!(root.svc?.tunnelUrl)
        width: root.width
        implicitHeight: tunnelUrlLabel.implicitHeight + Commons.Style.space(14)
        radius: root.cardRadius
        color: root.surfaceFill
        border.width: 1
        border.color: root.surfaceBorder

        Label {
          id: tunnelUrlLabel
          anchors.fill: parent
          anchors.margins: Commons.Style.space(7)
          mono: true
          wrapMode: Text.WrapAnywhere
          text: root.svc?.tunnelUrl ?? ""
        }
      }

      Label {
        visible: root.svc?.tunnelState === "missing"
        width: root.width
        strong: true
        text: "Install with: yay -S opentunnel-bin"
      }

      Row {
        width: root.width
        spacing: root.gaps.controlGap
        Ui.Button {
          bordered: true
          selected: !!(root.svc?.tunnelUrl)
          text: "Copy URL"
          enabled: !!(root.svc?.tunnelUrl)
          onClicked: root.svc?.copyText(root.svc.tunnelUrl)
        }
        Ui.Button {
          bordered: true
          text: root.svc?.tunnelState === "up" || root.svc?.tunnelState === "starting" ? "Stop Tunnel" : "Start Tunnel"
          enabled: !!(root.svc?.running) && !root.svc?.busy && root.svc?.tunnelState !== "missing"
          onClicked: {
            if (root.svc.tunnelState === "up" || root.svc.tunnelState === "starting") root.svc.stopTunnel()
            else root.svc.startTunnel()
          }
        }
      }
    }

    Ui.PanelSeparator { width: root.width }

    Column {
      width: root.width
      spacing: root.gaps.rowGap
      Ui.PanelSectionHeader { text: "System" }

      Row {
        width: root.width
        Label {
          width: root.width * 0.4
          caption: true
          text: "Input driver"
        }
        Label {
          width: root.width * 0.6
          horizontalAlignment: Text.AlignRight
          text: root.svc?.uinputReady ? "/dev/uinput active" : "Fallback (ydotool/wtype)"
        }
      }

      Row {
        width: root.width
        Label {
          width: root.width * 0.6
          caption: true
          text: "Connected phones"
        }
        Label {
          width: root.width * 0.4
          horizontalAlignment: Text.AlignRight
          strong: true
          text: String(root.svc?.connectedCount ?? 0)
        }
      }

      Ui.Button {
        bordered: true
        text: "Disconnect All"
        enabled: !!(root.svc?.running) && (root.svc?.connectedCount ?? 0) > 0 && !root.svc?.busy
        onClicked: root.svc?.disconnectAll()
      }
    }
  }
}
