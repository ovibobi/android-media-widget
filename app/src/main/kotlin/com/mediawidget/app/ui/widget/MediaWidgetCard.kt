package com.mediawidget.app.ui.widget

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediawidget.app.R
import com.mediawidget.app.appearance.WidgetPalette

/** Content rendered inside the real 4x1 widget card (also used by the app's live previews). */
sealed interface WidgetCardContent {
  data class NowPlaying(
    val title: String,
    val artist: String,
    val elapsed: String,
    val total: String,
    val progress: Float,
    val isPlaying: Boolean,
    val artwork: ImageBitmap? = null,
    val appBadge: ImageBitmap? = null,
    /** Preview-only: paint the sample gradient artwork instead of the placeholder tile. */
    val showSampleArt: Boolean = false,
    /** Preview-only: paint a sample playing-app badge when no real badge bitmap exists. */
    val showSampleBadge: Boolean = false,
    val canPrevious: Boolean = true,
    val canTogglePlayPause: Boolean = true,
    val canNext: Boolean = true,
  ) : WidgetCardContent

  data class Placeholder(
    val title: String,
    val body: String,
  ) : WidgetCardContent
}

/** Optional interactive transport handlers (null keeps the card decorative, e.g. in previews). */
data class WidgetCardActions(
  val onPrevious: (() -> Unit)? = null,
  val onTogglePlayPause: (() -> Unit)? = null,
  val onNext: (() -> Unit)? = null,
)

data class WidgetCardStrings(
  val previewDescription: String? = null,
  val albumArtDescription: String? = null,
  val musicNoteDescription: String? = null,
  val previousDescription: String? = null,
  val playDescription: String? = null,
  val pauseDescription: String? = null,
  val nextDescription: String? = null,
)

/**
 * Faithful Compose rendering of the real 4x1 home-screen widget layout: 24 dp rounded card,
 * full-bleed 90 dp artwork tile clipped rounded-left, playing-app badge, title/artist, prev/play/
 * next controls (prev/next foreground follows text color, solid accent play circle with auto-ink
 * glyph), right-aligned clock and progress bar; or the placeholder state when there is no session.
 */
