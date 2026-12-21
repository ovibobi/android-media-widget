package com.mediawidget.app.appearance

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Contrast guard state for custom text. */
enum class ContrastLevel { GOOD, WARN, LOW }

/** Resolved colors for one widget render. Every value is a pure function of appearance + theme. */
data class WidgetPalette(
  val intensity: AppearanceIntensity,
  val resolvedTheme: AppearanceTheme,
  /** Card fill including background opacity in the alpha channel. */
  val cardArgb: Int,
  /** Raw opaque background color (before opacity is applied). */
  val rawBgArgb: Int,
  /** Opaque effective background used for auto text and contrast math. */
  val effectiveBgArgb: Int,
  val titleArgb: Int,
  val secondaryArgb: Int,
  val controlBgArgb: Int,
  val trackArgb: Int,
  val accentArgb: Int,
  val onAccentArgb: Int,
  val artPlaceholderArgb: Int,
  val autoTextIsLight: Boolean,
  val textContrast: Double,
  val accentContrast: Double,
  val contrastLevel: ContrastLevel,
  val accentNote: Boolean,
  val accentName: String,
)

/**
 * Pure Kotlin palette engine (no android.graphics calls) so every rule is testable on the JVM.
 */
object AppearancePalette {
  const val AUTO_TEXT_LUMINANCE_THRESHOLD = 0.19
  const val AA_TEXT_THRESHOLD = 4.5
  const val NON_TEXT_THRESHOLD = 3.0

  const val DARK_CARD_ARGB = 0xFF14141B.toInt()
  const val LIGHT_CARD_ARGB = 0xFFF4F4F8.toInt()
  const val AUTO_LIGHT_TEXT_ARGB = 0xFFF5F5FA.toInt()
  const val AUTO_DARK_TEXT_ARGB = 0xFF16161D.toInt()
  const val INK_ARGB = 0xFF14141B.toInt()
  const val WHITE_ARGB = 0xFFFFFFFF.toInt()

  fun resolve(appearance: WidgetAppearance, systemDark: Boolean): WidgetPalette {
    val a = appearance.sanitized()
    val themeResolved = when (a.theme) {
      AppearanceTheme.SYSTEM -> if (systemDark) AppearanceTheme.DARK else AppearanceTheme.LIGHT
      AppearanceTheme.LIGHT -> AppearanceTheme.LIGHT
      AppearanceTheme.DARK -> AppearanceTheme.DARK
    }
    val baseCard = if (themeResolved == AppearanceTheme.DARK) DARK_CARD_ARGB else LIGHT_CARD_ARGB
    return resolveResolved(a, themeResolved, baseCard)
  }

  /**
   * Resolves the same palette as [resolve] for a specific already-resolved theme while using
   * [backdropArgb] as the surface behind a translucent custom background. This is the worst-case
   * readability hook used by the randomiser: custom backgrounds are checked composited over black
   * and white backdrops as well as the normal dark/light card anchors.
   */
  internal fun resolveOnBackdrop(
    appearance: WidgetAppearance,
    resolvedTheme: AppearanceTheme,
    backdropArgb: Int,
  ): WidgetPalette {
    val a = appearance.sanitized()
    val theme = if (resolvedTheme == AppearanceTheme.SYSTEM) AppearanceTheme.DARK else resolvedTheme
    return resolveResolved(a, theme, backdropArgb)
  }

