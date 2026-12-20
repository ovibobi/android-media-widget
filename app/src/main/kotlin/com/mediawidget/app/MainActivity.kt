package com.mediawidget.app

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
import com.mediawidget.app.widget.MediaWidgetRenderer

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    setContent {
      MediaWidgetTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          val store = remember { AppearanceStore.get(applicationContext) }
          val appearance by store.appearance.collectAsState()
          var showAppearance by rememberSaveable { mutableStateOf(false) }
          if (showAppearance) {
            AppearanceScreen(
              initial = appearance,
              entry = AppearanceEntry.IN_APP,
              onChanged = { store.write(it) },
              onReset = {
                store.reset()
                MediaWidgetRenderer.applyAppearanceNow(applicationContext)
              },
              onBack = { showAppearance = false },
              onCommit = { MediaWidgetRenderer.applyAppearanceNow(applicationContext) },
            )
          } else {
            MediaWidgetHomeScreen(
              appearance = appearance,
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
