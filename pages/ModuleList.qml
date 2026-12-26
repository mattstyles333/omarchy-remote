import QtQuick
import qs.Commons as Commons
import qs.Ui as Ui

Flickable {
  id: root
  readonly property var gaps: Commons.Style.spacing
  contentHeight: contentItem.childrenRect.height
  height: Math.min(contentHeight, Commons.Style.space(580))
  implicitHeight: Math.min(contentHeight, Commons.Style.space(580))
  clip: true
  Ui.WheelScroll { flickable: root }
  function reveal(item) {
    const y = item.mapToItem(contentItem, 0, 0).y
    contentY = Math.max(0, Math.min(y, Math.max(contentY, y + item.height - height)))
  }
  function handle(event) {
    if (![Qt.Key_Up, Qt.Key_Down].includes(event.key)) return false
    contentY = Math.max(0, Math.min(contentHeight - height,
      contentY + (event.key === Qt.Key_Up ? -1 : 1) * gaps.popupRowHeight))
    return true
  }
}
