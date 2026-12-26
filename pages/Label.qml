import QtQuick
import qs.Commons as Commons

Text {
  property bool caption: false
  property bool title: false
  property bool mono: false
  property bool strong: false
  textFormat: Text.PlainText
  color: (caption && !strong) ? Commons.Color.muted : Commons.Color.foreground
  readonly property var fonts: Commons.Style.font
  font.family: mono ? "monospace" : fonts.family
  font.pixelSize: title ? fonts.title : caption ? fonts.caption : fonts.body
  font.bold: title || strong
  wrapMode: Text.Wrap
}
