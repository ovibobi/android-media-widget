package com.mediawidget.app.widget

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.mediawidget.app.MainActivity
import com.mediawidget.app.R
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.media.NowPlayingState
import com.mediawidget.app.media.formatClockTime

private val WidgetBackground = Color(0xFF14141B)
private val ArtworkBackground = Color(0xFF2B2B3A)
private val ControlBackground = Color(0xFF2A2A35)
private val DisabledControlBackground = Color(0xFF20202A)
private val Accent = Color(0xFF7C5CFF)
private val TitleColor = Color(0xFFF5F5FA)
private val ArtistColor = Color(0xFFB0B0C0)
private val EnabledIconColor = Color(0xFFFFFFFF)
private val DisabledIconColor = Color(0xFF5C5C6B)

private data class MediaWidgetStrings(
  val previous: String,
  val play: String,
  val pause: String,
  val next: String,
  val musicNote: String,
  val albumArt: String,
  val unknownTitle: String,
  val unknownArtist: String,
  val needAccessTitle: String,
  val needAccessBody: String,
  val nothingPlayingTitle: String,
  val nothingPlayingBody: String,
)

/**
 * Home-screen media widget built with Jetpack Glance.
 *
 * The widget mirrors the phone's active media session (see [MediaSessionRepository]) — the same
 * session Android exposes as the media controls in the notification shade — so it works with any
 * player that publishes a media session (YouTube Music, Tidal, Spotify, podcasts, browsers, ...).
 *
 * The widget only redraws when something it shows actually changes (track, artwork, play/pause,
 * available controls, session). While a track plays, the elapsed-time text ticks by itself inside
 * a native Chronometer embedded via [AndroidRemoteViews]; the widget is not updated once per
 * second, which avoids the full re-inflation (blink / jumping elements) launchers such as HyperOS
 * perform on every RemoteViews update.
 */
class MediaWidget : GlanceAppWidget() {
  // Render at the exact size the launcher gives the widget so it stretches when resized.
  override val sizeMode: SizeMode = SizeMode.Exact

  override suspend fun provideGlance(context: Context, id: GlanceId) {
    MediaSessionRepository.ensureStarted(context)
    val strings = MediaWidgetStrings(
      previous = context.getString(R.string.widget_previous),
      play = context.getString(R.string.widget_play),
      pause = context.getString(R.string.widget_pause),
      next = context.getString(R.string.widget_next),
      musicNote = context.getString(R.string.widget_music_note),
      albumArt = context.getString(R.string.widget_album_art),
      unknownTitle = context.getString(R.string.widget_unknown_title),
      unknownArtist = context.getString(R.string.widget_unknown_artist),
      needAccessTitle = context.getString(R.string.widget_need_access_title),
      needAccessBody = context.getString(R.string.widget_need_access_body),
      nothingPlayingTitle = context.getString(R.string.widget_nothing_playing_title),
      nothingPlayingBody = context.getString(R.string.widget_nothing_playing_body),
    )
    provideContent {
      val state by MediaSessionRepository.widgetState.collectAsState()
      MediaWidgetContent(state = state, strings = strings)
    }
  }
}

@Composable
private fun MediaWidgetContent(state: NowPlayingState, strings: MediaWidgetStrings) {
  if (!state.listenerEnabled || !state.hasSession) {
    WidgetPlaceholderCard(
      title = if (!state.listenerEnabled) strings.needAccessTitle else strings.nothingPlayingTitle,
      body = if (!state.listenerEnabled) strings.needAccessBody else strings.nothingPlayingBody,
      onClick = actionStartActivity<MainActivity>(),
      strings = strings,
    )
    return
  }

  val openAction: Action =
    state.launchComponent?.let { actionStartActivity(it) } ?: actionStartActivity<MainActivity>()

  Row(
    modifier = GlanceModifier
      .fillMaxSize()
      .background(ColorProvider(WidgetBackground))
      .cornerRadius(24.dp)
      .clickable(openAction)
      .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = GlanceModifier
        .size(72.dp)
        .background(ColorProvider(ArtworkBackground))
        .cornerRadius(14.dp),
      contentAlignment = Alignment.Center,
    ) {
      val artwork = state.artwork
      if (artwork != null) {
        Image(
          provider = ImageProvider(artwork),
          contentDescription = strings.albumArt,
          contentScale = ContentScale.Crop,
          modifier = GlanceModifier.fillMaxSize().cornerRadius(14.dp),
        )
      } else {
        Image(
          provider = ImageProvider(R.drawable.ic_music_note),
          contentDescription = strings.musicNote,
          modifier = GlanceModifier.size(34.dp),
        )
      }
    }
    Spacer(GlanceModifier.width(12.dp))
    Column(
      modifier = GlanceModifier.defaultWeight(),
      horizontalAlignment = Alignment.Start,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = state.title ?: strings.unknownTitle,
        maxLines = 1,
        style = TextStyle(
          color = ColorProvider(TitleColor),
          fontSize = 16.sp,
          fontWeight = FontWeight.Bold,
        ),
      )
      Text(
        text = state.artist ?: state.appLabel ?: strings.unknownArtist,
        maxLines = 1,
        style = TextStyle(
          color = ColorProvider(ArtistColor),
          fontSize = 12.sp,
          fontWeight = FontWeight.Normal,
        ),
      )
      Spacer(GlanceModifier.size(6.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        WidgetIconButton(
          iconRes = R.drawable.ic_skip_previous,
          contentDescription = strings.previous,
          enabled = state.canSkipPrevious,
          onClick = actionRunCallback<PreviousTrackAction>(),
        )
        Spacer(GlanceModifier.width(10.dp))
        WidgetIconButton(
          iconRes = if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
          contentDescription = if (state.isPlaying) strings.pause else strings.play,
          enabled = state.canTogglePlayPause,
          onClick = actionRunCallback<TogglePlayPauseAction>(),
          highlighted = true,
        )
        Spacer(GlanceModifier.width(10.dp))
        WidgetIconButton(
          iconRes = R.drawable.ic_skip_next,
          contentDescription = strings.next,
          enabled = state.canSkipNext,
          onClick = actionRunCallback<NextTrackAction>(),
        )
      }
      if (state.durationMs > 0L) {
        Spacer(GlanceModifier.size(6.dp))
        ElapsedTimeText(state)
      }
    }
  }
}

