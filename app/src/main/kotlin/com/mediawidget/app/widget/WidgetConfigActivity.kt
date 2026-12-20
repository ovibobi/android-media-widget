package com.mediawidget.app.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.mediawidget.app.appearance.AppearanceStore
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.ui.appearance.AppearanceEntry
import com.mediawidget.app.ui.appearance.AppearanceScreen
import com.mediawidget.app.ui.theme.MediaWidgetTheme

/**
 * Launcher configuration activity (`android:configure` + `reconfigurable`) shared by the
 * add-widget flow and long-press reconfigure. Works on a draft pre-filled from this widget's own
 * stored appearance when it has one, otherwise from the app default (which also covers brand-new
 * widgets before Done). Done saves this widget's own appearance and repaints only this widget
 * (returning RESULT_OK with the widget id); "Use app default" copies the current app default into
 * the draft; Cancel/back discards the draft and returns RESULT_CANCELED (so the launcher removes a
 * freshly added widget and an existing widget keeps its old appearance).
 */
class WidgetConfigActivity : ComponentActivity() {
  private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Default result until Done: cancel placement / keep existing appearance.
    setResult(RESULT_CANCELED)
    appWidgetId = intent?.getIntExtra(
      AppWidgetManager.EXTRA_APPWIDGET_ID,
      AppWidgetManager.INVALID_APPWIDGET_ID,
    ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
    if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
      finish()
      return
    }
    enableEdgeToEdge()
    val store = AppearanceStore.get(this)
    val initial = store.appearanceFor(appWidgetId)
    MediaSessionRepository.ensureStarted(applicationContext)
    setContent {
      MediaWidgetTheme {
        val state by store.state.collectAsState()
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          AppearanceScreen(
            initial = initial,
            appDefault = state.appDefault,
            entry = AppearanceEntry.CONFIG,
            onDone = { finalAppearance ->
              store.writeWidget(appWidgetId, finalAppearance)
              MediaWidgetRenderer.updateWidget(applicationContext, appWidgetId)
              setResult(
                RESULT_OK,
                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
              )
              finish()
            },
            onCancel = {
              setResult(RESULT_CANCELED)
              finish()
            },
          )
        }
      }
    }
  }
}
