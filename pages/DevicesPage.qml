pragma ComponentBehavior: Bound
import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui
import "../Model.js" as Model

ModuleList {
  id: root
  property var context: null
  readonly property var svc: context?.svc ?? null
  readonly property var devices: svc?.devices ?? []

  Column {
    width: root.width
    spacing: root.gaps.panelGap

    Ui.PanelSectionHeader { text: "Paired Devices" }

    Label {
      visible: root.devices.length === 0
      width: root.width
      caption: true
      text: "No paired devices yet."
    }

    Repeater {
      model: root.devices
      delegate: Column {
        id: deviceEntry
        required property var modelData
        required property int index
        width: root.width
        spacing: root.gaps.rowGap

        Ui.PanelSeparator {
          visible: deviceEntry.index > 0
          width: root.width
        }

        Row {
          id: deviceRow
          width: root.width
          spacing: root.gaps.controlGap

          Rectangle {
            width: Commons.Style.space(8)
            height: width
            radius: width / 2
            anchors.verticalCenter: parent.verticalCenter
            color: deviceEntry.modelData.connected
              ? "#22c55e"
              : Qt.darker(Commons.Color.foreground, 1.5)
          }

          Column {
            width: root.width - Commons.Style.space(8) - revokeBtn.width - parent.spacing * 2
            anchors.verticalCenter: parent.verticalCenter
            spacing: Commons.Style.space(2)

            Label {
              width: parent.width
              strong: true
              text: String(deviceEntry.modelData.name || "Phone")
              elide: Text.ElideRight
            }

            Label {
              width: parent.width
              caption: true
              text: deviceEntry.modelData.connected
                ? "Online"
                : ("Last seen " + Model.age(deviceEntry.modelData.last_seen_at, Date.now()))
            }
          }

          Ui.Button {
            id: revokeBtn
            bordered: true
            text: "Revoke"
            anchors.verticalCenter: parent.verticalCenter
            enabled: !root.svc?.busy
            onClicked: root.svc?.revokeDevice(deviceEntry.modelData.id)
          }
        }
      }
    }
  }
}
