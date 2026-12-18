package com.mediawidget.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.mediawidget.app.media.MediaSessionRepository

/** Sends play/pause to the currently mirrored media session. */
class TogglePlayPauseAction : ActionCallback {
  override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
    MediaSessionRepository.ensureStarted(context)
    MediaSessionRepository.togglePlayPause()
  }
}

/** Sends "skip to next" to the currently mirrored media session. */
class NextTrackAction : ActionCallback {
  override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
    MediaSessionRepository.ensureStarted(context)
    MediaSessionRepository.skipNext()
  }
}

/** Sends "skip to previous" to the currently mirrored media session. */
class PreviousTrackAction : ActionCallback {
  override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
    MediaSessionRepository.ensureStarted(context)
    MediaSessionRepository.skipPrevious()
  }
}
