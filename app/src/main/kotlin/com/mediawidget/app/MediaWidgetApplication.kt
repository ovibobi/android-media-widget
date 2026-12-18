package com.mediawidget.app

import android.app.Application
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.widget.MediaWidgetRenderer

/**
 * Starts media session tracking and the widget renderer as soon as the app process comes up, so
 * the widget's RemoteViews are kept in sync with the active media session.
 */
class MediaWidgetApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    MediaSessionRepository.ensureStarted(this)
    MediaWidgetRenderer.start(this)
  }
}
