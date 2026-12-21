package com.mediawidget.app.appearance

import kotlin.math.min
import kotlin.random.Random

/**
 * Worst-case readability metrics for an appearance, measured with the same palette/contrast
 * resolver as the real widget: primary title text, secondary text (the 22 % background mix used for
 * artist/clock), control glyphs (title ink over the 12 % control background), accent versus the
 * effective background, and the auto-ink play/pause glyph versus the accent.
 */
data class AppearanceReadability(
  val minTitleContrast: Double,
  val minSecondaryContrast: Double,
  val minControlContrast: Double,
  val minAccentContrast: Double,
  val minGlyphContrast: Double,
) {
  /** Worst primary/secondary/control text contrast. */
  val minTextContrast: Double
    get() = minOf(minTitleContrast, minSecondaryContrast, minControlContrast)

  val textPasses: Boolean
    get() = minTextContrast >= AppearancePalette.AA_TEXT_THRESHOLD

  val accentPasses: Boolean
    get() = minAccentContrast >= AppearancePalette.NON_TEXT_THRESHOLD

  val glyphPasses: Boolean
    get() = minGlyphContrast >= AppearancePalette.NON_TEXT_THRESHOLD

  val readable: Boolean
    get() = textPasses && accentPasses && glyphPasses
}

/**
 * Pure-Kotlin "Randomise appearance" roll: generates a fresh complete look that is always a custom
 * background AND a custom accent, then rejects candidates that fail the readability checks and
 * retries with an injectable [Random] so results are deterministic for tests.
 *
 * Readability is validated against the existing palette/contrast resolver over both worst-case
 * backdrops (black and white) composited with the custom background opacity, and again against the
 * actual dark/light card anchors so the app's contrast warning/accent note never appears.
 */
object AppearanceRandomiser {
  const val MAX_CANDIDATE_ATTEMPTS = 80
  const val MAX_FALLBACK_ATTEMPTS = 120
  const val CUSTOM_TEXT_PROBABILITY = 0.45

  val DARK_BACKGROUND_LIGHTNESS = 6..26
  val LIGHT_BACKGROUND_LIGHTNESS = 74..94
  val BACKGROUND_OPACITY = 88..100
  val DARK_TEXT_LIGHTNESS = 84..96
  val LIGHT_TEXT_LIGHTNESS = 4..15
  val DARK_ACCENT_LIGHTNESS = 54..74
  val LIGHT_ACCENT_LIGHTNESS = 26..46

