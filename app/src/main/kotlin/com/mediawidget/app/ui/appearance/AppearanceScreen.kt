@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.mediawidget.app.ui.appearance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mediawidget.app.R
import com.mediawidget.app.appearance.AppearanceIntensity
import com.mediawidget.app.appearance.AppearancePalette
import com.mediawidget.app.appearance.AppearanceTheme
import com.mediawidget.app.appearance.ColorMode
import com.mediawidget.app.appearance.ContrastLevel
import com.mediawidget.app.appearance.WidgetAppearance
import com.mediawidget.app.appearance.WidgetPalette
import com.mediawidget.app.appearance.hslColorInt
import com.mediawidget.app.appearance.onAccentColorFor
import com.mediawidget.app.appearance.rgbToHex
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.media.NowPlayingState
import com.mediawidget.app.media.formatClockTime
import com.mediawidget.app.media.progressFraction
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Entry mode of the shared Appearance screen. */
enum class AppearanceEntry { IN_APP, CONFIG }

private data class PreviewMedia(
  val title: String,
  val artist: String,
  val elapsed: String,
  val total: String,
  val progress: Float,
  val isPlaying: Boolean,
  val artwork: androidx.compose.ui.graphics.ImageBitmap?,
  val showSampleArt: Boolean,
)

private val AppearanceSaver: Saver<WidgetAppearance, Any> = listSaver(
  save = { a ->
    listOf(
      a.intensity.key,
      a.theme.key,
      a.backgroundMode.key,
      a.backgroundHue,
      a.backgroundLightness,
      a.backgroundOpacity,
      a.textMode.key,
      a.textHue,
      a.textLightness,
      a.accentPreset,
      a.accentHue,
      a.accentLightness,
    )
  },
  restore = { list ->
    WidgetAppearance(
      intensity = AppearanceIntensity.fromKey(list[0] as String),
      theme = AppearanceTheme.fromKey(list[1] as String),
      backgroundMode = ColorMode.fromKey(list[2] as String),
      backgroundHue = list[3] as Int,
      backgroundLightness = list[4] as Int,
      backgroundOpacity = list[5] as Int,
      textMode = ColorMode.fromKey(list[6] as String),
      textHue = list[7] as Int,
      textLightness = list[8] as Int,
      accentPreset = list[9] as Int,
      accentHue = list[10] as Int,
      accentLightness = list[11] as Int,
    ).sanitized()
  },
)

/**
 * Shared Appearance screen used by the in-app entry and both launcher configure flows.
 *
 * Layout contract: fixed/sticky live 4x1 widget preview under the app bar and a scrollable options
 * column beneath it (Theme -> Background -> Text color -> Accent color). Custom sliders are only
 * composed while their section's Custom option is selected; hidden values stay in [draft].
 *
 * - [AppearanceEntry.IN_APP]: changes are applied live via [onChanged] (auto-saved); Reset restores
 *   defaults via [onReset].
 * - [AppearanceEntry.CONFIG]: draft-until-Done; [onDone] commits, [onCancel] discards.
 */
