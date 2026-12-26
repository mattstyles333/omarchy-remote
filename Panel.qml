pragma ComponentBehavior: Bound
import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui

Ui.Panel {
  id: root
  moduleName: "mattstyles333.remote"
  manageIpc: false
  property var anchorItem: null
  property var hostWidget: null
  readonly property var svc: hostWidget?.svc ?? null

  readonly property var registry: ({
    status: {file: "StatusPage.qml", label: "Status"},
    pair: {file: "PairPage.qml", label: "Pair"},
    devices: {file: "DevicesPage.qml", label: "Devices"}
  })
  readonly property var ids: ["status", "pair", "devices"]
  property string current: "status"

  onOpenedChanged: {
    if (opened) {
      svc?.refresh()
      if (current === "pair" && svc?.running && !svc?.activePair && !svc?.busy) {
        svc.startPair()
      }
      panel.loadedContent?.forceActiveFocus()
    }
  }
  onCurrentChanged: {
    if (current === "pair" && svc?.running && !svc?.activePair && !svc?.busy) {
      svc.startPair()
    }
    panel.loadedContent?.forceActiveFocus()
  }

  function switchBy(step) {
    current = ids[(ids.indexOf(current) + step + ids.length) % ids.length]
  }

  Ui.KeyboardPanel {
    id: panel
    anchorItem: root.anchorItem
    owner: root.hostWidget || root
    bar: root.bar
    open: root.opened
    centerOnBar: false
    focusTarget: panel.loadedContent
    contentWidth: panel.fittedContentWidth(Commons.Style.space(440))
    contentHeight: panel.fittedContentHeight(panel.loadedContentHeight)

    content: Column {
      id: column
      anchors.fill: parent
      readonly property var gaps: Commons.Style.spacing
      spacing: gaps.panelGap
      readonly property var page: loader.item

      Keys.onPressed: event => {
        if (event.key === Qt.Key_Escape) {
          event.accepted = true
          root.close()
        } else if (event.key === Qt.Key_Left || event.key === Qt.Key_Right) {
          event.accepted = true
          root.switchBy(event.key === Qt.Key_Left ? -1 : 1)
        } else {
          event.accepted = !!page?.handle?.(event)
        }
      }

      Ui.ButtonGroup {
        id: group
        options: root.ids.map(id => ({value: id, label: root.registry[id].label}))
        value: root.current
        focusable: false
        onChanged: value => root.current = value
      }

      Loader {
        id: loader
        width: column.width
        source: Qt.resolvedUrl("pages/" + (root.registry[root.current]?.file ?? "StatusPage.qml"))
        onLoaded: {
          if (column.page) column.page.context = root
        }
      }
    }
  }
}