  private fun resolveResolved(
    a: WidgetAppearance,
    themeResolved: AppearanceTheme,
    backdropArgb: Int,
  ): WidgetPalette {
    val baseCard = if (themeResolved == AppearanceTheme.DARK) DARK_CARD_ARGB else LIGHT_CARD_ARGB
    val intensity = a.intensity
    val saturation = WidgetAppearance.saturationFor(intensity)

    val rawBgArgb: Int
    val bgAlphaFraction: Double
    if (a.backgroundMode == ColorMode.CUSTOM) {
      rawBgArgb = hslColorInt(a.backgroundHue, saturation.background, a.backgroundLightness / 100.0)
      bgAlphaFraction = (a.backgroundOpacity / 100.0).coerceIn(0.0, 1.0)
    } else {
      rawBgArgb = baseCard
      bgAlphaFraction = 1.0
    }

    val cardArgb = if (a.backgroundMode == ColorMode.CUSTOM) {
      withAlphaFraction(rawBgArgb, a.backgroundOpacity / 100.0)
    } else {
      rawBgArgb
    }
    val effectiveBgArgb = compositeArgb(rawBgArgb, bgAlphaFraction, backdropArgb)
    val effectiveLum = luminance(effectiveBgArgb)
    val autoTextIsLight = autoTextIsLightForLuminance(effectiveLum)
    val autoPrimary = if (autoTextIsLight) AUTO_LIGHT_TEXT_ARGB else AUTO_DARK_TEXT_ARGB

    val titleArgb = if (a.textMode == ColorMode.CUSTOM) {
      hslColorInt(a.textHue, saturation.text, a.textLightness / 100.0)
    } else {
      autoPrimary
    }
    val secondaryArgb = mixArgb(titleArgb, effectiveBgArgb, 0.22)

    val accentArgb: Int
    val accentName: String
    if (a.accentPreset in 0 until WidgetAppearance.PRESET_COUNT) {
      val preset = WidgetAppearance.ACCENT_PRESETS[a.accentPreset]
      accentArgb = preset.argbFor(intensity)
      accentName = preset.name
    } else {
      accentArgb = hslColorInt(a.accentHue, saturation.accent, a.accentLightness / 100.0)
      accentName = "Custom"
    }
    val onAccentArgb = onAccentColorFor(accentArgb)
    val textContrast = contrastRatio(titleArgb, effectiveBgArgb)
    val accentContrast = contrastRatio(accentArgb, effectiveBgArgb)
    val contrastLevel = if (a.textMode == ColorMode.CUSTOM) {
      contrastLevelFor(textContrast)
    } else {
      ContrastLevel.GOOD
    }

    return WidgetPalette(
      intensity = intensity,
      resolvedTheme = themeResolved,
      cardArgb = cardArgb,
      rawBgArgb = rawBgArgb,
      effectiveBgArgb = effectiveBgArgb,
      titleArgb = titleArgb,
      secondaryArgb = secondaryArgb,
      controlBgArgb = withAlphaFraction(titleArgb, 0.12),
      trackArgb = withAlphaFraction(titleArgb, 0.16),
      accentArgb = accentArgb,
      onAccentArgb = onAccentArgb,
      artPlaceholderArgb = mixArgb(effectiveBgArgb, titleArgb, 0.10),
      autoTextIsLight = autoTextIsLight,
      textContrast = textContrast,
      accentContrast = accentContrast,
      contrastLevel = contrastLevel,
      accentNote = a.accentPreset == WidgetAppearance.CUSTOM_ACCENT &&
        accentContrast < NON_TEXT_THRESHOLD,
      accentName = accentName,
    )
  }

  /**
   * Resolves the palette for a specific widget id from the app-default + per-widget [state]:
   * uses that widget's own entry when present, else the app default.
   */
  fun resolveForWidget(
    state: AppearanceState,
    appWidgetId: Int,
    systemDark: Boolean,
  ): WidgetPalette = resolve(state.appearanceFor(appWidgetId), systemDark)
}

// ---------------------------------------------------------------------------------------------
// Pure color helpers (also exposed internally for unit tests and the gradient slider tracks).
// All ARGB ints are 0xAARRGGBB.
// ---------------------------------------------------------------------------------------------

internal fun hslToRgb(hue: Double, saturation: Double, lightness: Double): IntArray {
  val h = ((hue % 360.0) + 360.0) % 360.0
  val s = saturation.coerceIn(0.0, 1.0)
  val l = lightness.coerceIn(0.0, 1.0)
  val c = (1.0 - abs(2.0 * l - 1.0)) * s
  val hp = h / 60.0
  val x = c * (1.0 - abs((hp % 2.0) - 1.0))
  var r1 = 0.0
  var g1 = 0.0
  var b1 = 0.0
  when {
    hp < 1.0 -> {
      r1 = c
      g1 = x
    }
    hp < 2.0 -> {
      r1 = x
      g1 = c
    }
    hp < 3.0 -> {
      g1 = c
      b1 = x
    }
    hp < 4.0 -> {
      g1 = x
      b1 = c
    }
    hp < 5.0 -> {
      r1 = x
      b1 = c
    }
    else -> {
      r1 = c
      b1 = x
    }
  }
  val m = l - c / 2.0
  return intArrayOf(
    ((r1 + m) * 255.0).roundToInt().coerceIn(0, 255),
    ((g1 + m) * 255.0).roundToInt().coerceIn(0, 255),
    ((b1 + m) * 255.0).roundToInt().coerceIn(0, 255),
  )
}

/** Converts HSL (hue degrees, saturation 0..1, lightness 0..1) to an opaque ARGB color. */
internal fun hslColorInt(hue: Int, saturation: Double, lightness: Double): Int {
  val rgb = hslToRgb(hue.toDouble(), saturation, lightness)
  return argbOf(rgb[0], rgb[1], rgb[2])
}

