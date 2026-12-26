import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui

Ui.BarWidget {
  id: root
  moduleName: "mattstyles333.remote"
  readonly property var api: bar
  readonly property var panel: loader.item
  readonly property var barStyle: Commons.Style.bar
  readonly property var svc: api?.shell?.serviceFor("mattstyles333.remote") ?? null

  readonly property bool showCount: setting("showConnectedCount", true) && (svc?.connectedCount ?? 0) > 0
  readonly property bool opened: panel?.opened ?? false
  readonly property bool popoutSwitchClosing: panel?.popoutSwitchClosing ?? false
  readonly property real openPanelIndicatorWidth: button.implicitWidth
  readonly property real openPanelIndicatorHeight: Math.max(Commons.Style.space(10), Math.round(barStyle.iconSlot * 0.55))

  function open() { panel?.open() }
  function close() { panel?.close() }
  function closeForPopoutSwitch() { panel?.closeForPopoutSwitch() }
  function togglePanel() { panel?.toggle() }
  function injectPanel() {
    if (!panel) return
    panel.hostWidget = root
    panel.anchorItem = button
    panel.bar = root.bar
    panel.settings = root.settings
  }
  function syncSettings() {
    if (svc) svc.settings = root.settings
  }
  onBarChanged: injectPanel()
  onSettingsChanged: { injectPanel(); syncSettings() }
  onSvcChanged: syncSettings()
  onOpenedChanged: {
    if (svc) {
      svc.panelOpen = opened
      if (opened) svc.refresh()
    }
  }

  implicitWidth: vertical ? barSize : content.implicitWidth
  implicitHeight: button.implicitHeight

  Loader {
    id: loader
    visible: false
    source: Qt.resolvedUrl("Panel.qml")
    onLoaded: { root.injectPanel(); Qt.callLater(root.injectPanel) }
  }

  Ui.WidgetButton {
    id: button
    anchors.fill: parent
    bar: root.bar
    hasVisualContent: true
    labelVisible: false
    fixedWidth: root.implicitWidth
    clip: true
    fixedHeight: root.vertical ? root.barStyle.iconSlot : root.barSize
    dimmed: root.svc?.dimmed ?? true
    tooltipText: root.svc
      ? ("Remote: " + root.svc.summary + (root.svc.tunnelUrl ? "\n" + root.svc.tunnelUrl : ""))
      : "Remote: daemon stopped"
    onPressed: root.togglePanel()

    Row {
      id: content
      anchors.verticalCenter: parent.verticalCenter
      height: button.height
      spacing: Commons.Style.space(4)

      Item {
        width: root.vertical ? root.barSize : root.barStyle.iconSlot
        height: parent.height
        Ui.OpticalGlyph {
          anchors.centerIn: parent
          width: root.barStyle.iconCanvas
          height: width
          text: "\uf10b"
          fontFamily: button.fontFamily
          fontSize: button.fontSize
          paintedSize: root.barStyle.iconSize
          color: button.foreground
          scale: button.pressScale
        }
      }

      Text {
        id: countLabel
        anchors.verticalCenter: parent.verticalCenter
        visible: !root.vertical && root.showCount
        text: String(root.svc?.connectedCount ?? 0)
        textFormat: Text.PlainText
        font.family: button.fontFamily
        font.pixelSize: button.fontSize
        color: button.foreground
      }
    }
  }
}
