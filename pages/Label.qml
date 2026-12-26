import QtQuick
import qs.Commons as Commons

Text {
  property bool caption: false
  property bool title: false
  property bool mono: false
  property bool strong: false
  property bool urgent: false
  textFormat: Text.PlainText
  color: urgent
    ? Commons.Color.urgent
    : (caption && !strong)
      ? Qt.darker(Commons.Color.foreground, 1.35)
      : Commons.Color.foreground
  readonly property var fonts: Commons.Style.font
  font.family: mono ? "monospace" : fonts.family
  font.pixelSize: title ? fonts.title : caption ? fonts.caption : fonts.body
  font.bold: title || strong
  wrapMode: Text.Wrap
}