@Composable
fun AppearanceScreen(
  initial: WidgetAppearance,
  entry: AppearanceEntry,
  onChanged: (WidgetAppearance) -> Unit = {},
  onReset: () -> Unit = {},
  onDone: (WidgetAppearance) -> Unit = {},
  onCancel: () -> Unit = {},
  onBack: () -> Unit = {},
  onCommit: () -> Unit = {},
) {
  var draft by rememberSaveable(stateSaver = AppearanceSaver) {
    mutableStateOf(initial.sanitized())
  }
  val systemDark = isSystemInDarkTheme()
  val palette = remember(draft, systemDark) { AppearancePalette.resolve(draft, systemDark) }
  val mediaState by MediaSessionRepository.state.collectAsState()
  val media = rememberPreviewMedia(mediaState)

  val update: (WidgetAppearance) -> Unit = { candidate ->
    val clean = candidate.sanitized()
    draft = clean
    if (entry == AppearanceEntry.IN_APP) {
      onChanged(clean)
    }
  }
  val resetToDefaults: () -> Unit = {
    draft = WidgetAppearance.DEFAULTS
    if (entry == AppearanceEntry.IN_APP) {
      onReset()
    }
  }

  BackHandler {
    if (entry == AppearanceEntry.CONFIG) {
      onCancel()
    } else {
      onBack()
    }
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.appearance_title)) },
        navigationIcon = {
          if (entry == AppearanceEntry.CONFIG) {
            IconButton(onClick = onCancel) {
              Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.appearance_cancel),
              )
            }
          } else {
            IconButton(onClick = onBack) {
              Icon(
                painter = painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.appearance_back),
              )
            }
          }
        },
        actions = {
          if (entry == AppearanceEntry.CONFIG) {
            TextButton(onClick = { onDone(draft.sanitized()) }) {
              Text(stringResource(R.string.appearance_done))
            }
          } else {
            TextButton(onClick = resetToDefaults) {
              Text(stringResource(R.string.appearance_reset))
            }
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      // FIXED preview header: never scrolls, stays visible while the options column scrolls.
      WidgetPreviewHeader(palette = palette, appearance = draft, media = media)
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
      // SCROLLABLE options column (remaining height only).
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 12.dp),
      ) {
        ThemeSection(draft = draft, onUpdate = update)
        SectionDivider()
        BackgroundSection(draft = draft, onUpdate = update, onCommit = onCommit)
        SectionDivider()
        TextColorSection(draft = draft, palette = palette, onUpdate = update, onCommit = onCommit)
        SectionDivider()
        AccentSection(draft = draft, palette = palette, onUpdate = update, onCommit = onCommit)
        Spacer(Modifier.height(12.dp))
        OptionsFooter(entry = entry, onReset = resetToDefaults)
      }
    }
  }
}

@Composable
private fun rememberPreviewMedia(state: NowPlayingState): PreviewMedia {
  val sampleTitle = stringResource(R.string.widget_preview_title)
  val sampleArtist = stringResource(R.string.widget_preview_artist)
  val sampleElapsed = stringResource(R.string.widget_preview_time_elapsed)
  val sampleTotal = stringResource(R.string.widget_preview_time_total)
  val unknownTitle = stringResource(R.string.widget_unknown_title)
  val unknownArtist = stringResource(R.string.widget_unknown_artist)
  return remember(
    state,
    sampleTitle,
    sampleArtist,
    sampleElapsed,
    sampleTotal,
    unknownTitle,
    unknownArtist,
  ) {
    if (state.listenerEnabled && state.hasSession) {
      val durationMs = state.durationMs
      PreviewMedia(
        title = state.title?.takeIf { it.isNotBlank() } ?: unknownTitle,
        artist = state.artist?.takeIf { it.isNotBlank() } ?: state.appLabel ?: unknownArtist,
        elapsed = formatClockTime(state.positionMs),
        total = if (durationMs > 0L) " / " + formatClockTime(durationMs) else "",
        progress = progressFraction(state.positionMs, durationMs) ?: 0f,
        isPlaying = state.isPlaying,
        artwork = state.artwork?.asImageBitmap(),
        showSampleArt = false,
      )
    } else {
      PreviewMedia(
        title = sampleTitle,
        artist = sampleArtist,
        elapsed = sampleElapsed,
        total = sampleTotal,
        progress = 0.32f,
        isPlaying = true,
        artwork = null,
        showSampleArt = true,
      )
    }
  }
}

// ---------------------------------------------------------------------------------------------
// Sticky preview
// ---------------------------------------------------------------------------------------------

