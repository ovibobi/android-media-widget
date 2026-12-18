package com.mediawidget.app.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.max
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end test of the media-session plumbing: a real [MediaSession] created in this process is
 * discovered through the system [android.media.session.MediaSessionManager] (after notification
 * access is granted via adb shell), surfaced in [MediaSessionRepository.state], and controlled
 * through its transport controls.
 */
@RunWith(AndroidJUnit4::class)
class MediaSessionRepositoryTest {
  private lateinit var context: Context
  private var session: MediaSession? = null

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    val component = ComponentName(context, MediaNotificationListener::class.java).flattenToString()
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    instrumentation.uiAutomation
      .executeShellCommand("cmd notification allow_listener $component")
      .close()
    assumeTrue(
      "Notification access could not be granted from the test shell; skipping",
      waitUntil(5_000) { MediaSessionRepository.hasNotificationAccess(context) },
    )
    MediaSessionRepository.refresh(context)
  }

  @After
  fun tearDown() {
    val current = session ?: return
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
      current.isActive = false
      current.release()
    }
  }

  @Test
  fun activeSession_isMirroredAndControlled() {
    val events = CopyOnWriteArrayList<String>()
    val artwork = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val mediaSession = MediaSession(context, "media-widget-test")
    session = mediaSession
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
      mediaSession.setCallback(object : MediaSession.Callback() {
        override fun onPlay() {
          events += "play"
          mediaSession.setPlaybackState(state(PlaybackState.STATE_PLAYING, 30_000L))
        }

        override fun onPause() {
          events += "pause"
          mediaSession.setPlaybackState(state(PlaybackState.STATE_PAUSED, 30_000L))
        }

        override fun onSkipToNext() {
          events += "next"
        }

        override fun onSkipToPrevious() {
          events += "previous"
        }
      })
      mediaSession.setMetadata(
        MediaMetadata.Builder()
          .putString(MediaMetadata.METADATA_KEY_TITLE, "Widget Test Track")
          .putString(MediaMetadata.METADATA_KEY_ARTIST, "Widget Test Artist")
          .putLong(MediaMetadata.METADATA_KEY_DURATION, 180_000L)
          .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
          .build(),
      )
      mediaSession.setPlaybackState(state(PlaybackState.STATE_PLAYING, 30_000L))
      mediaSession.isActive = true
    }
    instrumentation.waitForIdleSync()
    MediaSessionRepository.refresh(context)

    assertTrue(
      "Repository did not pick up the test session",
      waitUntil(5_000) {
        MediaSessionRepository.state.value.let { it.hasSession && it.title == "Widget Test Track" }
      },
    )
    val nowPlaying = MediaSessionRepository.state.value
    assertEquals("Widget Test Artist", nowPlaying.artist)
    assertTrue(nowPlaying.isPlaying)
    assertEquals(180_000L, nowPlaying.durationMs)
    assertTrue(nowPlaying.canSkipNext)
    assertTrue(nowPlaying.canSkipPrevious)
    assertTrue(nowPlaying.canTogglePlayPause)
    assertTrue(
      "Artwork bitmap was not loaded",
      waitUntil(5_000) { MediaSessionRepository.state.value.artwork != null },
    )
    val loadedArtwork = MediaSessionRepository.state.value.artwork!!
    assertTrue(max(loadedArtwork.width, loadedArtwork.height) <= 192)

    MediaSessionRepository.togglePlayPause()
    assertTrue("Pause was not delivered to the session", waitUntil(5_000) { "pause" in events })
    assertTrue(
      "Widget state did not switch to paused",
      waitUntil(5_000) { !MediaSessionRepository.state.value.isPlaying },
    )

    MediaSessionRepository.togglePlayPause()
    assertTrue("Play was not delivered to the session", waitUntil(5_000) { "play" in events })
    assertTrue(
      "Widget state did not switch to playing",
      waitUntil(5_000) { MediaSessionRepository.state.value.isPlaying },
    )

    MediaSessionRepository.skipNext()
    assertTrue("Skip next was not delivered", waitUntil(5_000) { "next" in events })

    MediaSessionRepository.skipPrevious()
    assertTrue("Skip previous was not delivered", waitUntil(5_000) { "previous" in events })
  }

  @Test
  fun artwork_followsBitmapChangesEvenWhenTrackTextStaysTheSame() {
    val firstArtwork = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
    val secondArtwork = Bitmap.createBitmap(300, 150, Bitmap.Config.ARGB_8888)
    val thirdArtwork = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888)
    val mediaSession = MediaSession(context, "media-widget-artwork-test")
    session = mediaSession
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    instrumentation.runOnMainSync {
      mediaSession.setMetadata(metadata("First Song", "First Artist", firstArtwork))
      mediaSession.setPlaybackState(state(PlaybackState.STATE_PLAYING, 0L))
      mediaSession.isActive = true
    }
    instrumentation.waitForIdleSync()
    MediaSessionRepository.refresh(context)

    assertTrue(
      "Initial artwork was not mirrored",
      waitUntil(5_000) {
        MediaSessionRepository.state.value.title == "First Song" &&
          MediaSessionRepository.state.value.artwork?.let { it.width == 192 && it.height == 192 } == true
      },
    )

    // Players publish a track change in stages: new text can arrive with the previous bitmap,
    // and the bitmap is only replaced in a later metadata update with identical text.
    instrumentation.runOnMainSync {
      mediaSession.setMetadata(metadata("Next Song", "Next Artist", firstArtwork))
    }
    instrumentation.waitForIdleSync()
    assertTrue(
      "Staged track change did not arrive",
      waitUntil(5_000) {
        MediaSessionRepository.state.value.title == "Next Song" &&
          MediaSessionRepository.state.value.artwork?.let { it.width == 192 && it.height == 192 } == true
      },
    )

    instrumentation.runOnMainSync {
      mediaSession.setMetadata(metadata("Next Song", "Next Artist", secondArtwork))
    }
    instrumentation.waitForIdleSync()
    assertTrue(
      "Artwork did not update when the bitmap changed for the same track text",
      waitUntil(5_000) {
        MediaSessionRepository.state.value.title == "Next Song" &&
          MediaSessionRepository.state.value.artwork?.let { it.width == 192 && it.height == 96 } == true
      },
    )

    instrumentation.runOnMainSync {
      mediaSession.setMetadata(metadata("Next Song", "Next Artist", thirdArtwork))
    }
    instrumentation.waitForIdleSync()
    assertTrue(
      "Second bitmap change for the same track text was not mirrored",
      waitUntil(5_000) {
        MediaSessionRepository.state.value.artwork?.let { it.width == 96 && it.height == 192 } == true
      },
    )
  }

  @Test
  fun appBadge_isRenderedForPlayingPackage() {
    val mediaSession = MediaSession(context, "media-widget-badge-test")
    session = mediaSession
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    instrumentation.runOnMainSync {
      mediaSession.setMetadata(
        metadata("Badge Track", "Badge Artist", Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)),
      )
      mediaSession.setPlaybackState(state(PlaybackState.STATE_PLAYING, 0L))
      mediaSession.isActive = true
    }
    instrumentation.waitForIdleSync()
    MediaSessionRepository.refresh(context)

    assertTrue(
      "App badge bitmap was not generated",
      waitUntil(5_000) {
        MediaSessionRepository.state.value.title == "Badge Track" &&
          MediaSessionRepository.state.value.appBadge != null
      },
    )
    val badge = MediaSessionRepository.state.value.appBadge!!
    val density = context.resources.displayMetrics.density
    val glyph = (22f * density).roundToInt().coerceAtLeast(16)
    val pad = (6f * density).roundToInt().coerceAtLeast(2)
    assertEquals(glyph + pad * 2, badge.width)
    assertEquals(glyph + pad * 2, badge.height)
    var visiblePixels = 0
    for (y in 0 until badge.height step 2) {
      for (x in 0 until badge.width step 2) {
        if (badge.getPixel(x, y) != 0) visiblePixels++
      }
    }
    assertTrue("App badge bitmap is empty", visiblePixels > 0)
  }

  private fun metadata(title: String, artist: String, artwork: Bitmap): MediaMetadata =
    MediaMetadata.Builder()
      .putString(MediaMetadata.METADATA_KEY_TITLE, title)
      .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
      .putString(MediaMetadata.METADATA_KEY_ALBUM, "Widget Test Album")
      .putLong(MediaMetadata.METADATA_KEY_DURATION, 180_000L)
      .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
      .build()

  private fun state(code: Int, positionMs: Long): PlaybackState =
    PlaybackState.Builder()
      .setActions(
        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
          PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
          PlaybackState.ACTION_SKIP_TO_PREVIOUS,
      )
      .setState(code, positionMs, if (code == PlaybackState.STATE_PLAYING) 1f else 0f)
      .build()

  private fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (SystemClock.uptimeMillis() < deadline) {
      if (condition()) return true
      SystemClock.sleep(50)
    }
    return condition()
  }
}
