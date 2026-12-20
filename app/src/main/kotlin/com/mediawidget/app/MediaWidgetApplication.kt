package com.mediawidget.app

import android.app.Application
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.widget.MediaWidgetRenderer
import com.mediawidget.app.widget.ACTION_HOME_PRESSED
import com.mediawidget.app.widget.WidgetResyncMode
import com.mediawidget.app.widget.widgetResyncModeForAction

/**
 * Starts media session tracking and the widget renderer as soon as the app process comes up, so
 * the widget's RemoteViews are kept in sync with the active media session. Also watches system
 * configuration changes (dark mode toggles) so the System theme repaints bound widgets, and
 * screen/wake/home transitions so the widget re-syncs when the user returns to the home screen.
 */
class MediaWidgetApplication : Application() {
  private var lastNightMode: Boolean = false
  private var startedActivities: Int = 0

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

  private val widgetResyncReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
      when (widgetResyncModeForAction(intent?.action)) {
        WidgetResyncMode.FULL -> MediaWidgetRenderer.resync(context, forceFull = true)
        WidgetResyncMode.PARTIAL -> MediaWidgetRenderer.resync(context, forceFull = false)
        null -> Unit
      }
    }
  }

  private val activityLifecycleCallbacks = object : ActivityLifecycleCallbacks {
    override fun onActivityStarted(activity: Activity) {
      startedActivities++
      if (startedActivities == 1) {
        MediaWidgetRenderer.onAppForegroundChanged(this@MediaWidgetApplication, true)
      }
    }

    override fun onActivityStopped(activity: Activity) {
      startedActivities = (startedActivities - 1).coerceAtLeast(0)
      if (startedActivities == 0) {
        MediaWidgetRenderer.onAppForegroundChanged(this@MediaWidgetApplication, false)
      }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
  }

  override fun onCreate() {
    super.onCreate()
    lastNightMode = isNightMode(resources.configuration)
    registerActivityLifecycleCallbacks(activityLifecycleCallbacks)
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
    // Screen/wake/home transitions are not delivered to manifest receivers on API 26+, so they are
    // watched while the process is alive (the bound MediaNotificationListener normally keeps it
    // up). Each trigger re-syncs the current media state to bound widgets; screen-off uses a full
    // update because nothing is visible, while wake/unlock/home-press update in place.
    val resyncFilter = IntentFilter().apply {
      addAction(Intent.ACTION_SCREEN_ON)
      addAction(Intent.ACTION_SCREEN_OFF)
      addAction(Intent.ACTION_USER_PRESENT)
      addAction(ACTION_HOME_PRESSED)
    }
    ContextCompat.registerReceiver(
      this,
      widgetResyncReceiver,
      resyncFilter,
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