@Composable
fun MediaWidgetCard(
  palette: WidgetPalette,
  content: WidgetCardContent,
  modifier: Modifier = Modifier,
  height: Dp = 92.dp,
  actions: WidgetCardActions? = null,
  strings: WidgetCardStrings = WidgetCardStrings(),
  tag: String? = null,
) {
  val shape = RoundedCornerShape(24.dp)
  Row(
    modifier = modifier
      .fillMaxWidth()
      .height(height)
      .clip(shape)
      .background(Color(palette.cardArgb))
      .then(if (tag != null) Modifier.testTag(tag) else Modifier)
      .then(
        if (strings.previewDescription != null) {
          Modifier.semantics { contentDescription = strings.previewDescription }
        } else {
          Modifier
        },
      ),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    when (content) {
      is WidgetCardContent.Placeholder -> {
        Box(
          modifier = Modifier
            .width(90.dp)
            .fillMaxHeight()
            .background(Color(palette.artPlaceholderArgb)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_music_note),
            contentDescription = strings.musicNoteDescription,
            tint = Color(palette.secondaryArgb),
            modifier = Modifier.size(30.dp),
          )
        }
        Column(
          modifier = Modifier
            .weight(1f)
            .padding(start = 12.dp, end = 16.dp),
          verticalArrangement = Arrangement.Center,
        ) {
          Text(
            text = content.title,
            color = Color(palette.titleArgb),
            fontSize = 15.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = content.body,
            color = Color(palette.secondaryArgb),
            fontSize = 11.5.sp,
            lineHeight = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
          )
        }
      }

      is WidgetCardContent.NowPlaying -> {
        NowPlayingArt(palette = palette, content = content, strings = strings)
        Column(
          modifier = Modifier
            .weight(1f)
            .padding(start = 12.dp, end = 14.dp),
          verticalArrangement = Arrangement.Center,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = content.title,
                color = Color(palette.titleArgb),
                fontSize = 15.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = content.artist,
                color = Color(palette.secondaryArgb),
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              WidgetControlButton(
                size = 30.dp,
                iconSize = 16.dp,
                background = Color(palette.controlBgArgb),
                tint = Color(palette.titleArgb),
                iconRes = R.drawable.ic_skip_previous,
                enabled = content.canPrevious,
                onClick = actions?.onPrevious,
                description = strings.previousDescription,
              )
              Spacer(Modifier.width(6.dp))
              WidgetControlButton(
                size = 34.dp,
                iconSize = 18.dp,
                background = Color(palette.accentArgb),
                tint = Color(palette.onAccentArgb),
                iconRes = if (content.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                enabled = content.canTogglePlayPause,
                onClick = actions?.onTogglePlayPause,
                description = if (content.isPlaying) {
                  strings.pauseDescription
                } else {
                  strings.playDescription
                },
              )
              Spacer(Modifier.width(6.dp))
              WidgetControlButton(
                size = 30.dp,
                iconSize = 16.dp,
                background = Color(palette.controlBgArgb),
                tint = Color(palette.titleArgb),
                iconRes = R.drawable.ic_skip_next,
                enabled = content.canNext,
                onClick = actions?.onNext,
                description = strings.nextDescription,
              )
            }
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 4.dp),
            horizontalArrangement = Arrangement.End,
          ) {
            Text(
              text = content.elapsed,
              color = Color(palette.secondaryArgb),
              fontSize = 10.sp,
              lineHeight = 12.sp,
            )
            Text(
              text = content.total,
              color = Color(palette.secondaryArgb),
              fontSize = 10.sp,
              lineHeight = 12.sp,
            )
          }
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 3.dp)
              .height(4.dp)
              .clip(RoundedCornerShape(2.dp))
              .background(Color(palette.trackArgb)),
          ) {
            val progress = content.progress.coerceIn(0f, 1f)
            if (progress > 0f) {
              Box(
                modifier = Modifier
                  .fillMaxWidth(progress)
                  .fillMaxHeight()
                  .background(Color(palette.accentArgb)),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NowPlayingArt(
  palette: WidgetPalette,
  content: WidgetCardContent.NowPlaying,
  strings: WidgetCardStrings,
) {
  Box(
    modifier = Modifier
      .width(90.dp)
      .fillMaxHeight(),
  ) {
    val artwork = content.artwork
    when {
      artwork != null -> Image(
        bitmap = artwork,
        contentDescription = strings.albumArtDescription,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      content.showSampleArt -> Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.linearGradient(
              listOf(Color(0xFFFF5E62), Color(0xFFFF8A5C), Color(0xFF7C5CFF)),
            ),
          ),
      )
      else -> Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color(palette.artPlaceholderArgb)),
      )
    }
    if (artwork == null) {
      Icon(
        painter = painterResource(R.drawable.ic_music_note),
        contentDescription = if (content.showSampleArt) null else strings.musicNoteDescription,
        tint = Color(palette.secondaryArgb),
        modifier = Modifier
          .align(Alignment.Center)
          .size(30.dp),
      )
    }
    val badge = content.appBadge
    when {
      badge != null -> Image(
        bitmap = badge,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .size(34.dp),
      )
      content.showSampleBadge -> Box(
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(5.dp)
          .size(18.dp)
          .clip(CircleShape)
          .background(Color(0x94101016)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_music_note),
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(10.dp),
        )
      }
    }
  }
}

@Composable
private fun WidgetControlButton(
  size: Dp,
  iconSize: Dp,
  background: Color,
  tint: Color,
  iconRes: Int,
  enabled: Boolean,
  onClick: (() -> Unit)?,
  description: String?,
) {
  val interactive = onClick != null
  Box(
    modifier = Modifier
      .size(size)
      .clip(CircleShape)
      .background(background)
      .then(
        if (interactive) {
          Modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description.orEmpty() }
        } else {
          Modifier
        },
      ),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = null,
      tint = if (interactive && !enabled) tint.copy(alpha = 96f / 255f) else tint,
      modifier = Modifier.size(iconSize),
    )
  }
}
