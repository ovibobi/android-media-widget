package com.mediawidget.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
  fun formatClockTime_usesChronometerStyle() {
    assertEquals("00:00", formatClockTime(0L))
    assertEquals("01:05", formatClockTime(65_000L))
    assertEquals("04:52", formatClockTime(292_000L))
    assertEquals("59:59", formatClockTime(3_599_000L))
    assertEquals("1:01:01", formatClockTime(3_661_000L))
  }

  @Test
  fun livePositionMs_advancesOnlyWhilePlayingAndClampsToDuration() {
    val playing = NowPlayingState(isPlaying = true, positionMs = 42_000L, durationMs = 60_000L)
    assertEquals(42_000L, livePositionMs(playing, 0L))
    assertEquals(47_000L, livePositionMs(playing, 5_000L))
    assertEquals(60_000L, livePositionMs(playing, 30_000L))

    val paused = playing.copy(isPlaying = false)
    assertEquals(42_000L, livePositionMs(paused, 5_000L))
  }

  @Test
  fun widgetState_isNotRepublishedForOrdinaryProgress() {
    val previous = NowPlayingState(
      hasSession = true,
      title = "Song",
      artist = "Artist",
      isPlaying = true,
      positionMs = 10_000L,
      durationMs = 180_000L,
    )

    assertFalse(
      shouldPublishWidgetState(
        previous = previous,
        next = previous.copy(positionMs = 11_000L),
        expectedPositionMs = 11_000L,
        positionToleranceMs = 2_000L,
      ),
    )
    // Player-reported drift within tolerance does not trigger a widget redraw either.
    assertFalse(
      shouldPublishWidgetState(
        previous = previous,
        next = previous.copy(positionMs = 12_500L),
        expectedPositionMs = 11_000L,
        positionToleranceMs = 2_000L,
      ),
    )
  }

  @Test
  fun widgetState_isRepublishedForVisibleChangesSeeksAndNewSessions() {
    val previous = NowPlayingState(
      hasSession = true,
      title = "Song",
      artist = "Artist",
      isPlaying = true,
      positionMs = 10_000L,
      durationMs = 180_000L,
    )

    assertTrue(
      shouldPublishWidgetState(previous, previous.copy(title = "Other"), 11_000L, 2_000L),
    )
    assertTrue(
      shouldPublishWidgetState(previous, previous.copy(isPlaying = false), 11_000L, 2_000L),
    )
    // Seek while playing.
    assertTrue(
      shouldPublishWidgetState(previous, previous.copy(positionMs = 90_000L), 11_000L, 2_000L),
    )
    // Seek while paused.
    assertTrue(
      shouldPublishWidgetState(
        previous = previous.copy(isPlaying = false),
        next = previous.copy(isPlaying = false, positionMs = 40_000L),
        expectedPositionMs = 10_000L,
        positionToleranceMs = 2_000L,
      ),
    )
    // First session appears.
    assertTrue(shouldPublishWidgetState(NowPlayingState(), previous, 0L, 2_000L))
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
