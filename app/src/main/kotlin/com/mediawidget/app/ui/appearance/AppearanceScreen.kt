@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.mediawidget.app.ui.appearance

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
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
import com.mediawidget.app.appearance.AppearanceRandomiser
import com.mediawidget.app.appearance.AppearanceTheme
import com.mediawidget.app.appearance.ColorMode
import com.mediawidget.app.appearance.ContrastLevel
import com.mediawidget.app.appearance.WidgetAppearance
import com.mediawidget.app.appearance.WidgetPalette
import com.mediawidget.app.appearance.hslColorInt
import com.mediawidget.app.appearance.rgbToHex
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.media.NowPlayingState
import com.mediawidget.app.media.formatClockTime
import com.mediawidget.app.media.progressFraction
import com.mediawidget.app.ui.widget.MediaWidgetCard
import com.mediawidget.app.ui.widget.WidgetCardContent
import com.mediawidget.app.ui.widget.WidgetCardStrings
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
  val artwork: ImageBitmap?,
  val appBadge: ImageBitmap?,
  val sampleArt: Boolean,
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
 * Shared Appearance screen for the app default ([AppearanceEntry.IN_APP]) and per-widget config
 * ([AppearanceEntry.CONFIG]).
 *
 * Layout: compact app bar, fixed/sticky live 4x1 widget preview under it, and a scrollable options
 * column (Theme + inline Color intensity -> Background -> Text color -> Accent color). No verbose
 * helper paragraphs/banners/footers; custom sliders only exist while their Custom option is active.
 *
 * - [AppearanceEntry.IN_APP]: edits auto-save the app default via [onChanged]; Reset restores app
 *   defaults via [onReset]. Existing placed widgets are not repainted (the caller preserves them).
 * - [AppearanceEntry.CONFIG]: draft-until-Done; "Use app default" copies [appDefault] into the draft;
 *   [onDone] saves this widget's own appearance, [onCancel] discards (and cancels placement).
 */
