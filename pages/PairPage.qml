pragma ComponentBehavior: Bound
import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui
import "../Model.js" as Model
import "../Qr.js" as Qr

ModuleList {
  id: root
  property var context: null
  readonly property var svc: context?.svc ?? null
  readonly property var activePair: svc?.activePair ?? null
  readonly property string pairUri: String(activePair?.uri ?? "")
  readonly property string pairCode: String(activePair?.code ?? "")
  property string qrDataUri: ""
  property string qrError: ""

  function rebuildQr() {
    if (!pairUri) {
      qrDataUri = ""
      qrError = ""
      return
    }
    try {
      qrDataUri = Qr.toBmpDataUri(pairUri, 4, 4)
      qrError = ""
    } catch (err) {
      qrDataUri = ""
      qrError = String(err && err.message ? err.message : err)
    }
  }

  onPairUriChanged: rebuildQr()
  Component.onCompleted: {
    rebuildQr()
    if (svc?.running && !svc?.activePair && !svc?.busy) {
      svc.startPair()
    }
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
  readonly property string errorText: {
    if (qrError !== "") return "QR error: " + qrError
    if (qrImage.status === Image.Error) return "Failed to render QR image"
    if (svc?.lastError) return "Daemon error: " + String(svc.lastError)
    return ""
  }

  Column {
    width: root.width
    spacing: root.gaps.panelGap

    Ui.PanelSectionHeader { text: "Pair Phone" }

    Label {
      visible: root.svc?.tunnelState === "missing"
      width: root.width
      strong: true
      text: "opentunnel is missing. Install with: yay -S opentunnel-bin"
    }

    Rectangle {
      visible: root.errorText !== ""
      width: root.width
      implicitHeight: pairErrLabel.implicitHeight + Commons.Style.space(14)
      radius: root.cardRadius
      color: Qt.rgba(Commons.Color.urgent.r, Commons.Color.urgent.g, Commons.Color.urgent.b, 0.1)
      border.width: 1
      border.color: Commons.Color.urgent

      Label {
        id: pairErrLabel
        anchors.fill: parent
        anchors.margins: Commons.Style.space(7)
        urgent: true
        strong: true
        text: root.errorText
      }
    }

    Rectangle {
      anchors.horizontalCenter: parent.horizontalCenter
      visible: root.qrDataUri !== ""
      width: Commons.Style.space(264)
      height: width
      radius: Commons.Style.space(10)
      color: "#ffffff"

      Image {
        id: qrImage
        anchors.fill: parent
        anchors.margins: Commons.Style.space(8)
        source: root.qrDataUri
        fillMode: Image.PreserveAspectFit
        smooth: false
        mipmap: false
        cache: false
        asynchronous: false
      }
    }

    Label {
      visible: root.activePair === null
      width: root.width
      caption: true
      text: root.svc?.running
        ? "Generating a single-use QR code to pair your phone…"
        : "Start omarchy-remoted to pair a phone."
    }

    Column {
      visible: root.activePair !== null
      width: root.width
      spacing: root.gaps.rowGap

      Rectangle {
        width: root.width
        implicitHeight: codeRow.implicitHeight + Commons.Style.space(16)
        radius: root.cardRadius
        color: root.surfaceFill
        border.width: 1
        border.color: root.surfaceBorder

        Row {
          id: codeRow
          anchors.fill: parent
          anchors.margins: Commons.Style.space(8)
          spacing: root.gaps.controlGap

          Label {
            width: parent.width - countdownLabel.implicitWidth - parent.spacing
            anchors.verticalCenter: parent.verticalCenter
            title: true
            mono: true
            text: root.pairCode
          }

          Label {
            id: countdownLabel
            anchors.verticalCenter: parent.verticalCenter
            caption: true
            text: "Expires in " + Model.formatCountdown(root.svc?.pairCountdown ?? 0)
          }
        }
      }

      Row {
        spacing: root.gaps.controlGap
        Ui.Button {
          bordered: true
          selected: root.pairUri !== ""
          text: "Copy Link"
          enabled: root.pairUri !== ""
          onClicked: root.svc?.copyText(root.pairUri)
        }
        Ui.Button {
          bordered: true
          text: "Copy Code"
          enabled: root.pairCode !== ""
          onClicked: root.svc?.copyText(root.pairCode)
        }
        Ui.Button {
          bordered: true
          text: "New QR"
          enabled: !!(root.svc?.running) && !root.svc?.busy
          onClicked: root.svc?.startPair()
        }
        Ui.Button {
          bordered: true
          text: "Cancel"
          enabled: !root.svc?.busy
          onClicked: root.svc?.cancelPair()
        }
      }

      Ui.PanelSeparator {
        visible: !!(root.svc?.tunnelUrl || root.svc?.lanUrl)
        width: root.width
      }

      Label {
        visible: !!(root.svc?.tunnelUrl || root.svc?.lanUrl)
        width: root.width
        caption: true
        text: root.svc?.tunnelUrl ? "OpenTunnel URL" : "LAN URL"
      }

      Label {
        visible: !!(root.svc?.tunnelUrl || root.svc?.lanUrl)
        width: root.width
        mono: true
        wrapMode: Text.WrapAnywhere
        text: root.svc?.tunnelUrl || root.svc?.lanUrl || ""
      }
    }

    Ui.Button {
      visible: root.activePair === null
      bordered: true
      selected: !!(root.svc?.running)
      text: "Generate QR Code"
      enabled: !!(root.svc?.running) && !root.svc?.busy
      onClicked: root.svc?.startPair()
    }
  }
}
