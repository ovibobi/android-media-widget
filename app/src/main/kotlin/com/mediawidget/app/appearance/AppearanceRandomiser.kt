package com.mediawidget.app.appearance

import kotlin.math.min
import kotlin.random.Random

/**
 * Worst-case readability metrics for an appearance, measured with the same palette/contrast
 * resolver as the real widget over resolved System themes and black/white backdrop composites:
 * primary title text, secondary text (the 22 % background mix used for artist/clock), control
 * glyphs (title ink over the 12 % control background), accent versus the effective background, and
 * the auto-ink play/pause glyph versus the accent.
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

  /** True when every text role clears the randomise floor (2:1). */
  val textMeetsFloor: Boolean
    get() = minTextContrast >= AppearanceRandomiser.TEXT_CONTRAST_FLOOR

  val glyphPasses: Boolean
    get() = minGlyphContrast >= AppearancePalette.NON_TEXT_THRESHOLD
}

/**
 * Pure-Kotlin "Randomise appearance" roll:
 *
 * - Theme (System/Light/Dark) and Color intensity (Soft/Vivid) are uniform.
 * - Background is always Custom with uniform hue 0..359 and lightness 0..100; opacity deliberately
 *   stays in the readable 88..100 % range. Background contrast never rejects or rerolls a look.
 * - Accent is always Custom with uniform hue 0..359 and lightness 0..100; no polarity forcing and
 *   no contrast rejection (the play/pause glyph still picks readable auto-ink automatically).
 * - Text is always Custom. Random full-range text hue/lightness draws are retried (only the text
 *   colour changes) until title, secondary and control text all reach the 2:1 floor across
 *   worst-case black/white backdrop composites at the chosen opacity and the normal card anchors.
 *   Exhausted retries fall back to a readable fixed near-white/near-black Custom text colour.
 *
 * The old strict >=4.5 text / >=3 accent / no-warning rejection is intentionally gone: randomised
 * looks may show the normal manual contrast hint or accent note. An injectable/seeded [Random]
 * keeps results deterministic for tests, and the visible signature avoids immediate repeats.
 */
object AppearanceRandomiser {
  const val TEXT_CONTRAST_FLOOR = 2.0
  const val MAX_TEXT_ATTEMPTS = 50
  const val MAX_LOOK_ATTEMPTS = 20

  /** Full slider/domain ranges; background opacity stays in the readable 88..100 % range. */
  val HUE_RANGE = 0..359
  val LIGHTNESS_RANGE = 0..100
  val OPACITY_RANGE = 88..100

