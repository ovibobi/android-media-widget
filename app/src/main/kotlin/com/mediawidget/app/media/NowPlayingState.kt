package com.mediawidget.app.media

import android.content.ComponentName
import android.graphics.Bitmap

/**
 * Snapshot of the media session that the widget currently mirrors.
 *
 * Produced by [MediaSessionRepository] from the phone's active [android.media.session.MediaController]s
 * and rendered by both the Glance widget and the app shell.
 */
data class NowPlayingState(
  val listenerEnabled: Boolean = false,
  val hasSession: Boolean = false,
  val packageName: String? = null,
  val appLabel: String? = null,
  val launchComponent: ComponentName? = null,
  val title: String? = null,
  val artist: String? = null,
  val album: String? = null,
  val isPlaying: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val canTogglePlayPause: Boolean = false,
  val canSkipNext: Boolean = false,
  val canSkipPrevious: Boolean = false,
  val artwork: Bitmap? = null,
) {
  /** Playback progress in 0f..1f, or null when the player does not report a duration. */
  val progress: Float?
    get() = progressFraction(positionMs, durationMs)
}

/** Session facts used to decide which media session the widget should mirror. */
data class SessionCandidate(
  val isPlaying: Boolean,
  val hasMediaInfo: Boolean,
  val lastActiveAtMs: Long,
)

/** Playback progress in 0f..1f, or null when the duration is unknown (<= 0). */
internal fun progressFraction(positionMs: Long, durationMs: Long): Float? {
  if (durationMs <= 0L) return null
  return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

/** Formats a position/duration in milliseconds as `m:ss` or `h:mm:ss`. */
internal fun formatTime(ms: Long): String {
  val totalSeconds = ms.coerceAtLeast(0L) / 1000L
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    "%d:%02d:%02d".format(hours, minutes, seconds)
  } else {
    "%d:%02d".format(minutes, seconds)
  }
}

/**
 * Returns the index of the session the widget should show: playing sessions win over paused ones,
 * then the session that changed most recently wins; sessions without any metadata or playback
 * state are ignored. Ties keep the original (controller priority) order.
 */
internal fun pickActiveSessionIndex(candidates: List<SessionCandidate>): Int? {
  var bestIndex: Int? = null
  var bestPlaying = false
  var bestTime = Long.MIN_VALUE
  candidates.forEachIndexed { index, candidate ->
    if (!candidate.hasMediaInfo) return@forEachIndexed
    val better = when {
      bestIndex == null -> true
      candidate.isPlaying != bestPlaying -> candidate.isPlaying
      else -> candidate.lastActiveAtMs > bestTime
    }
    if (better) {
      bestIndex = index
      bestPlaying = candidate.isPlaying
      bestTime = candidate.lastActiveAtMs
    }
  }
  return bestIndex
}