@Composable
private fun WidgetPreviewHeader(
  palette: WidgetPalette,
  appearance: WidgetAppearance,
  media: PreviewMedia,
) {
  val previewDescription = stringResource(R.string.appearance_preview_description)
  val wallpaperBrush = remember {
    Brush.linearGradient(
      colors = listOf(
        Color(0xFF40527A),
        Color(0xFF6C3E8C),
        Color(0xFF1B2234),
        Color(0xFF0B0E16),
      ),
    )
  }
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 2.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(Color(0xFF4ADE80)),
        )
        Spacer(Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.appearance_live_preview).uppercase(),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          letterSpacing = 1.sp,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      val resolvedLabel = stringResource(
        if (palette.resolvedTheme == AppearanceTheme.DARK) {
          R.string.appearance_theme_dark
        } else {
          R.string.appearance_theme_light
        },
      )
      val caption = if (appearance.theme == AppearanceTheme.SYSTEM) {
        stringResource(R.string.appearance_preview_caption_system, resolvedLabel)
      } else {
        stringResource(R.string.appearance_preview_caption, resolvedLabel)
      }
      Text(
        text = caption,
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(20.dp))
        .background(wallpaperBrush)
        .padding(12.dp),
    ) {
      PreviewWidgetCard(
        palette = palette,
        media = media,
        description = previewDescription,
      )
    }
  }
}

