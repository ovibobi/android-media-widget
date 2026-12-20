package com.mediawidget.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import com.mediawidget.app.appearance.AppearanceStore
import com.mediawidget.app.media.MediaSessionRepository

/**
 * AppWidget provider for Media Widget. Registered in AndroidManifest.xml with
 * `android.appwidget.action.APPWIDGET_UPDATE` and `res/xml/media_widget_info.xml`.
 *
 * The provider only performs the initial/full render of the widget layout; all later content
 * changes are applied in place by [MediaWidgetRenderer] using partial RemoteViews updates.
 */
class MediaWidgetReceiver : AppWidgetProvider() {
  override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
    MediaSessionRepository.ensureStarted(context)
    MediaWidgetRenderer.start(context)
    for (appWidgetId in appWidgetIds) {
      MediaWidgetRenderer.updateWidget(context, appWidgetId)
    }
  }

  override fun onAppWidgetOptionsChanged(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    newOptions: Bundle?,
  ) {
    // The layout adapts to the new size on its own; re-render the content for the current state.
    MediaSessionRepository.ensureStarted(context)
    MediaWidgetRenderer.start(context)
    MediaWidgetRenderer.updateWidget(context, appWidgetId)
  }

  override fun onEnabled(context: Context) {
    super.onEnabled(context)
    MediaSessionRepository.ensureStarted(context)
    MediaWidgetRenderer.start(context)
  }

  override fun onDeleted(context: Context, appWidgetIds: IntArray) {
    super.onDeleted(context, appWidgetIds)
    val store = AppearanceStore.get(context)
    appWidgetIds.forEach { appWidgetId -> store.removeWidget(appWidgetId) }
  }
}
