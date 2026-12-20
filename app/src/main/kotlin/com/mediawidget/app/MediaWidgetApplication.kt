package com.mediawidget.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.widget.MediaWidgetRenderer

/**
 * Starts media session tracking and the widget renderer as soon as the app process comes up, so
 * the widget's RemoteViews are kept in sync with the active media session. Also watches system
 * configuration changes (dark mode toggles) so the System theme repaints bound widgets.
 */
class MediaWidgetApplication : Application() {
  private val configurationChangedReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
      if (intent?.action == Intent.ACTION_CONFIGURATION_CHANGED) {
        MediaWidgetRenderer.onConfigurationChanged(this@MediaWidgetApplication)
      }
    }
  }

  override fun onCreate() {
    super.onCreate()
    MediaSessionRepository.ensureStarted(this)
    MediaWidgetRenderer.start(this)
    ContextCompat.registerReceiver(
      this,
      configurationChangedReceiver,
      IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED),
      ContextCompat.RECEIVER_NOT_EXPORTED,
    )
  }
}
