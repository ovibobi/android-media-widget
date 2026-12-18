package com.mediawidget.app.widget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * AppWidget provider for Media Widget. Registered in AndroidManifest.xml with
 * `android.appwidget.action.APPWIDGET_UPDATE` and `res/xml/media_widget_info.xml`.
 */
class MediaWidgetReceiver : GlanceAppWidgetReceiver() {
  override val glanceAppWidget: GlanceAppWidget = MediaWidget()
}