  private val WORST_CASE_BACKDROPS = intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())
  private val FALLBACK_TEXT_TONES = listOf(220 to 96, 220 to 4)

  /** Fixed last-resort looks that use custom background, custom accent and readable custom text. */
  private val FALLBACK_LOOKS = listOf(
    WidgetAppearance(
      intensity = AppearanceIntensity.SOFT,
      theme = AppearanceTheme.DARK,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 248,
      backgroundLightness = 14,
      backgroundOpacity = 100,
      textMode = ColorMode.CUSTOM,
      textHue = 220,
      textLightness = 96,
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
      textMode = ColorMode.CUSTOM,
      textHue = 220,
      textLightness = 4,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = 252,
      accentLightness = 34,
    ),
  )

  /**
   * Rolls a new appearance that differs from [previous]'s visible signature. Always returns a
   * Custom background, Custom accent and Custom text (retried until the 2:1 text floor).
   */
  fun randomise(
    previous: WidgetAppearance = WidgetAppearance.DEFAULTS,
    random: Random = Random.Default,
  ): WidgetAppearance = randomise(
    previous = previous,
    random = random,
    textAttempts = MAX_TEXT_ATTEMPTS,
    lookAttempts = MAX_LOOK_ATTEMPTS,
  )

  /**
   * Testable core: [textAttempts] random text draws before the fixed readable text fallback;
   * [lookAttempts] base looks available only for avoiding an immediate identical signature.
   */
  internal fun randomise(
    previous: WidgetAppearance,
    random: Random,
    textAttempts: Int = MAX_TEXT_ATTEMPTS,
    lookAttempts: Int = MAX_LOOK_ATTEMPTS,
  ): WidgetAppearance {
    val previousSignature = signature(previous)
    repeat(lookAttempts.coerceAtLeast(0)) {
      val base = generateBase(random)
      val rolled = applyReadableText(base, textAttempts) {
        random.nextIntIn(HUE_RANGE) to random.nextIntIn(LIGHTNESS_RANGE)
      }
      if (signature(rolled) != previousSignature) return rolled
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
   * Visible-look signature: hidden custom values do not distinguish two looks, matching the
   * controls the user sees.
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

  /**
   * Raw base roll: theme, intensity, Custom background (full hue/lightness, opacity 88..100) and
   * Custom accent (full hue/lightness). No readability filtering happens here; text placeholder
   * values are replaced by [applyReadableText].
   */
  internal fun generateBase(random: Random): WidgetAppearance {
    val theme = AppearanceTheme.entries[random.nextInt(AppearanceTheme.entries.size)]
    val intensity = AppearanceIntensity.entries[random.nextInt(AppearanceIntensity.entries.size)]

    val backgroundHue = random.nextIntIn(HUE_RANGE)
    val backgroundLightness = random.nextIntIn(LIGHTNESS_RANGE)
    val backgroundOpacity = random.nextIntIn(OPACITY_RANGE)
    val accentHue = random.nextIntIn(HUE_RANGE)
    val accentLightness = random.nextIntIn(LIGHTNESS_RANGE)

    return WidgetAppearance(
      intensity = intensity,
      theme = theme,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = backgroundHue,
      backgroundLightness = backgroundLightness,
      backgroundOpacity = backgroundOpacity,
      textMode = ColorMode.CUSTOM,
      textHue = WidgetAppearance.DEFAULTS.textHue,
      textLightness = WidgetAppearance.DEFAULTS.textLightness,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = accentHue,
      accentLightness = accentLightness,
    ).sanitized()
  }

  /**
   * Draws random Custom text colours on the fixed [base] until the 2:1 text floor is met. Only the
   * text hue/lightness change; background, accent, theme and intensity stay exactly as rolled.
   * [nextText] returns a `(hue, lightness)` pair and is not called when [textAttempts] is 0 or
   * after success. When retries are exhausted, a readable fixed near-white/near-black Custom text
   * colour (whichever gives higher worst-case text contrast) is used, with Auto only as a final
   * safety net.
   */
  internal fun applyReadableText(
    base: WidgetAppearance,
    textAttempts: Int,
    nextText: () -> Pair<Int, Int>,
  ): WidgetAppearance {
    val cleanBase = base.copy(textMode = ColorMode.CUSTOM).sanitized()
    repeat(textAttempts.coerceAtLeast(0)) {
      val (hue, lightness) = nextText()
      val candidate = cleanBase.copy(textHue = hue, textLightness = lightness).sanitized()
      if (hasReadableText(candidate)) return candidate
    }
    return fallbackText(cleanBase)
  }

  /** True when title, secondary and control text all meet the 2:1 floor. */
  internal fun hasReadableText(appearance: WidgetAppearance): Boolean {
    val a = appearance.sanitized()
    if (!readability(a).textMeetsFloor) return false
    // Also check the normal dark/light card anchors at the same 2:1 floor so the preview/widget
    // never dips below it on the actual anchors either.
    for (systemDark in booleanArrayOf(true, false)) {
      val palette = AppearancePalette.resolve(a, systemDark)
      val secondary = contrastRatio(palette.secondaryArgb, palette.effectiveBgArgb)
      val control = contrastRatio(
        palette.titleArgb,
        compositeArgb(palette.titleArgb, 0.12, palette.effectiveBgArgb),
      )
      if (palette.textContrast < TEXT_CONTRAST_FLOOR ||
        secondary < TEXT_CONTRAST_FLOOR ||
        control < TEXT_CONTRAST_FLOOR
      ) {
        return false
      }
    }
    return true
  }

  private fun fallbackText(base: WidgetAppearance): WidgetAppearance {
    val candidates = FALLBACK_TEXT_TONES.map { (hue, lightness) ->
      base.copy(
        textMode = ColorMode.CUSTOM,
        textHue = hue,
        textLightness = lightness,
      ).sanitized()
    }
    val best = candidates.maxByOrNull { readability(it).minTextContrast }
    if (best != null && hasReadableText(best)) return best
    return base.copy(
      textMode = ColorMode.AUTO,
      textHue = WidgetAppearance.DEFAULTS.textHue,
      textLightness = WidgetAppearance.DEFAULTS.textLightness,
    ).sanitized()
  }

  private fun fallbackLook(previousSignature: String): WidgetAppearance {
    val safe = FALLBACK_LOOKS.filter { signature(it) != previousSignature && hasReadableText(it) }
      .ifEmpty { FALLBACK_LOOKS.filter { hasReadableText(it) } }
      .ifEmpty { FALLBACK_LOOKS }
    return safe.first()
  }

  private fun resolvedThemes(theme: AppearanceTheme): List<AppearanceTheme> = when (theme) {
    AppearanceTheme.SYSTEM -> listOf(AppearanceTheme.DARK, AppearanceTheme.LIGHT)
    AppearanceTheme.LIGHT -> listOf(AppearanceTheme.LIGHT)
    AppearanceTheme.DARK -> listOf(AppearanceTheme.DARK)
  }

  private fun Random.nextIntIn(range: IntRange): Int = nextInt(range.first, range.last + 1)
}