internal fun argbOf(r: Int, g: Int, b: Int, alpha: Int = 255): Int =
  (alpha.coerceIn(0, 255) shl 24) or
    (r.coerceIn(0, 255) shl 16) or
    (g.coerceIn(0, 255) shl 8) or
    b.coerceIn(0, 255)

internal fun redOf(argb: Int): Int = (argb shr 16) and 0xFF
internal fun greenOf(argb: Int): Int = (argb shr 8) and 0xFF
internal fun blueOf(argb: Int): Int = argb and 0xFF
internal fun alphaOf(argb: Int): Int = (argb ushr 24) and 0xFF

internal fun withAlphaFraction(argb: Int, alphaFraction: Double): Int {
  val alpha = (alphaFraction.coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
  return (argb and 0x00FFFFFF) or (alpha shl 24)
}

/** Linear sRGB mix: t = weight of [b] (0 = all a, 1 = all b). Result is opaque. */
internal fun mixArgb(a: Int, b: Int, t: Double): Int {
  val weight = t.coerceIn(0.0, 1.0)
  val inv = 1.0 - weight
  return argbOf(
    (redOf(a) * inv + redOf(b) * weight).roundToInt(),
    (greenOf(a) * inv + greenOf(b) * weight).roundToInt(),
    (blueOf(a) * inv + blueOf(b) * weight).roundToInt(),
  )
}

/** Alpha-composites [fg] over opaque [bg] in sRGB channel space. Result is opaque. */
internal fun compositeArgb(fg: Int, alphaFraction: Double, bg: Int): Int {
  val a = alphaFraction.coerceIn(0.0, 1.0)
  return argbOf(
    (redOf(fg) * a + redOf(bg) * (1.0 - a)).roundToInt(),
    (greenOf(fg) * a + greenOf(bg) * (1.0 - a)).roundToInt(),
    (blueOf(fg) * a + blueOf(bg) * (1.0 - a)).roundToInt(),
  )
}

private fun linearChannel(channel: Int): Double {
  val c = channel / 255.0
  return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

/** WCAG 2.1 relative luminance of an ARGB color (alpha ignored). */
internal fun luminance(argb: Int): Double =
  0.2126 * linearChannel(redOf(argb)) +
    0.7152 * linearChannel(greenOf(argb)) +
    0.0722 * linearChannel(blueOf(argb))

/** WCAG contrast ratio between two opaque colors. */
internal fun contrastRatio(a: Int, b: Int): Double {
  val la = luminance(a)
  val lb = luminance(b)
  return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

internal fun autoTextIsLightForLuminance(luminance: Double): Boolean =
  luminance < AppearancePalette.AUTO_TEXT_LUMINANCE_THRESHOLD

internal fun contrastLevelFor(contrast: Double): ContrastLevel = when {
  contrast >= AppearancePalette.AA_TEXT_THRESHOLD -> ContrastLevel.GOOD
  contrast >= AppearancePalette.NON_TEXT_THRESHOLD -> ContrastLevel.WARN
  else -> ContrastLevel.LOW
}

/** Auto-ink for glyphs drawn on the accent circle: white while white contrast >= 3:1, else dark. */
internal fun onAccentColorFor(accentArgb: Int): Int =
  if (contrastRatio(accentArgb, AppearancePalette.WHITE_ARGB) >= AppearancePalette.NON_TEXT_THRESHOLD) {
    AppearancePalette.WHITE_ARGB
  } else {
    AppearancePalette.INK_ARGB
  }

/**
 * Forces an ARGB color opaque for use with `ImageView.setColorFilter(int)`.
 *
 * `ImageView.setColorFilter(int)` applies `PorterDuffColorFilter(color, SRC_ATOP)`: the filter
 * color's alpha is the source alpha, so an alpha-0 filter leaves the white shape/vector destination
 * unchanged (still white). Tint colors passed to `setColorFilter` must therefore always be opaque;
 * shape transparency is applied separately with `ImageView.setImageAlpha`.
 */
internal fun opaqueTintColor(argb: Int): Int = argb or 0xFF000000.toInt()

internal fun presetArgb(index: Int, intensity: AppearanceIntensity): Int =
  WidgetAppearance.ACCENT_PRESETS[index.coerceIn(0, WidgetAppearance.PRESET_COUNT - 1)]
    .argbFor(intensity)

internal fun accentPresetName(index: Int): String =
  if (index in 0 until WidgetAppearance.PRESET_COUNT) {
    WidgetAppearance.ACCENT_PRESETS[index].name
  } else {
    "Custom"
  }

internal fun rgbToHex(argb: Int): String =
  "#%02X%02X%02X".format(redOf(argb), greenOf(argb), blueOf(argb))
