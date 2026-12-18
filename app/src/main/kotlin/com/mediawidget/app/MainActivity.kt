package com.mediawidget.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.ui.home.MediaWidgetHomeScreen
import com.mediawidget.app.ui.theme.MediaWidgetTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    setContent {
      MediaWidgetTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          MediaWidgetHomeScreen()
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
