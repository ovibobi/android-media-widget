package com.mediawidget.app

import android.app.Application
import androidx.glance.appwidget.updateAll
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.widget.MediaWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Starts media session tracking as soon as the app process comes up, and pushes widget-visible
 * state changes (track, artwork, play/pause, controls, session, access) to all Media Widget
 * instances so they refresh even after a previous Glance session was torn down together with its
 * process. It deliberately collects [MediaSessionRepository.widgetState] (not the full state), so
 * ordinary playback progress never triggers a widget redraw.
 */
class MediaWidgetApplication : Application() {
  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  override fun onCreate() {
    super.onCreate()
    MediaSessionRepository.ensureStarted(this)
    appScope.launch {
      MediaSessionRepository.widgetState.collect {
        runCatching { MediaWidget().updateAll(this@MediaWidgetApplication) }
      }
    }
  }
}
