package com.mediawidget.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mediawidget.app.appearance.AppearanceStore
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.ui.appearance.AppearanceEntry
import com.mediawidget.app.ui.appearance.AppearanceScreen
import com.mediawidget.app.ui.home.MediaWidgetHomeScreen
import com.mediawidget.app.ui.theme.MediaWidgetTheme
import com.mediawidget.app.widget.MediaWidgetReceiver

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    setContent {
      MediaWidgetTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          val store = remember { AppearanceStore.get(applicationContext) }
          val state by store.state.collectAsState()
          var showAppearance by rememberSaveable { mutableStateOf(false) }
          if (showAppearance) {
            AppearanceScreen(
              initial = state.appDefault,
              entry = AppearanceEntry.IN_APP,
              onChanged = { updated ->
                // App default edits never repaint existing widgets; unseeded placed widgets are
                // first given a copy of the previous default so they keep their current look.
                store.updateAppDefault(updated, boundWidgetIds(applicationContext))
              },
              onReset = {
                store.resetAppDefault(boundWidgetIds(applicationContext))
              },
              onBack = { showAppearance = false },
            )
          } else {
            MediaWidgetHomeScreen(
              appearance = state.appDefault,
              onOpenAppearance = { showAppearance = true },
            )
          }
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    // Pick up notification-access changes and the latest media session when coming back to the app.
    MediaSessionRepository.refresh(applicationContext)
  }
}

private fun boundWidgetIds(context: Context): List<Int> =
  AppWidgetManager.getInstance(context)
    .getAppWidgetIds(ComponentName(context, MediaWidgetReceiver::class.java))
    .toList()
