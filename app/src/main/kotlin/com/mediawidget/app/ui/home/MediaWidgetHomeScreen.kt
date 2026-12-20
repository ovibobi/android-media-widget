package com.mediawidget.app.ui.home

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mediawidget.app.R
import com.mediawidget.app.appearance.AppearancePalette
import com.mediawidget.app.appearance.WidgetAppearance
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.media.NowPlayingState
import com.mediawidget.app.media.formatTime
import com.mediawidget.app.media.livePositionMs
import com.mediawidget.app.media.progressFraction
import com.mediawidget.app.ui.theme.MediaWidgetTheme
import com.mediawidget.app.widget.MediaWidgetReceiver
import kotlinx.coroutines.delay

/**
 * App shell: shows the notification-access state and the currently mirrored media session, and
 * explains how to place the widget on the home screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaWidgetHomeScreen(
  modifier: Modifier = Modifier,
  appearance: WidgetAppearance = WidgetAppearance.DEFAULTS,
  onOpenAppearance: () -> Unit = {},
) {
  val context = LocalContext.current
  val canPinWidget = remember(context) { isPinWidgetSupported(context) }
  val mediaState by MediaSessionRepository.state.collectAsState()

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .padding(innerPadding)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text = stringResource(R.string.home_headline),
        style = MaterialTheme.typography.headlineSmall,
      )
      Text(
        text = stringResource(R.string.home_summary),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      MediaStatusCard(
        state = mediaState,
        onManageAccess = { openNotificationAccessSettings(context) },
      )
      AppearanceCard(appearance = appearance, onClick = onOpenAppearance)
      InfoCard(title = stringResource(R.string.home_add_widget_title)) {
        StepText(stringResource(R.string.home_step_1))
        StepText(stringResource(R.string.home_step_2))
        StepText(stringResource(R.string.home_step_3))
        StepText(stringResource(R.string.home_step_4))
        Button(
          onClick = { requestPinWidget(context) },
          enabled = canPinWidget,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(stringResource(R.string.home_add_widget_button))
        }
        if (!canPinWidget) {
          Text(
            text = stringResource(R.string.home_add_widget_unsupported),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun AppearanceCard(appearance: WidgetAppearance, onClick: () -> Unit) {
  val systemDark = isSystemInDarkTheme()
  val palette = remember(appearance, systemDark) {
    AppearancePalette.resolve(appearance, systemDark)
  }
  val description = stringResource(R.string.home_appearance_description)
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("home_appearance_card")
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { contentDescription = description },
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color(palette.effectiveBgArgb))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
        Box(
          modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color(palette.accentArgb)),
        )
        Box(
          modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color(palette.titleArgb))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.home_appearance_title),
          style = MaterialTheme.typography.titleMedium,
        )
        Text(
          text = stringResource(R.string.home_appearance_subtitle),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Icon(
        painter = painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun MediaStatusCard(state: NowPlayingState, onManageAccess: () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (!state.listenerEnabled) {
        Text(
          text = stringResource(R.string.home_access_needed_title),
          style = MaterialTheme.typography.titleMedium,
        )
        Text(
          text = stringResource(R.string.home_access_needed_body),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onManageAccess, modifier = Modifier.fillMaxWidth()) {
          Text(stringResource(R.string.home_access_button))
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.home_now_playing_title),
            style = MaterialTheme.typography.titleMedium,
          )
          TextButton(onClick = onManageAccess) {
            Text(stringResource(R.string.home_access_manage))
          }
        }
        if (state.hasSession) {
          NowPlayingDetails(state)
        } else {
          Text(
            text = stringResource(R.string.home_nothing_playing),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun NowPlayingDetails(state: NowPlayingState) {
  val playerName = state.appLabel ?: stringResource(R.string.home_unknown_player)
  // The repository only publishes on media events, so the app shell advances the playback
  // position locally while a track is playing (the widget uses its own self-ticking Chronometer).
  val anchorElapsedAtMs = remember(
    state.packageName,
    state.title,
    state.isPlaying,
    state.positionMs,
    state.durationMs,
  ) {
    SystemClock.elapsedRealtime()
  }
  var tickElapsedAtMs by remember { mutableLongStateOf(anchorElapsedAtMs) }
  LaunchedEffect(state.isPlaying, anchorElapsedAtMs) {
    tickElapsedAtMs = anchorElapsedAtMs
    while (state.isPlaying) {
      delay(500L)
      tickElapsedAtMs = SystemClock.elapsedRealtime()
    }
  }
  val positionMs = livePositionMs(
    state = state,
    elapsedSinceStateMs = (tickElapsedAtMs - anchorElapsedAtMs).coerceAtLeast(0L),
  )
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = state.title ?: stringResource(R.string.widget_unknown_title),
      style = MaterialTheme.typography.titleLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = state.artist ?: stringResource(R.string.widget_unknown_artist),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = stringResource(
        if (state.isPlaying) R.string.home_playing_in else R.string.home_paused_in,
        playerName,
      ),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val progress = progressFraction(positionMs, state.durationMs)
    if (progress != null) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(4.dp)
          .clip(RoundedCornerShape(2.dp))
          .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)),
      ) {
        Box(
          modifier = Modifier
            .fillMaxWidth(progress)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.primary),
        )
      }
      Text(
        text = "${formatTime(positionMs)} / ${formatTime(state.durationMs)}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      IconButton(
        onClick = { MediaSessionRepository.skipPrevious() },
        enabled = state.canSkipPrevious,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_skip_previous),
          contentDescription = stringResource(R.string.widget_previous),
        )
      }
      IconButton(
        onClick = { MediaSessionRepository.togglePlayPause() },
        enabled = state.canTogglePlayPause,
      ) {
        Icon(
          painter = painterResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
          ),
          contentDescription = stringResource(
            if (state.isPlaying) R.string.widget_pause else R.string.widget_play,
          ),
        )
      }
      IconButton(
        onClick = { MediaSessionRepository.skipNext() },
        enabled = state.canSkipNext,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_skip_next),
          contentDescription = stringResource(R.string.widget_next),
        )
      }
    }
  }
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(text = title, style = MaterialTheme.typography.titleMedium)
      content()
    }
  }
}

@Composable
private fun StepText(text: String) {
  Text(text = text, style = MaterialTheme.typography.bodyMedium)
}

private fun openNotificationAccessSettings(context: Context) {
  val notificationAccess = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  runCatching { context.startActivity(notificationAccess) }
    .onFailure {
      runCatching {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }
    }
}

/** True when the launcher supports the system pin-widget dialog (API 26+ and launcher opt-in). */
private fun isPinWidgetSupported(context: Context): Boolean =
  Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
    AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

/** Asks the launcher to place the Media Widget on the home screen. */
private fun requestPinWidget(context: Context) {
  if (!isPinWidgetSupported(context)) return
  val manager = AppWidgetManager.getInstance(context)
  val provider = ComponentName(context, MediaWidgetReceiver::class.java)
  manager.requestPinAppWidget(provider, null, null)
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun MediaWidgetHomeScreenPreview() {
  MediaWidgetTheme { MediaWidgetHomeScreen() }
}
