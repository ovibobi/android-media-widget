package com.mediawidget.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NowPlayingStateTest {
  @Test
  fun progressFraction_returnsNullWhenDurationUnknown() {
    assertNull(progressFraction(positionMs = 10_000L, durationMs = 0L))
    assertNull(progressFraction(positionMs = 0L, durationMs = -1L))
  }

  @Test
  fun progressFraction_computesAndClamps() {
    assertEquals(0f, progressFraction(0L, 100_000L)!!, 0.0001f)
    assertEquals(0.5f, progressFraction(50_000L, 100_000L)!!, 0.0001f)
    assertEquals(1f, progressFraction(150_000L, 100_000L)!!, 0.0001f)
    assertEquals(0f, progressFraction(-500L, 100_000L)!!, 0.0001f)
  }

  @Test
  fun formatTime_formatsMinutesSecondsAndHours() {
    assertEquals("0:00", formatTime(0L))
    assertEquals("1:05", formatTime(65_000L))
    assertEquals("59:59", formatTime(3_599_000L))
    assertEquals("1:01:01", formatTime(3_661_000L))
    assertEquals("0:00", formatTime(-1_000L))
  }

  @Test
  fun pickActiveSessionIndex_emptyList_returnsNull() {
    assertNull(pickActiveSessionIndex(emptyList()))
  }

  @Test
  fun pickActiveSessionIndex_ignoresSessionsWithoutMediaInfo() {
    val candidates = listOf(
      SessionCandidate(isPlaying = true, hasMediaInfo = false, lastActiveAtMs = 500L),
      SessionCandidate(isPlaying = false, hasMediaInfo = true, lastActiveAtMs = 100L),
    )
    assertEquals(1, pickActiveSessionIndex(candidates))
  }

  @Test
  fun pickActiveSessionIndex_prefersPlayingOverMoreRecentPaused() {
    val candidates = listOf(
      SessionCandidate(isPlaying = false, hasMediaInfo = true, lastActiveAtMs = 900L),
      SessionCandidate(isPlaying = true, hasMediaInfo = true, lastActiveAtMs = 100L),
    )
    assertEquals(1, pickActiveSessionIndex(candidates))
  }

  @Test
  fun pickActiveSessionIndex_prefersMostRecentAmongPlaying() {
    val candidates = listOf(
      SessionCandidate(isPlaying = true, hasMediaInfo = true, lastActiveAtMs = 100L),
      SessionCandidate(isPlaying = true, hasMediaInfo = true, lastActiveAtMs = 500L),
      SessionCandidate(isPlaying = false, hasMediaInfo = true, lastActiveAtMs = 900L),
    )
    assertEquals(1, pickActiveSessionIndex(candidates))
  }

  @Test
  fun pickActiveSessionIndex_prefersMostRecentAmongPausedAndKeepsPriorityOnTies() {
    val candidates = listOf(
      SessionCandidate(isPlaying = false, hasMediaInfo = true, lastActiveAtMs = 300L),
      SessionCandidate(isPlaying = false, hasMediaInfo = true, lastActiveAtMs = 300L),
      SessionCandidate(isPlaying = false, hasMediaInfo = true, lastActiveAtMs = 100L),
    )
    assertEquals(0, pickActiveSessionIndex(candidates))
  }
}