@Composable
private fun PreviewWidgetCard(
  palette: WidgetPalette,
  media: PreviewMedia,
  description: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(84.dp)
      .clip(RoundedCornerShape(22.dp))
      .background(Color(palette.cardArgb))
      .testTag("appearance_preview")
      .semantics { contentDescription = description },
  ) {
    // Full-bleed artwork tile with rounded left corners.
    Box(
      modifier = Modifier
        .width(84.dp)
        .fillMaxHeight()
        .clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)),
    ) {
      when {
        media.artwork != null -> Image(
          bitmap = media.artwork,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        media.showSampleArt -> Box(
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
      if (media.artwork == null) {
        Icon(
          painter = painterResource(R.drawable.ic_music_note),
          contentDescription = null,
          tint = Color(palette.secondaryArgb),
          modifier = Modifier
            .align(Alignment.Center)
            .size(26.dp),
        )
      }
      // Playing-app badge hint.
      Box(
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

    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxHeight()
        .padding(start = 11.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
      verticalArrangement = Arrangement.Center,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = media.title,
            color = Color(palette.titleArgb),
            fontSize = 14.5.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = media.artist,
            color = Color(palette.secondaryArgb),
            fontSize = 11.sp,
            lineHeight = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          PreviewCircleButton(
            background = Color(palette.controlBgArgb),
            tint = Color(palette.titleArgb),
            iconRes = R.drawable.ic_skip_previous,
            size = 27.dp,
            iconSize = 15.dp,
          )
          PreviewCircleButton(
            background = Color(palette.accentArgb),
            tint = Color(palette.onAccentArgb),
            iconRes = if (media.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
            size = 31.dp,
            iconSize = 16.dp,
          )
          PreviewCircleButton(
            background = Color(palette.controlBgArgb),
            tint = Color(palette.titleArgb),
            iconRes = R.drawable.ic_skip_next,
            size = 27.dp,
            iconSize = 15.dp,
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
          text = media.elapsed,
          color = Color(palette.secondaryArgb),
          fontSize = 10.sp,
          lineHeight = 11.sp,
        )
        Text(
          text = media.total,
          color = Color(palette.secondaryArgb),
          fontSize = 10.sp,
          lineHeight = 11.sp,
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
        val progress = media.progress.coerceIn(0f, 1f)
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

@Composable
private fun PreviewCircleButton(
  background: Color,
  tint: Color,
  iconRes: Int,
  size: Dp,
  iconSize: Dp,
) {
  // Clean solid circle, no ring/halo/border/glow.
  Box(
    modifier = Modifier
      .size(size)
      .clip(CircleShape)
      .background(background),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(iconSize),
    )
  }
}

// ---------------------------------------------------------------------------------------------
// Sections
// ---------------------------------------------------------------------------------------------

@Composable
private fun SectionHeader(title: String, step: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Bottom,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
    )
    Text(
      text = step,
      style = MaterialTheme.typography.labelSmall,
      fontFamily = FontFamily.Monospace,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun SectionHint(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    lineHeight = 16.sp,
  )
}

@Composable
private fun SectionDivider() {
  HorizontalDivider(
    modifier = Modifier.padding(vertical = 14.dp),
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
  )
}

@Composable
private fun <T> SegmentedOptions(
  options: List<Pair<T, String>>,
  selected: T,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier.fillMaxWidth(),
  compact: Boolean = false,
) {
  // Original design segmented switch: rounded surfaceVariant track with a padded selected pill in
  // the surface color (dark pill + light label in dark mode, light pill + dark label in light
  // mode) and muted unselected labels. Compact variant matches the design's smaller intensity row.
  val trackShape = RoundedCornerShape(if (compact) 10.dp else 12.dp)
  val pillShape = RoundedCornerShape(if (compact) 8.dp else 9.dp)
  val trackPadding = if (compact) 2.dp else 3.dp
  val itemGap = if (compact) 2.dp else 3.dp
  Row(
    modifier = modifier
      .clip(trackShape)
      .background(MaterialTheme.colorScheme.surfaceVariant)
      .selectableGroup()
      .padding(trackPadding),
    horizontalArrangement = Arrangement.spacedBy(itemGap),
  ) {
    options.forEach { (value, label) ->
      val isSelected = value == selected
      Box(
        modifier = Modifier
          .weight(1f)
          .clip(pillShape)
          .background(
            if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
          )
          .selectable(
            selected = isSelected,
            onClick = { onSelect(value) },
            role = Role.RadioButton,
          )
          .semantics { contentDescription = label }
          .padding(
            horizontal = if (compact) 8.dp else 6.dp,
            vertical = if (compact) 6.dp else 8.dp,
          ),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = label,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = if (compact) {
            MaterialTheme.typography.bodySmall
          } else {
            MaterialTheme.typography.bodyMedium
          },
          fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
          color = if (isSelected) {
            MaterialTheme.colorScheme.onSurface
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
        )
      }
    }
  }
}

@Composable
private fun ThemeSection(
  draft: WidgetAppearance,
  onUpdate: (WidgetAppearance) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionHeader(stringResource(R.string.appearance_section_theme), "01")
    SectionHint(stringResource(R.string.appearance_theme_hint))
    SegmentedOptions(
      options = listOf(
        AppearanceTheme.SYSTEM to stringResource(R.string.appearance_theme_system),
        AppearanceTheme.LIGHT to stringResource(R.string.appearance_theme_light),
        AppearanceTheme.DARK to stringResource(R.string.appearance_theme_dark),
      ),
      selected = draft.theme,
      onSelect = { onUpdate(draft.copy(theme = it)) },
      modifier = Modifier.fillMaxWidth().testTag("theme_segmented"),
    )
    Spacer(Modifier.height(2.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.appearance_intensity_label),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
        )
        Text(
          text = stringResource(R.string.appearance_intensity_caption),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      SegmentedOptions(
        options = listOf(
          AppearanceIntensity.SOFT to stringResource(R.string.appearance_intensity_soft),
          AppearanceIntensity.VIVID to stringResource(R.string.appearance_intensity_vivid),
        ),
        selected = draft.intensity,
        onSelect = { onUpdate(draft.copy(intensity = it)) },
        modifier = Modifier.width(140.dp).testTag("intensity_segmented"),
        compact = true,
      )
    }
    SectionHint(
      stringResource(
        if (draft.intensity == AppearanceIntensity.VIVID) {
          R.string.appearance_intensity_hint_vivid
        } else {
          R.string.appearance_intensity_hint_soft
        },
      ),
    )
  }
}

@Composable
private fun BackgroundSection(
  draft: WidgetAppearance,
  onUpdate: (WidgetAppearance) -> Unit,
  onCommit: () -> Unit,
) {
  val saturation = WidgetAppearance.saturationFor(draft.intensity)
  val saturationPercent = (saturation.background * 100).roundToInt()
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionHeader(stringResource(R.string.appearance_section_background), "02")
    SectionHint(
      stringResource(
        if (draft.backgroundMode == ColorMode.CUSTOM) {
          R.string.appearance_bg_hint_custom
        } else {
          R.string.appearance_bg_hint_auto
        },
      ),
    )
    SegmentedOptions(
      options = listOf(
        ColorMode.AUTO to stringResource(R.string.appearance_bg_auto),
        ColorMode.CUSTOM to stringResource(R.string.appearance_bg_custom),
      ),
      selected = draft.backgroundMode,
      onSelect = { onUpdate(draft.copy(backgroundMode = it)) },
      modifier = Modifier.fillMaxWidth().testTag("background_segmented"),
    )
    if (draft.backgroundMode == ColorMode.CUSTOM) {
      val rawBg = hslColorInt(
        draft.backgroundHue,
        saturation.background,
        draft.backgroundLightness / 100.0,
      )
      Column(
        modifier = Modifier
          .padding(top = 4.dp)
          .testTag("background_custom_panel"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        GradientSliderRow(
          label = stringResource(R.string.appearance_slider_hue),
          accessibilityLabel = stringResource(R.string.appearance_slider_background_hue),
          value = draft.backgroundHue,
          max = 360,
          readout = stringResource(R.string.appearance_value_degrees, draft.backgroundHue),
          description = stringResource(
            R.string.appearance_slider_description_hue,
            draft.backgroundHue,
          ),
          onValueChange = { onUpdate(draft.copy(backgroundHue = it)) },
          onValueChangeFinished = onCommit,
          track = { GradientTrack(hueBrush(saturationPercent)) },
        )
        GradientSliderRow(
          label = stringResource(R.string.appearance_slider_lightness),
          accessibilityLabel = stringResource(R.string.appearance_slider_background_lightness),
          value = draft.backgroundLightness,
          max = 100,
          readout = stringResource(R.string.appearance_value_percent, draft.backgroundLightness),
          description = stringResource(
            R.string.appearance_slider_description_lightness,
            draft.backgroundLightness,
          ),
          onValueChange = { onUpdate(draft.copy(backgroundLightness = it)) },
          onValueChangeFinished = onCommit,
          track = { GradientTrack(lightnessBrush(draft.backgroundHue, saturationPercent)) },
        )
        GradientSliderRow(
          label = stringResource(R.string.appearance_slider_opacity),
          accessibilityLabel = stringResource(R.string.appearance_slider_background_opacity),
          value = draft.backgroundOpacity,
          max = 100,
          readout = stringResource(R.string.appearance_value_percent, draft.backgroundOpacity),
          description = stringResource(
            R.string.appearance_slider_description_opacity,
            draft.backgroundOpacity,
          ),
          onValueChange = { onUpdate(draft.copy(backgroundOpacity = it)) },
          onValueChangeFinished = onCommit,
          track = { OpacityTrack(rawBg) },
        )
      }
    }
  }
}

@Composable
private fun TextColorSection(
  draft: WidgetAppearance,
  palette: WidgetPalette,
  onUpdate: (WidgetAppearance) -> Unit,
  onCommit: () -> Unit,
) {
  val saturation = WidgetAppearance.saturationFor(draft.intensity)
  val saturationPercent = (saturation.text * 100).roundToInt()
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionHeader(stringResource(R.string.appearance_section_text), "03")
    SectionHint(
      stringResource(
        if (draft.textMode == ColorMode.CUSTOM) {
          R.string.appearance_text_hint_custom
        } else {
          R.string.appearance_text_hint_auto
        },
      ),
    )
    SegmentedOptions(
      options = listOf(
        ColorMode.AUTO to stringResource(R.string.appearance_text_auto),
        ColorMode.CUSTOM to stringResource(R.string.appearance_text_custom),
      ),
      selected = draft.textMode,
      onSelect = { onUpdate(draft.copy(textMode = it)) },
      modifier = Modifier.fillMaxWidth().testTag("text_segmented"),
    )
    if (draft.textMode == ColorMode.CUSTOM) {
      Column(
        modifier = Modifier
          .padding(top = 4.dp)
          .testTag("text_custom_panel"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        GradientSliderRow(
          label = stringResource(R.string.appearance_slider_hue),
          accessibilityLabel = stringResource(R.string.appearance_slider_text_hue),
          value = draft.textHue,
          max = 360,
          readout = stringResource(R.string.appearance_value_degrees, draft.textHue),
          description = stringResource(R.string.appearance_slider_description_hue, draft.textHue),
          onValueChange = { onUpdate(draft.copy(textHue = it)) },
          onValueChangeFinished = onCommit,
          track = { GradientTrack(hueBrush(saturationPercent)) },
        )
        GradientSliderRow(
          label = stringResource(R.string.appearance_slider_lightness),
          accessibilityLabel = stringResource(R.string.appearance_slider_text_lightness),
          value = draft.textLightness,
          max = 100,
          readout = stringResource(R.string.appearance_value_percent, draft.textLightness),
          description = stringResource(
            R.string.appearance_slider_description_lightness,
            draft.textLightness,
          ),
          onValueChange = { onUpdate(draft.copy(textLightness = it)) },
          onValueChangeFinished = onCommit,
          track = { GradientTrack(lightnessBrush(draft.textHue, saturationPercent)) },
        )
        ContrastStatusRow(palette)
        if (palette.contrastLevel != ContrastLevel.GOOD) {
          ContrastGuardPanel(
            palette = palette,
            onUseAutoText = { onUpdate(draft.copy(textMode = ColorMode.AUTO)) },
          )
        }
      }
    }
  }
}

@Composable
private fun AccentSection(
  draft: WidgetAppearance,
  palette: WidgetPalette,
  onUpdate: (WidgetAppearance) -> Unit,
  onCommit: () -> Unit,
) {
  val saturation = WidgetAppearance.saturationFor(draft.intensity)
  val saturationPercent = (saturation.accent * 100).roundToInt()
  val customAccentArgb = hslColorInt(
    draft.accentHue,
    saturation.accent,
    draft.accentLightness / 100.0,
  )
  val customSelected = draft.accentPreset == WidgetAppearance.CUSTOM_ACCENT
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionHeader(stringResource(R.string.appearance_section_accent), "04")
    SectionHint(stringResource(R.string.appearance_accent_hint))
    FlowRow(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("accent_swatches"),
      horizontalArrangement = Arrangement.spacedBy(0.dp),
      verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
      WidgetAppearance.ACCENT_PRESETS.forEachIndexed { index, preset ->
        val swatchColor = Color(preset.argbFor(draft.intensity))
        AccentSwatch(
          selected = draft.accentPreset == index,
          description = stringResource(
            R.string.appearance_accent_preset_description,
            preset.name,
          ),
          onClick = { onUpdate(draft.copy(accentPreset = index)) },
        ) {
          Box(
            modifier = Modifier
              .size(27.dp)
              .clip(CircleShape)
              .background(swatchColor),
          )
        }
      }
      AccentSwatch(
        selected = customSelected,
        description = stringResource(R.string.appearance_accent_custom_description),
        onClick = { onUpdate(draft.copy(accentPreset = WidgetAppearance.CUSTOM_ACCENT)) },
      ) {
        Box(
          modifier = Modifier
            .size(27.dp)
            .clip(CircleShape)
            .background(Color(customAccentArgb)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_sliders),
            contentDescription = null,
            tint = Color(onAccentColorFor(customAccentArgb)),
            modifier = Modifier.size(14.dp),
          )
        }
      }
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (customSelected) {
          stringResource(R.string.appearance_accent_custom)
        } else {
          palette.accentName
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = rgbToHex(palette.accentArgb),
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
    if (customSelected) {
      val isDark = isSystemInDarkTheme()
      Column(
        modifier = Modifier
          .padding(top = 4.dp)
          .testTag("accent_custom_panel"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        GradientSliderRow(
          label = stringResource(R.string.appearance_slider_hue),
          accessibilityLabel = stringResource(R.string.appearance_slider_accent_hue),
          value = draft.accentHue,
          max = 360,
          readout = stringResource(R.string.appearance_value_degrees, draft.accentHue),
          description = stringResource(R.string.appearance_slider_description_hue, draft.accentHue),
          onValueChange = { onUpdate(draft.copy(accentHue = it)) },
          onValueChangeFinished = onCommit,
          track = { GradientTrack(hueBrush(saturationPercent)) },
        )
        GradientSliderRow(
          label = stringResource(R.string.appearance_slider_lightness),
          accessibilityLabel = stringResource(R.string.appearance_slider_accent_lightness),
          value = draft.accentLightness,
          max = 100,
          readout = stringResource(R.string.appearance_value_percent, draft.accentLightness),
          description = stringResource(
            R.string.appearance_slider_description_lightness,
            draft.accentLightness,
          ),
          onValueChange = { onUpdate(draft.copy(accentLightness = it)) },
          onValueChangeFinished = onCommit,
          track = { GradientTrack(lightnessBrush(draft.accentHue, saturationPercent)) },
        )
        if (palette.accentNote) {
          Text(
            text = stringResource(
              R.string.appearance_accent_note,
              formatRatio(palette.accentContrast),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = warnColor(isDark),
          )
        }
      }
    }
  }
}

@Composable
private fun AccentSwatch(
  selected: Boolean,
  description: String,
  onClick: () -> Unit,
  content: @Composable () -> Unit,
) {
  val ringColor = MaterialTheme.colorScheme.onSurface
  Box(
    modifier = Modifier
      .size(48.dp)
      .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier
        .size(36.dp)
        .then(
          if (selected) {
            Modifier.border(2.dp, ringColor, CircleShape)
          } else {
            Modifier
          },
        ),
      contentAlignment = Alignment.Center,
    ) {
      content()
    }
  }
}

@Composable
private fun ContrastStatusRow(palette: WidgetPalette) {
  val isDark = isSystemInDarkTheme()
  val ratioText = formatRatio(palette.textContrast)
  val statusColor = when (palette.contrastLevel) {
    ContrastLevel.GOOD -> goodColor(isDark)
    ContrastLevel.WARN -> warnColor(isDark)
    ContrastLevel.LOW -> badColor(isDark)
  }
  val statusText = when (palette.contrastLevel) {
    ContrastLevel.GOOD -> stringResource(R.string.appearance_text_status_good, ratioText)
    ContrastLevel.WARN -> stringResource(R.string.appearance_text_status_warn, ratioText)
    ContrastLevel.LOW -> stringResource(R.string.appearance_text_status_low, ratioText)
  }
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
      .fillMaxWidth()
      .semantics { liveRegion = LiveRegionMode.Polite },
  ) {
    Box(
      modifier = Modifier
        .size(8.dp)
        .clip(CircleShape)
        .background(statusColor),
    )
    Spacer(Modifier.width(8.dp))
    Text(
      text = statusText,
      style = MaterialTheme.typography.bodySmall,
      color = statusColor,
    )
  }
}

@Composable
private fun ContrastGuardPanel(
  palette: WidgetPalette,
  onUseAutoText: () -> Unit,
) {
  val isDark = isSystemInDarkTheme()
  val isLow = palette.contrastLevel == ContrastLevel.LOW
  val guardColor = if (isLow) badColor(isDark) else warnColor(isDark)
  val ratioText = formatRatio(palette.textContrast)
  val title = stringResource(
    if (isLow) R.string.appearance_guard_very_low_title else R.string.appearance_guard_low_title,
    ratioText,
  )
  val body = stringResource(
    if (isLow) R.string.appearance_guard_very_low_body else R.string.appearance_guard_low_body,
  )
  val shape = RoundedCornerShape(12.dp)
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(shape)
      .background(guardColor.copy(alpha = 0.12f))
      .border(1.dp, guardColor.copy(alpha = 0.45f), shape)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = guardColor,
    )
    Text(
      text = body,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
    )
    TextButton(
      onClick = onUseAutoText,
      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    ) {
      Text(stringResource(R.string.appearance_use_auto_text))
    }
  }
}

@Composable
private fun OptionsFooter(
  entry: AppearanceEntry,
  onReset: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (entry == AppearanceEntry.CONFIG) {
      OutlinedButton(
        onClick = onReset,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(stringResource(R.string.appearance_reset_to_defaults))
      }
    }
    Text(
      text = stringResource(R.string.appearance_footer_offline),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val tipShape = RoundedCornerShape(12.dp)
    Text(
      text = stringResource(R.string.appearance_footer_tip),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier
        .fillMaxWidth()
        .clip(tipShape)
        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), tipShape)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    )
    Spacer(Modifier.height(24.dp))
  }
}

// ---------------------------------------------------------------------------------------------
// Sliders and gradient tracks
// ---------------------------------------------------------------------------------------------

@Composable
private fun GradientSliderRow(
  label: String,
  accessibilityLabel: String,
  value: Int,
  max: Int,
  readout: String,
  description: String,
  onValueChange: (Int) -> Unit,
  onValueChangeFinished: () -> Unit,
  track: @Composable () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(top = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(text = label, style = MaterialTheme.typography.bodyMedium)
      Text(
        text = readout,
        style = MaterialTheme.typography.labelMedium,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Slider(
      value = value.toFloat(),
      onValueChange = { onValueChange(it.roundToInt().coerceIn(0, max)) },
      onValueChangeFinished = onValueChangeFinished,
      valueRange = 0f..max.toFloat(),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 42.dp)
        .semantics {
          contentDescription = accessibilityLabel
          stateDescription = description
        },
      colors = SliderDefaults.colors(
        thumbColor = Color.White,
        activeTrackColor = Color.Transparent,
        inactiveTrackColor = Color.Transparent,
        activeTickColor = Color.Transparent,
        inactiveTickColor = Color.Transparent,
      ),
      thumb = {
        Box(
          modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color.White)
            .border(1.dp, Color.Black.copy(alpha = 0.18f), CircleShape),
        )
      },
      track = { _ -> track() },
    )
  }
}

@Composable
private fun GradientTrack(brush: Brush) {
  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(10.dp)
      .clip(RoundedCornerShape(5.dp)),
  ) {
    drawRect(brush = brush)
  }
}

