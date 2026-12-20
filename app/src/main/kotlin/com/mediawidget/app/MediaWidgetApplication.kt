package com.mediawidget.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import androidx.core.content.ContextCompat
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.widget.MediaWidgetRenderer

/**
 * Starts media session tracking and the widget renderer as soon as the app process comes up, so
 * the widget's RemoteViews are kept in sync with the active media session. Also watches system
 * configuration changes (dark mode toggles) so the System theme repaints bound widgets.
 */
class MediaWidgetApplication : Application() {
  private var lastNightMode: Boolean = false

  private val configurationChangedReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
      if (intent?.action == Intent.ACTION_CONFIGURATION_CHANGED) {
        // Fallback trigger for configuration changes when Application.onConfigurationChanged is
        // not dispatched. The renderer re-resolves and confirms the palette so a stale uiMode
        // read at broadcast time converges on the new theme.
        MediaWidgetRenderer.onConfigurationChanged(this@MediaWidgetApplication)
      }
    }
  }

  override fun onCreate() {
    super.onCreate()
    lastNightMode = isNightMode(resources.configuration)
    MediaSessionRepository.ensureStarted(this)
    MediaWidgetRenderer.start(this)
    ContextCompat.registerReceiver(
      this,
      configurationChangedReceiver,
      IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED),
      // Configuration changes can be broadcast by system components other than system_server on
      // some OEM builds; an exported runtime receiver ensures they are not filtered out. The
      // broadcast is a protected system broadcast and only triggers an idempotent widget repaint.
      ContextCompat.RECEIVER_EXPORTED,
    )
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    val night = isNightMode(newConfig)
    if (night != lastNightMode) {
      lastNightMode = night
      // newConfig is authoritative even if the application's resources.configuration is still
      // catching up, so pass the resolved System-theme value to the renderer.
      MediaWidgetRenderer.onConfigurationChanged(this, systemDarkOverride = night)
    }
  }

  private fun isNightMode(config: Configuration): Boolean =
    (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
}
