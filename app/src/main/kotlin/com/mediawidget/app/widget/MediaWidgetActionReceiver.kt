package com.mediawidget.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mediawidget.app.media.MediaSessionRepository

/**
 * Receives the widget buttons' PendingIntent broadcasts (previous / play-pause / next) and forwards
 * them to the media session repository. The resulting media-session callbacks drive the in-place
 * widget updates in [MediaWidgetRenderer].
 */
class MediaWidgetActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    // Application.onCreate already started the repository for this process; do not refresh the
    // controller list here (that would re-create the MediaController objects on every button tap).
    when (action) {
      ACTION_TOGGLE_PLAY_PAUSE -> MediaSessionRepository.togglePlayPause()
      ACTION_PREVIOUS -> MediaSessionRepository.skipPrevious()
      ACTION_NEXT -> MediaSessionRepository.skipNext()
    }
  }

  companion object {
    const val ACTION_TOGGLE_PLAY_PAUSE = "com.mediawidget.app.action.TOGGLE_PLAY_PAUSE"
    const val ACTION_PREVIOUS = "com.mediawidget.app.action.PREVIOUS"
    const val ACTION_NEXT = "com.mediawidget.app.action.NEXT"
  }
}