@Composable
private fun OpacityTrack(rgbArgb: Int) {
  val base = Color(rgbArgb)
  val clear = base.copy(alpha = 0f)
  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(10.dp)
      .clip(RoundedCornerShape(5.dp)),
  ) {
    val cell = 5.dp.toPx()
    drawRect(Color(0xFF1A202C))
    val cols = ceil(size.width / cell).toInt()
    val rows = ceil(size.height / cell).toInt()
    for (row in 0 until rows) {
      for (col in 0 until cols) {
        if ((row + col) % 2 == 0) {
          drawRect(
            color = Color(0xFF2F3748),
            topLeft = Offset(col * cell, row * cell),
            size = Size(cell, cell),
          )
        }
      }
    }
    drawRect(brush = Brush.horizontalGradient(listOf(clear, base)))
  }
}

private fun hueBrush(saturationPercent: Int): Brush {
  val colors = (0..360 step 60).map { hue ->
    Color(hslColorInt(hue, saturationPercent / 100.0, 0.55))
  }
  return Brush.horizontalGradient(colors)
}

private fun lightnessBrush(hue: Int, saturationPercent: Int): Brush {
  val saturation = saturationPercent / 100.0
  return Brush.horizontalGradient(
    listOf(
      Color(hslColorInt(hue, saturation, 0.0)),
      Color(hslColorInt(hue, saturation, 0.5)),
      Color(hslColorInt(hue, saturation, 1.0)),
    ),
  )
}

// ---------------------------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------------------------

private fun formatRatio(ratio: Double): String =
  String.format(Locale.US, "%.1f", ratio) + ":1"

private fun goodColor(isDark: Boolean): Color =
  if (isDark) Color(0xFF8ADFA0) else Color(0xFF1B7F3B)

private fun warnColor(isDark: Boolean): Color =
  if (isDark) Color(0xFFF4C98C) else Color(0xFF9A5B00)

private fun badColor(isDark: Boolean): Color =
  if (isDark) Color(0xFFFFA9A2) else Color(0xFFB3261E)
