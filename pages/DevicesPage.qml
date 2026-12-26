pragma ComponentBehavior: Bound
import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui
import "../Model.js" as Model

Column {
  id: root
  property var context: null
  readonly property var svc: context?.svc ?? null
  readonly property var devices: svc?.devices ?? []
  readonly property var gaps: Commons.Style.spacing
  width: parent ? parent.width : Commons.Style.space(400)
  spacing: gaps.panelGap

  function handle(event) {
    return false
  }

  Ui.PanelSectionHeader { text: "Paired Devices" }

  Text {
    visible: root.devices.length === 0
    width: root.width
    text: "No paired devices yet."
    textFormat: Text.PlainText
    font.family: Commons.Style.font.family
    font.pixelSize: Commons.Style.space(13)
    color: Commons.Color.muted
  }

  Repeater {
    model: root.devices
    delegate: Row {
      id: deviceRow
      required property var modelData
      width: root.width
      spacing: root.gaps.controlGap

      Rectangle {
        width: Commons.Style.space(8)
        height: width
        radius: width / 2
        anchors.verticalCenter: parent.verticalCenter
        color: deviceRow.modelData.connected ? "#22c55e" : "#71717a"
      }

      Column {
        width: root.width - Commons.Style.space(8) - revokeBtn.width - parent.spacing * 2
        anchors.verticalCenter: parent.verticalCenter
        Text {
          width: parent.width
          text: String(deviceRow.modelData.name || "Phone")
          textFormat: Text.PlainText
          font.family: Commons.Style.font.family
          font.pixelSize: Commons.Style.space(13)
          color: Commons.Color.foreground
          elide: Text.ElideRight
        }
        Text {
          width: parent.width
          text: deviceRow.modelData.connected
            ? "Online"
            : ("Last seen " + Model.age(deviceRow.modelData.last_seen_at, Date.now()))
          textFormat: Text.PlainText
          font.family: Commons.Style.font.family
          font.pixelSize: Commons.Style.space(11)
          color: Commons.Color.muted
        }
      }

      Ui.Button {
        id: revokeBtn
        text: "Revoke"
        anchors.verticalCenter: parent.verticalCenter
        enabled: !root.svc?.busy
        onClicked: root.svc?.revokeDevice(deviceRow.modelData.id)
      }
    }
  }
}