  private val WORST_CASE_BACKDROPS = intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())

  /** Fixed last-resort looks that always use custom background + custom accent and are readable. */
  private val FALLBACK_LOOKS = listOf(
    WidgetAppearance(
      intensity = AppearanceIntensity.SOFT,
      theme = AppearanceTheme.DARK,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 248,
      backgroundLightness = 14,
      backgroundOpacity = 100,
      textMode = ColorMode.AUTO,
      textHue = 220,
      textLightness = 92,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = 252,
      accentLightness = 68,
    ),
    WidgetAppearance(
      intensity = AppearanceIntensity.SOFT,
      theme = AppearanceTheme.LIGHT,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 248,
      backgroundLightness = 88,
      backgroundOpacity = 100,
      textMode = ColorMode.AUTO,
      textHue = 220,
      textLightness = 92,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = 252,
      accentLightness = 34,
    ),
  )

  /**
   * Rolls a new readable appearance that differs from [previous]'s visible signature. Always
   * returns a custom background and custom accent.
   */
  fun randomise(
    previous: WidgetAppearance = WidgetAppearance.DEFAULTS,
    random: Random = Random.Default,
  ): WidgetAppearance = randomise(
    previous = previous,
    random = random,
    candidateAttempts = MAX_CANDIDATE_ATTEMPTS,
    fallbackAttempts = MAX_FALLBACK_ATTEMPTS,
  )

  /** Testable core with configurable retry budgets (0 attempts forces the safe fallback paths). */
  internal fun randomise(
    previous: WidgetAppearance,
    random: Random,
    candidateAttempts: Int,
    fallbackAttempts: Int,
  ): WidgetAppearance {
    val previousSignature = signature(previous)

    repeat(candidateAttempts.coerceAtLeast(0)) {
      val candidate = generateCandidate(random)
      if (signature(candidate) != previousSignature && isAcceptable(candidate)) {
        return candidate
      }
    }

    repeat(fallbackAttempts.coerceAtLeast(0)) {
      val safe = generateSafeCandidate(random)
      if (signature(safe) != previousSignature && isAcceptable(safe)) {
        return safe
      }
    }

    return fallbackLook(previousSignature)
  }

  /**
   * Worst-case readability over resolved System light/dark variants and the black/white backdrops
   * behind a translucent custom background.
   */
  fun readability(appearance: WidgetAppearance): AppearanceReadability {
    val a = appearance.sanitized()
    var minTitle = Double.POSITIVE_INFINITY
    var minSecondary = Double.POSITIVE_INFINITY
    var minControl = Double.POSITIVE_INFINITY
    var minAccent = Double.POSITIVE_INFINITY
    var minGlyph = Double.POSITIVE_INFINITY

    for (theme in resolvedThemes(a.theme)) {
      for (backdrop in WORST_CASE_BACKDROPS) {
        val palette = AppearancePalette.resolveOnBackdrop(a, theme, backdrop)
        minTitle = min(minTitle, palette.textContrast)
        minSecondary = min(
          minSecondary,
          contrastRatio(palette.secondaryArgb, palette.effectiveBgArgb),
        )
        minControl = min(
          minControl,
          contrastRatio(
            palette.titleArgb,
            compositeArgb(palette.titleArgb, 0.12, palette.effectiveBgArgb),
          ),
        )
        minAccent = min(minAccent, palette.accentContrast)
        minGlyph = min(minGlyph, contrastRatio(palette.onAccentArgb, palette.accentArgb))
      }
    }

    return AppearanceReadability(
      minTitleContrast = minTitle,
      minSecondaryContrast = minSecondary,
      minControlContrast = minControl,
      minAccentContrast = minAccent,
      minGlyphContrast = minGlyph,
    )
  }

  /**
   * Visible-look signature: hidden custom values (for example text hue while Text is Auto) do not
   * distinguish two looks, matching the controls the user sees.
   */
  internal fun signature(appearance: WidgetAppearance): String {
    val a = appearance.sanitized()
    return buildString {
      append(a.theme.key).append('|')
      append(a.intensity.key).append('|')
      append(a.backgroundMode.key)
      if (a.backgroundMode == ColorMode.CUSTOM) {
        append('|').append(a.backgroundHue).append('/')
          .append(a.backgroundLightness).append('/').append(a.backgroundOpacity)
      }
      append('|').append(a.textMode.key)
      if (a.textMode == ColorMode.CUSTOM) {
        append('|').append(a.textHue).append('/').append(a.textLightness)
      }
      append('|').append(a.accentPreset)
      if (a.accentPreset == WidgetAppearance.CUSTOM_ACCENT) {
        append('|').append(a.accentHue).append('/').append(a.accentLightness)
      }
    }
  }

  private fun generateCandidate(random: Random): WidgetAppearance {
    val theme = AppearanceTheme.entries[random.nextInt(AppearanceTheme.entries.size)]
    val intensity = AppearanceIntensity.entries[random.nextInt(AppearanceIntensity.entries.size)]

    // Randomise ALWAYS picks a custom background colour and a custom accent colour.
    val backgroundHue = random.nextInt(360)
    val backgroundLightness = if (random.nextBoolean()) {
      random.nextIntIn(DARK_BACKGROUND_LIGHTNESS)
    } else {
      random.nextIntIn(LIGHT_BACKGROUND_LIGHTNESS)
    }
    val backgroundOpacity = random.nextIntIn(BACKGROUND_OPACITY)

    val saturation = WidgetAppearance.saturationFor(intensity)
    val backgroundIsLight = backgroundLightness > 50
    val backgroundLuminance = luminance(
      hslColorInt(backgroundHue, saturation.background, backgroundLightness / 100.0),
    )

    val textMode: ColorMode
    val textHue: Int
    val textLightness: Int
    if (random.nextDouble() < CUSTOM_TEXT_PROBABILITY) {
      textMode = ColorMode.CUSTOM
      textHue = random.nextInt(360)
      textLightness = if (autoTextIsLightForLuminance(backgroundLuminance)) {
        random.nextIntIn(DARK_TEXT_LIGHTNESS)
      } else {
        random.nextIntIn(LIGHT_TEXT_LIGHTNESS)
      }
    } else {
      textMode = ColorMode.AUTO
      textHue = random.nextInt(360)
      textLightness = WidgetAppearance.DEFAULTS.textLightness
    }

    val accentHue = random.nextInt(360)
    val accentLightness = if (backgroundIsLight) {
      random.nextIntIn(LIGHT_ACCENT_LIGHTNESS)
    } else {
      random.nextIntIn(DARK_ACCENT_LIGHTNESS)
    }

    return WidgetAppearance(
      intensity = intensity,
      theme = theme,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = backgroundHue,
      backgroundLightness = backgroundLightness,
      backgroundOpacity = backgroundOpacity,
      textMode = textMode,
      textHue = textHue,
      textLightness = textLightness,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = accentHue,
      accentLightness = accentLightness,
    ).sanitized()
  }

  private fun generateSafeCandidate(random: Random): WidgetAppearance {
    val theme = if (random.nextBoolean()) AppearanceTheme.DARK else AppearanceTheme.LIGHT
    val intensity = AppearanceIntensity.entries[random.nextInt(AppearanceIntensity.entries.size)]
    val backgroundHue = random.nextInt(360)
    val backgroundLightness = if (random.nextBoolean()) {
      random.nextIntIn(DARK_BACKGROUND_LIGHTNESS)
    } else {
      random.nextIntIn(LIGHT_BACKGROUND_LIGHTNESS)
    }
    val backgroundOpacity = random.nextIntIn(BACKGROUND_OPACITY)
    val backgroundIsLight = backgroundLightness > 50
    val accentHue = random.nextInt(360)
    val accentLightness = if (backgroundIsLight) {
      random.nextIntIn(LIGHT_ACCENT_LIGHTNESS)
    } else {
      random.nextIntIn(DARK_ACCENT_LIGHTNESS)
    }
    return WidgetAppearance(
      intensity = intensity,
      theme = theme,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = backgroundHue,
      backgroundLightness = backgroundLightness,
      backgroundOpacity = backgroundOpacity,
      textMode = ColorMode.AUTO,
      textHue = WidgetAppearance.DEFAULTS.textHue,
      textLightness = WidgetAppearance.DEFAULTS.textLightness,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = accentHue,
      accentLightness = accentLightness,
    ).sanitized()
  }

  private fun fallbackLook(previousSignature: String): WidgetAppearance {
    val safe = FALLBACK_LOOKS.filter { signature(it) != previousSignature && isAcceptable(it) }
      .ifEmpty { FALLBACK_LOOKS.filter { isAcceptable(it) } }
      .ifEmpty { FALLBACK_LOOKS }
    return safe.first()
  }

  private fun isAcceptable(appearance: WidgetAppearance): Boolean {
    if (!readability(appearance).readable) return false
    // Also resolve through the normal theme anchors: guarantees the existing contrast warning and
    // accent note can never be triggered for either System light or System dark.
    return palettePasses(appearance, systemDark = true) &&
      palettePasses(appearance, systemDark = false)
  }

  private fun palettePasses(appearance: WidgetAppearance, systemDark: Boolean): Boolean {
    val a = appearance.sanitized()
    val palette = AppearancePalette.resolve(a, systemDark)
    val secondary = contrastRatio(palette.secondaryArgb, palette.effectiveBgArgb)
    val control = contrastRatio(
      palette.titleArgb,
      compositeArgb(palette.titleArgb, 0.12, palette.effectiveBgArgb),
    )
    val glyph = contrastRatio(palette.onAccentArgb, palette.accentArgb)
    val textAndAccentOk = palette.textContrast >= AppearancePalette.AA_TEXT_THRESHOLD &&
      secondary >= AppearancePalette.AA_TEXT_THRESHOLD &&
      control >= AppearancePalette.AA_TEXT_THRESHOLD &&
      palette.accentContrast >= AppearancePalette.NON_TEXT_THRESHOLD &&
      glyph >= AppearancePalette.NON_TEXT_THRESHOLD
    if (!textAndAccentOk) return false
    if (a.textMode == ColorMode.CUSTOM && palette.contrastLevel != ContrastLevel.GOOD) return false
    if (a.accentPreset == WidgetAppearance.CUSTOM_ACCENT && palette.accentNote) return false
    return true
  }

  private fun resolvedThemes(theme: AppearanceTheme): List<AppearanceTheme> = when (theme) {
    AppearanceTheme.SYSTEM -> listOf(AppearanceTheme.DARK, AppearanceTheme.LIGHT)
    AppearanceTheme.LIGHT -> listOf(AppearanceTheme.LIGHT)
    AppearanceTheme.DARK -> listOf(AppearanceTheme.DARK)
  }

  private fun Random.nextIntIn(range: IntRange): Int = nextInt(range.first, range.last + 1)
}
