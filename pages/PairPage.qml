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

    Label {
      visible: root.qrError !== ""
      width: root.width
      strong: true
      text: "QR error: " + root.qrError
    }

    Label {
      visible: Boolean(root.svc?.lastError)
      width: root.width
      strong: true
      text: "Daemon error: " + String(root.svc?.lastError ?? "")
    }

    Label {
      visible: qrImage.status === Image.Error
      width: root.width
      strong: true
      text: "Failed to render QR image"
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

      Label {
        width: root.width
        caption: true
        text: "Pair code"
      }

      Label {
        width: root.width
        title: true
        mono: true
        text: root.pairCode
      }

      Row {
        spacing: root.gaps.controlGap
        Ui.Button {
          text: "Copy Link"
          enabled: root.pairUri !== ""
          onClicked: root.svc?.copyText(root.pairUri)
        }
        Ui.Button {
          text: "Copy Code"
          enabled: root.pairCode !== ""
          onClicked: root.svc?.copyText(root.pairCode)
        }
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

      Label {
        width: root.width
        caption: true
        text: "Expires in " + Model.formatCountdown(root.svc?.pairCountdown ?? 0)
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
}
