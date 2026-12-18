package com.mediawidget.app.media

import android.content.ComponentName
import android.graphics.Bitmap
import kotlin.math.abs

/**
 * Snapshot of the media session that the widget and app shell mirror.
 *
 * Produced by [MediaSessionRepository] from the phone's active
 * [android.media.session.MediaController]s.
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
)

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

/** Formats a position/duration in milliseconds as `m:ss` or `h:mm:ss` (app shell). */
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

/** Formats like Android's Chronometer: `mm:ss`, or `h:mm:ss` for hour-long tracks. */
internal fun formatClockTime(ms: Long): String {
  val totalSeconds = ms.coerceAtLeast(0L) / 1000L
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    "%d:%02d:%02d".format(hours, minutes, seconds)
  } else {
    "%02d:%02d".format(minutes, seconds)
  }
}

/**
 * Position to show in the app shell: extrapolates [NowPlayingState.positionMs] by the time elapsed
 * since the snapshot was taken while playing, clamped to the track duration.
 */
internal fun livePositionMs(state: NowPlayingState, elapsedSinceStateMs: Long): Long {
  if (!state.isPlaying) return state.positionMs.coerceAtLeast(0L)
  val position = state.positionMs.coerceAtLeast(0L) + elapsedSinceStateMs.coerceAtLeast(0L)
  return if (state.durationMs > 0L) position.coerceIn(0L, state.durationMs) else position
}

/**
 * Whether the widget has to be redrawn when the repository moves from [previous] to [next].
 *
 * The widget's elapsed-time text ticks by itself (a native Chronometer), so ordinary position
 * progress does not require a widget update. Only changes to what the widget renders (track,
 * artist, artwork, play state, available controls, session or access) or a position that jumped
 * away from [expectedPositionMs] (a seek or track restart) require a redraw.
 */
internal fun shouldPublishWidgetState(
  previous: NowPlayingState,
  next: NowPlayingState,
  expectedPositionMs: Long,
  positionToleranceMs: Long,
): Boolean {
  if (previous.copy(positionMs = 0L) != next.copy(positionMs = 0L)) return true
  return abs(next.positionMs - expectedPositionMs) > positionToleranceMs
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