/**
 * Self-ticking `elapsed / duration` text. A native [android.widget.Chronometer] embedded through
 * [AndroidRemoteViews] advances its own text inside the launcher process, so the widget does not
 * need a RemoteViews update every second while a track is playing.
 */
@OptIn(ExperimentalGlanceApi::class)
@Composable
private fun ElapsedTimeText(state: NowPlayingState) {
  val context = LocalContext.current
  val elapsedTime = remember(state.packageName, state.title, state.isPlaying, state.positionMs, state.durationMs) {
    val baseElapsedRealtimeMs = SystemClock.elapsedRealtime() - state.positionMs.coerceAtLeast(0L)
    RemoteViews(context.packageName, R.layout.widget_elapsed_time).apply {
      setChronometer(R.id.widget_chronometer, baseElapsedRealtimeMs, null, state.isPlaying)
      setTextViewText(R.id.widget_elapsed_total, " / " + formatClockTime(state.durationMs))
    }
  }
  AndroidRemoteViews(remoteViews = elapsedTime)
}

@Composable
private fun WidgetPlaceholderCard(
  title: String,
  body: String,
  onClick: Action,
  strings: MediaWidgetStrings,
) {
  Row(
    modifier = GlanceModifier
      .fillMaxSize()
      .background(ColorProvider(WidgetBackground))
      .cornerRadius(24.dp)
      .clickable(onClick)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = GlanceModifier
        .size(56.dp)
        .background(ColorProvider(ArtworkBackground))
        .cornerRadius(14.dp),
      contentAlignment = Alignment.Center,
    ) {
      Image(
        provider = ImageProvider(R.drawable.ic_music_note),
        contentDescription = strings.musicNote,
        modifier = GlanceModifier.size(28.dp),
      )
    }
    Spacer(GlanceModifier.width(14.dp))
    Column(
      modifier = GlanceModifier.defaultWeight(),
      horizontalAlignment = Alignment.Start,
    ) {
      Text(
        text = title,
        maxLines = 1,
        style = TextStyle(
          color = ColorProvider(TitleColor),
          fontSize = 16.sp,
          fontWeight = FontWeight.Bold,
        ),
      )
      Text(
        text = body,
        maxLines = 2,
        style = TextStyle(
          color = ColorProvider(ArtistColor),
          fontSize = 12.sp,
          fontWeight = FontWeight.Normal,
        ),
      )
    }
  }
}

@Composable
private fun WidgetIconButton(
  iconRes: Int,
  contentDescription: String,
  onClick: Action,
  enabled: Boolean = true,
  highlighted: Boolean = false,
) {
  val background = when {
    !enabled -> DisabledControlBackground
    highlighted -> Accent
    else -> ControlBackground
  }
  val baseModifier = GlanceModifier
    .size(36.dp)
    .background(ColorProvider(background))
    .cornerRadius(18.dp)
  val modifier = if (enabled) baseModifier.clickable(onClick) else baseModifier

  Box(modifier = modifier, contentAlignment = Alignment.Center) {
    Image(
      provider = ImageProvider(iconRes),
      contentDescription = contentDescription,
      modifier = GlanceModifier.size(20.dp),
      colorFilter = ColorFilter.tint(
        ColorProvider(if (enabled) EnabledIconColor else DisabledIconColor),
      ),
    )
  }
}