@Composable
fun AppearanceScreen(
  initial: WidgetAppearance,
  entry: AppearanceEntry,
  appDefault: WidgetAppearance = WidgetAppearance.DEFAULTS,
  onChanged: (WidgetAppearance) -> Unit = {},
  onReset: () -> Unit = {},
  onDone: (WidgetAppearance) -> Unit = {},
  onCancel: () -> Unit = {},
  onBack: () -> Unit = {},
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
  val context = LocalContext.current
  val systemThemeLabel = stringResource(R.string.appearance_theme_system)
  val lightThemeLabel = stringResource(R.string.appearance_theme_light)
  val darkThemeLabel = stringResource(R.string.appearance_theme_dark)
  val softIntensityLabel = stringResource(R.string.appearance_intensity_soft)
  val vividIntensityLabel = stringResource(R.string.appearance_intensity_vivid)
  val customAccentLabel = stringResource(R.string.appearance_accent_custom_description)
  val randomiseAppearance: () -> Unit = {
    val rolled = AppearanceRandomiser.randomise(draft)
    update(rolled)
    val themeLabel = when (rolled.theme) {
      AppearanceTheme.SYSTEM -> systemThemeLabel
      AppearanceTheme.LIGHT -> lightThemeLabel
      AppearanceTheme.DARK -> darkThemeLabel
    }
    val intensityLabel = if (rolled.intensity == AppearanceIntensity.VIVID) {
      vividIntensityLabel
    } else {
      softIntensityLabel
    }
    Toast.makeText(
      context,
      context.getString(
        R.string.appearance_randomise_toast,
        themeLabel,
        intensityLabel,
        customAccentLabel,
      ),
      Toast.LENGTH_SHORT,
    ).show()
  }
  val resetToDefaults: () -> Unit = {
    draft = WidgetAppearance.DEFAULTS
    if (entry == AppearanceEntry.IN_APP) {
      onReset()
    }
  }
  val useAppDefault: () -> Unit = {
    draft = appDefault.sanitized()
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
        title = {
          Text(
            text = stringResource(
              if (entry == AppearanceEntry.CONFIG) {
                R.string.appearance_config_title
              } else {
                R.string.appearance_title
              },
            ),
            style = if (entry == AppearanceEntry.CONFIG) {
              MaterialTheme.typography.titleMedium
            } else {
              MaterialTheme.typography.titleLarge
            },
            fontWeight = if (entry == AppearanceEntry.CONFIG) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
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
            TextButton(
              onClick = useAppDefault,
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
              modifier = Modifier.testTag("use_app_default_button"),
            ) {
              Text(
                text = stringResource(R.string.appearance_use_app_default),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
              )
            }
            TextButton(
              onClick = { onDone(draft.sanitized()) },
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
              modifier = Modifier.testTag("config_done_button"),
            ) {
              Text(
                text = stringResource(R.string.appearance_done),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
              )
            }
          } else {
            TextButton(
              onClick = resetToDefaults,
              modifier = Modifier.testTag("appearance_reset_button"),
            ) {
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
      WidgetPreviewHeader(palette = palette, media = media, entry = entry)
      RandomiseAppearanceButton(onClick = randomiseAppearance)
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
      // SCROLLABLE compact options column (remaining height only).
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp),
      ) {
        ThemeSection(draft = draft, onUpdate = update)
        SectionDivider()
        BackgroundSection(draft = draft, onUpdate = update)
        SectionDivider()
        TextColorSection(draft = draft, palette = palette, onUpdate = update)
        SectionDivider()
        AccentSection(draft = draft, palette = palette, onUpdate = update)
        Spacer(Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun RandomiseAppearanceButton(onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp),
  ) {
    FilledTonalButton(
      onClick = onClick,
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 44.dp)
        .testTag("appearance_randomise_button"),
      contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
      shape = RoundedCornerShape(12.dp),
    ) {
      Icon(
        painter = painterResource(R.drawable.ic_shuffle),
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(Modifier.width(8.dp))
      Text(
        text = stringResource(R.string.appearance_randomise),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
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
        appBadge = state.appBadge?.asImageBitmap(),
        sampleArt = false,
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
        appBadge = null,
        sampleArt = true,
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
  media: PreviewMedia,
  entry: AppearanceEntry,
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
      Text(
        text = stringResource(R.string.appearance_preview).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = stringResource(
          if (entry == AppearanceEntry.CONFIG) {
            R.string.appearance_preview_meta_widget
          } else {
            R.string.appearance_preview_meta_default
          },
        ),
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
        .padding(horizontal = 10.dp, vertical = 12.dp),
    ) {
      MediaWidgetCard(
        palette = palette,
        content = WidgetCardContent.NowPlaying(
          title = media.title,
          artist = media.artist,
          elapsed = media.elapsed,
          total = media.total,
          progress = media.progress,
          isPlaying = media.isPlaying,
          artwork = media.artwork,
          appBadge = media.appBadge,
          showSampleArt = media.sampleArt,
          showSampleBadge = media.sampleArt,
        ),
        strings = WidgetCardStrings(previewDescription = previewDescription),
        tag = "appearance_preview",
      )
    }
  }
}

// ---------------------------------------------------------------------------------------------
// Compact sections
// ---------------------------------------------------------------------------------------------

@Composable
private fun SectionTitle(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.Bold,
  )
}

@Composable
private fun SectionDivider() {
  HorizontalDivider(
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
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
  // Owner selector reference / latest mock: rounded dark-navy track, near-black selected pill with
  // bold white label and muted grey labels. Light theme uses the equivalent Material tokens
  // (surfaceVariant track, surface pill, onSurface selected text, onSurfaceVariant muted labels).
  val dark = isSystemInDarkTheme()
  val trackColor = if (dark) Color(0xFF242B3A) else MaterialTheme.colorScheme.surfaceVariant
  val pillColor = if (dark) Color(0xFF0D1017) else MaterialTheme.colorScheme.surface
  val selectedText = if (dark) Color.White else MaterialTheme.colorScheme.onSurface
  val unselectedText = if (dark) Color(0xFFAAB2C4) else MaterialTheme.colorScheme.onSurfaceVariant
  val trackShape = RoundedCornerShape(10.dp)
  val pillShape = RoundedCornerShape(7.dp)
  Row(
    modifier = modifier
      .clip(trackShape)
      .background(trackColor)
      .selectableGroup()
      .padding(if (compact) 2.dp else 3.dp),
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    options.forEach { (value, label) ->
      val isSelected = value == selected
      Box(
        modifier = Modifier
          .weight(1f)
          .clip(pillShape)
          .background(if (isSelected) pillColor else Color.Transparent)
          .selectable(
            selected = isSelected,
            onClick = { onSelect(value) },
            role = Role.RadioButton,
          )
          .semantics { contentDescription = label }
          .padding(
            horizontal = if (compact) 8.dp else 4.dp,
            vertical = if (compact) 6.dp else 8.dp,
          ),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = label,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          fontSize = if (compact) 11.5.sp else 12.sp,
          lineHeight = if (compact) 14.sp else 15.sp,
          fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
          color = if (isSelected) selectedText else unselectedText,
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
  Column(
    modifier = Modifier.padding(vertical = 13.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    SectionTitle(stringResource(R.string.appearance_section_theme))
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
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(top = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(R.string.appearance_intensity_label),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.weight(1f),
      )
      SegmentedOptions(
        options = listOf(
          AppearanceIntensity.SOFT to stringResource(R.string.appearance_intensity_soft),
          AppearanceIntensity.VIVID to stringResource(R.string.appearance_intensity_vivid),
        ),
        selected = draft.intensity,
        onSelect = { onUpdate(draft.copy(intensity = it)) },
        modifier = Modifier.width(150.dp).testTag("intensity_segmented"),
        compact = true,
      )
    }
  }
}

@Composable
private fun BackgroundSection(
  draft: WidgetAppearance,
  onUpdate: (WidgetAppearance) -> Unit,
) {
  val saturation = WidgetAppearance.saturationFor(draft.intensity)
  val saturationPercent = (saturation.background * 100).roundToInt()
  Column(
    modifier = Modifier.padding(vertical = 13.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    SectionTitle(stringResource(R.string.appearance_section_background))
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
          .padding(top = 3.dp)
          .testTag("background_custom_panel"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        GradientSliderRow(
          label = stringResource(R.string.appearance_slider_hue),
          accessibilityLabel = stringResource(R.string.appearance_slider_background_hue),
          value = draft.backgroundHue,
          max = 360,
          readout = stringResource(R.string.appearance_value_degrees, draft.backgroundHue),
          description = stringResource(R.string.appearance_slider_description_hue, draft.backgroundHue),
          onValueChange = { onUpdate(draft.copy(backgroundHue = it)) },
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
) {
  val saturation = WidgetAppearance.saturationFor(draft.intensity)
  val saturationPercent = (saturation.text * 100).roundToInt()
  Column(
    modifier = Modifier.padding(vertical = 13.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    SectionTitle(stringResource(R.string.appearance_section_text))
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
          .padding(top = 3.dp)
          .testTag("text_custom_panel"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        GradientSliderRow(
          label = stringResource(R.string.appearance_slider_hue),
          accessibilityLabel = stringResource(R.string.appearance_slider_text_hue),
          value = draft.textHue,
          max = 360,
          readout = stringResource(R.string.appearance_value_degrees, draft.textHue),
          description = stringResource(R.string.appearance_slider_description_hue, draft.textHue),
          onValueChange = { onUpdate(draft.copy(textHue = it)) },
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
          track = { GradientTrack(lightnessBrush(draft.textHue, saturationPercent)) },
        )
        // Compact warning only when below the 4.5:1 threshold; no verbose "passes AA" helper.
        if (palette.contrastLevel != ContrastLevel.GOOD) {
          ContrastWarningRow(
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
) {
  val saturation = WidgetAppearance.saturationFor(draft.intensity)
  val saturationPercent = (saturation.accent * 100).roundToInt()
  val customSelected = draft.accentPreset == WidgetAppearance.CUSTOM_ACCENT
  Column(
    modifier = Modifier.padding(vertical = 13.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    SectionTitle(stringResource(R.string.appearance_section_accent))
    FlowRow(
      modifier = Modifier
        .fillMaxWidth()
        .testTag("accent_swatches")
        .selectableGroup(),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
      WidgetAppearance.ACCENT_PRESETS.forEachIndexed { index, preset ->
        AccentSwatch(
          selected = draft.accentPreset == index,
          description = stringResource(R.string.appearance_accent_preset_description, preset.name),
          onClick = { onUpdate(draft.copy(accentPreset = index)) },
        ) {
          Box(
            modifier = Modifier
              .size(26.dp)
              .clip(CircleShape)
              .background(Color(preset.argbFor(draft.intensity))),
          )
        }
      }
      AccentCustomPill(
        selected = customSelected,
        description = stringResource(R.string.appearance_accent_custom_description),
        onClick = { onUpdate(draft.copy(accentPreset = WidgetAppearance.CUSTOM_ACCENT)) },
      )
    }
    if (customSelected) {
      Column(
        modifier = Modifier
          .padding(top = 3.dp)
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
          track = { GradientTrack(lightnessBrush(draft.accentHue, saturationPercent)) },
        )
        if (palette.accentNote) {
          Text(
            text = stringResource(
              R.string.appearance_accent_note,
              formatRatio(palette.accentContrast),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = warnColor(isSystemInDarkTheme()),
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
      .size(40.dp)
      .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier
        .size(34.dp)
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
private fun AccentCustomPill(
  selected: Boolean,
  description: String,
  onClick: () -> Unit,
) {
  val pillShape = RoundedCornerShape(50)
  val borderColor = if (selected) {
    MaterialTheme.colorScheme.onSurface
  } else {
    MaterialTheme.colorScheme.outlineVariant
  }
  Box(
    modifier = Modifier
      .height(40.dp)
      .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier
        .height(30.dp)
        .clip(pillShape)
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
        .border(if (selected) 2.dp else 1.dp, borderColor, pillShape)
        .padding(horizontal = 11.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = stringResource(R.string.appearance_accent_custom),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        color = if (selected) {
          MaterialTheme.colorScheme.onSurface
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun ContrastWarningRow(
  palette: WidgetPalette,
  onUseAutoText: () -> Unit,
) {
  val isDark = isSystemInDarkTheme()
  val isLow = palette.contrastLevel == ContrastLevel.LOW
  val color = if (isLow) badColor(isDark) else warnColor(isDark)
  val ratioText = formatRatio(palette.textContrast)
  val title = stringResource(
    if (isLow) R.string.appearance_guard_very_low_title else R.string.appearance_guard_low_title,
    ratioText,
  )
  val shape = RoundedCornerShape(10.dp)
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("contrast_guard")
      .clip(shape)
      .background(color.copy(alpha = 0.14f))
      .border(1.dp, color.copy(alpha = 0.45f), shape)
      .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
      .semantics { liveRegion = LiveRegionMode.Polite },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.bodySmall,
      fontWeight = FontWeight.SemiBold,
      color = color,
      modifier = Modifier.weight(1f),
    )
    TextButton(
      onClick = onUseAutoText,
      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    ) {
      Text(
        text = stringResource(R.string.appearance_use_auto_text),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

// ---------------------------------------------------------------------------------------------
// Compact sliders and gradient tracks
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
  track: @Composable () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = readout,
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
    Slider(
      value = value.toFloat(),
      onValueChange = { onValueChange(it.roundToInt().coerceIn(0, max)) },
      valueRange = 0f..max.toFloat(),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 36.dp)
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
            .size(18.dp)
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
      .height(8.dp)
      .clip(RoundedCornerShape(4.dp)),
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
      .height(8.dp)
      .clip(RoundedCornerShape(4.dp)),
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

private fun warnColor(isDark: Boolean): Color =
  if (isDark) Color(0xFFF4C98C) else Color(0xFF9A5B00)

private fun badColor(isDark: Boolean): Color =
  if (isDark) Color(0xFFFFA9A2) else Color(0xFFB3261E)
