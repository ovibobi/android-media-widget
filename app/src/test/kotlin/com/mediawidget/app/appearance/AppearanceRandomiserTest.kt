package com.mediawidget.app.appearance

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceRandomiserTest {
  private val defaults = WidgetAppearance.DEFAULTS

  @Test
  fun manyRolls_alwaysUseCustomBackgroundAndAccent_withValidRangesAndReadableMetrics() {
    val random = Random(20260301)
    var previous = defaults
    var customTextCount = 0
    val themes = mutableSetOf<AppearanceTheme>()
    val intensities = mutableSetOf<AppearanceIntensity>()

    repeat(1000) {
      val rolled = AppearanceRandomiser.randomise(previous, random)
      assertValidRandomisedAppearance(rolled)
      assertReadableAndNoWarnings(rolled)
      assertNotEquals(
        "immediate repeat of ${AppearanceRandomiser.signature(previous)}",
        AppearanceRandomiser.signature(previous),
        AppearanceRandomiser.signature(rolled),
      )
      themes += rolled.theme
      intensities += rolled.intensity
      if (rolled.textMode == ColorMode.CUSTOM) customTextCount++
      previous = rolled
    }

    assertEquals(AppearanceTheme.entries.toSet(), themes)
    assertEquals(AppearanceIntensity.entries.toSet(), intensities)
    assertTrue("both text modes should occur (got $customTextCount/1000 custom)", customTextCount in 1..999)
  }

  @Test
  fun constantsAndRawCandidateDraws_useFullDomainsWithRestrictedOpacity() {
    assertEquals(0..359, AppearanceRandomiser.HUE_RANGE)
    assertEquals(0..100, AppearanceRandomiser.LIGHTNESS_RANGE)
    assertEquals(88..100, AppearanceRandomiser.OPACITY_RANGE)

    val random = Random(424242)
    val backgroundLightness = mutableListOf<Int>()
    val backgroundOpacity = mutableListOf<Int>()
    val accentLightness = mutableListOf<Int>()
    val textLightness = mutableListOf<Int>()
    val backgroundHues = mutableSetOf<Int>()
    val accentHues = mutableSetOf<Int>()
    val textHues = mutableSetOf<Int>()
    val themes = mutableSetOf<AppearanceTheme>()
    val intensities = mutableSetOf<AppearanceIntensity>()
    var customDraws = 0
    val draws = 4000

    repeat(draws) {
      val candidate = AppearanceRandomiser.generateCandidate(random)
      assertTrue(candidate.backgroundHue in AppearanceRandomiser.HUE_RANGE)
      assertTrue(candidate.backgroundLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
      assertTrue(candidate.backgroundOpacity in AppearanceRandomiser.OPACITY_RANGE)
      assertTrue(candidate.accentHue in AppearanceRandomiser.HUE_RANGE)
      assertTrue(candidate.accentLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
      assertTrue(candidate.textHue in AppearanceRandomiser.HUE_RANGE)
      backgroundLightness += candidate.backgroundLightness
      backgroundOpacity += candidate.backgroundOpacity
      accentLightness += candidate.accentLightness
      backgroundHues += candidate.backgroundHue
      accentHues += candidate.accentHue
      textHues += candidate.textHue
      themes += candidate.theme
      intensities += candidate.intensity
      if (candidate.textMode == ColorMode.CUSTOM) {
        customDraws++
        assertTrue(candidate.textLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
        textLightness += candidate.textLightness
      } else {
        assertEquals(WidgetAppearance.DEFAULTS.textLightness, candidate.textLightness)
      }
    }

    assertEquals(0, backgroundLightness.min())
    assertEquals(100, backgroundLightness.max())
    assertTrue(backgroundLightness.any { it in 27..73 })
    assertTrue(backgroundOpacity.all { it in 88..100 })
    assertEquals(88, backgroundOpacity.min())
    assertEquals(100, backgroundOpacity.max())
    assertTrue(backgroundOpacity.any { it <= 93 })
    assertTrue(backgroundOpacity.any { it >= 98 })
    assertEquals(0, accentLightness.min())
    assertEquals(100, accentLightness.max())
    assertTrue(accentLightness.any { it in 27..73 })
    assertTrue(accentLightness.any { it <= 25 || it >= 75 })
    assertTrue(backgroundHues.size >= 340)
    assertTrue(accentHues.size >= 340)
    assertTrue(textHues.size >= 340)
    assertEquals(AppearanceTheme.entries.toSet(), themes)
    assertEquals(AppearanceIntensity.entries.toSet(), intensities)
    // Pre-validation Text color draw probability stays ~45% Custom.
    assertTrue("custom raw draws should be ~45% (got $customDraws/$draws)", customDraws in 1650..1950)
    assertEquals(0, textLightness.min())
    assertEquals(100, textLightness.max())
    assertTrue(textLightness.any { it in 16..83 })
  }

  @Test
  fun outputRolls_showFullRangeDiversityWithRestrictedOpacity() {
    val random = Random(20260301)
    var previous = defaults
    val backgroundLightness = mutableListOf<Int>()
    val backgroundOpacity = mutableListOf<Int>()
    val accentLightness = mutableListOf<Int>()
    val textLightness = mutableListOf<Int>()
    val backgroundHues = mutableSetOf<Int>()
    val accentHues = mutableSetOf<Int>()
    val textHues = mutableSetOf<Int>()
    val themes = mutableSetOf<AppearanceTheme>()
    val intensities = mutableSetOf<AppearanceIntensity>()
    var customTextCount = 0

    repeat(1000) {
      val rolled = AppearanceRandomiser.randomise(previous, random)
      assertValidRandomisedAppearance(rolled)
      assertReadableAndNoWarnings(rolled)
      backgroundLightness += rolled.backgroundLightness
      backgroundOpacity += rolled.backgroundOpacity
      accentLightness += rolled.accentLightness
      backgroundHues += rolled.backgroundHue
      accentHues += rolled.accentHue
      themes += rolled.theme
      intensities += rolled.intensity
      if (rolled.textMode == ColorMode.CUSTOM) {
        customTextCount++
        textLightness += rolled.textLightness
        textHues += rolled.textHue
      }
      previous = rolled
    }

    // Output diversity is filtered by readability, yet full-range fields still span 0..100 while
    // background opacity stays in the readable 88..100 % range.
    assertTrue(backgroundLightness.any { it in 27..73 })
    assertTrue(backgroundLightness.min() <= 5)
    assertTrue(backgroundLightness.max() >= 95)
    assertTrue(backgroundOpacity.all { it in 88..100 })
    assertTrue(backgroundOpacity.min() >= 88)
    assertTrue(backgroundOpacity.max() <= 100)
    assertTrue(backgroundOpacity.distinct().size >= 5)
    assertTrue(accentLightness.any { it in 27..73 })
    assertTrue(accentLightness.any { it <= 25 || it >= 75 })
    assertTrue(accentLightness.min() <= 5)
    assertTrue(accentLightness.max() >= 95)
    assertTrue("custom text should remain feasible (got $customTextCount/1000)", customTextCount in 50..400)
    assertTrue(textLightness.any { it in 16..83 })
    assertTrue(textLightness.any { it <= 3 || it >= 97 })
    assertTrue(textLightness.min() <= 5)
    assertTrue(textLightness.max() >= 95)
    assertTrue(backgroundHues.size >= 200)
    assertTrue(accentHues.size >= 200)
    assertTrue(textHues.size >= 80)
    assertEquals(AppearanceTheme.entries.toSet(), themes)
    assertEquals(AppearanceIntensity.entries.toSet(), intensities)
  }

  @Test
  fun manySeeds_alwaysReturnReadableCustomBackgroundAndAccentWithoutImmediateRepeats() {
    for (seed in 1..25) {
      val random = Random(seed * 7919)
      var previous = defaults
      repeat(40) {
        val rolled = AppearanceRandomiser.randomise(previous, random)
        assertValidRandomisedAppearance(rolled)
        assertReadableAndNoWarnings(rolled)
        assertNotEquals(
          AppearanceRandomiser.signature(previous),
          AppearanceRandomiser.signature(rolled),
        )
        previous = rolled
      }
    }
  }

  @Test
  fun randomise_isDeterministicForAFixedSeed() {
    val previous = WidgetAppearance(
      theme = AppearanceTheme.DARK,
      intensity = AppearanceIntensity.VIVID,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 40,
      backgroundLightness = 20,
      backgroundOpacity = 95,
      textMode = ColorMode.CUSTOM,
      textHue = 190,
      textLightness = 90,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = 300,
      accentLightness = 62,
    )
    assertEquals(
      AppearanceRandomiser.randomise(previous, Random(42)),
      AppearanceRandomiser.randomise(previous, Random(42)),
    )

    var left = previous
    var right = previous
    val leftRandom = Random(7)
    val rightRandom = Random(7)
    repeat(100) {
      val nextLeft = AppearanceRandomiser.randomise(left, leftRandom)
      val nextRight = AppearanceRandomiser.randomise(right, rightRandom)
      assertEquals(nextLeft, nextRight)
      assertNotEquals(
        AppearanceRandomiser.signature(left),
        AppearanceRandomiser.signature(nextLeft),
      )
      left = nextLeft
      right = nextRight
    }
  }

  @Test
  fun customTextRolls_passBothWorstCaseAndExistingContrastGuardForBothSystemThemes() {
    val random = Random(314159)
    var previous = defaults
    var customTextRolls = 0

    repeat(800) {
      val rolled = AppearanceRandomiser.randomise(previous, random)
      if (rolled.textMode == ColorMode.CUSTOM) {
        customTextRolls++
        assertReadableAndNoWarnings(rolled)
        for (systemDark in listOf(true, false)) {
          val palette = AppearancePalette.resolve(rolled, systemDark)
          assertEquals(ContrastLevel.GOOD, palette.contrastLevel)
          assertFalse(palette.accentNote)
          assertTrue(palette.textContrast >= AppearancePalette.AA_TEXT_THRESHOLD)
        }
      }
      previous = rolled
    }
    assertTrue(customTextRolls > 0)
  }

  @Test
  fun systemThemeRollsWorkAndResolveToBothDeviceThemeVariants() {
    val random = Random(271828)
    var previous = defaults
    var systemRolls = 0

    repeat(500) {
      val rolled = AppearanceRandomiser.randomise(previous, random)
      if (rolled.theme == AppearanceTheme.SYSTEM) {
        systemRolls++
        assertEquals(AppearanceTheme.DARK, AppearancePalette.resolve(rolled, true).resolvedTheme)
        assertEquals(AppearanceTheme.LIGHT, AppearancePalette.resolve(rolled, false).resolvedTheme)
        assertReadableAndNoWarnings(rolled)
      }
      previous = rolled
    }
    assertTrue(systemRolls > 0)
  }

  @Test
  fun readabilityReport_flagsLowContrastCustomTextAndLowContrastAccent() {
    val lowText = WidgetAppearance(
      theme = AppearanceTheme.DARK,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 248,
      backgroundLightness = 14,
      backgroundOpacity = 100,
      textMode = ColorMode.CUSTOM,
      textHue = 220,
      textLightness = 40,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = 252,
      accentLightness = 68,
    )
    val lowTextReport = AppearanceRandomiser.readability(lowText)
    assertFalse(lowTextReport.readable)
    assertFalse(lowTextReport.textPasses)
    assertTrue(lowTextReport.minTitleContrast < AppearancePalette.AA_TEXT_THRESHOLD)
    assertTrue(AppearancePalette.resolve(lowText, true).contrastLevel != ContrastLevel.GOOD)

    val lowAccent = defaults.copy(
      theme = AppearanceTheme.DARK,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 248,
      backgroundLightness = 14,
      backgroundOpacity = 100,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = 248,
      accentLightness = 14,
    )
    val lowAccentReport = AppearanceRandomiser.readability(lowAccent)
    assertTrue(lowAccentReport.textPasses)
    assertFalse(lowAccentReport.accentPasses)
    assertFalse(lowAccentReport.readable)
    assertTrue(lowAccentReport.minAccentContrast < AppearancePalette.NON_TEXT_THRESHOLD)
    assertTrue(AppearancePalette.resolve(lowAccent, true).accentNote)
  }

  @Test
  fun safeFallback_alwaysCustomReadableAndAvoidsImmediateRepeat() {
    val first = AppearanceRandomiser.randomise(
      previous = defaults,
      random = Random(1),
      candidateAttempts = 0,
      fallbackAttempts = 0,
    )
    assertValidRandomisedAppearance(first)
    assertReadableAndNoWarnings(first)
    assertNotEquals(
      AppearanceRandomiser.signature(defaults),
      AppearanceRandomiser.signature(first),
    )

    val second = AppearanceRandomiser.randomise(
      previous = first,
      random = Random(2),
      candidateAttempts = 0,
      fallbackAttempts = 0,
    )
    assertValidRandomisedAppearance(second)
    assertReadableAndNoWarnings(second)
    assertNotEquals(
      AppearanceRandomiser.signature(first),
      AppearanceRandomiser.signature(second),
    )
  }

  @Test
  fun safeCandidateFallbackLoop_producesReadableCustomLooksWithoutImmediateRepeats() {
    val random = Random(99)
    var previous = defaults
    repeat(300) {
      val safe = AppearanceRandomiser.randomise(
        previous = previous,
        random = random,
        candidateAttempts = 0,
        fallbackAttempts = AppearanceRandomiser.MAX_FALLBACK_ATTEMPTS,
      )
      assertValidRandomisedAppearance(safe)
      assertReadableAndNoWarnings(safe)
      assertNotEquals(
        AppearanceRandomiser.signature(previous),
        AppearanceRandomiser.signature(safe),
      )
      previous = safe
    }
  }

  @Test
  fun worstCaseReadability_checksCompositesOverBlackAndWhiteBackdrops() {
    val translucent = WidgetAppearance(
      theme = AppearanceTheme.DARK,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 285,
      backgroundLightness = 30,
      backgroundOpacity = 55,
      textMode = ColorMode.AUTO,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = 252,
      accentLightness = 68,
    )
    val black = AppearancePalette.resolveOnBackdrop(
      translucent,
      AppearanceTheme.DARK,
      0xFF000000.toInt(),
    )
    val white = AppearancePalette.resolveOnBackdrop(
      translucent,
      AppearanceTheme.DARK,
      0xFFFFFFFF.toInt(),
    )
    assertEquals(
      compositeArgb(black.rawBgArgb, 0.55, 0xFF000000.toInt()),
      black.effectiveBgArgb,
    )
    assertEquals(
      compositeArgb(white.rawBgArgb, 0.55, 0xFFFFFFFF.toInt()),
      white.effectiveBgArgb,
    )
    assertNotEquals(black.effectiveBgArgb, white.effectiveBgArgb)
    assertEquals(
      compositeArgb(black.rawBgArgb, 0.55, AppearancePalette.DARK_CARD_ARGB),
      AppearancePalette.resolve(translucent, true).effectiveBgArgb,
    )

    val report = AppearanceRandomiser.readability(translucent)
    assertEquals(
      minOf(black.textContrast, white.textContrast),
      report.minTitleContrast,
      1e-9,
    )
  }

  @Test
  fun randomiseResult_asAppDefaultKeepsExistingWidgetsAndFeedsNewWidgets() {
    val oldDefault = defaults
    val rolled = AppearanceRandomiser.randomise(oldDefault, Random(5))
    assertValidRandomisedAppearance(rolled)

    val state = AppearanceState(appDefault = oldDefault)
      .withAppDefault(rolled, keepExistingWidgetIds = listOf(42))
    // Existing placed widget keeps its old look; a new widget inherits the rolled default.
    assertEquals(oldDefault, state.appearanceFor(42))
    assertEquals(rolled, state.appearanceFor(43))

    // Per-widget draft semantics: saving one widget leaves app default and other widgets alone.
    val perWidget = AppearanceState(appDefault = oldDefault).withWidget(42, rolled)
    assertEquals(rolled, perWidget.appearanceFor(42))
    assertEquals(oldDefault, perWidget.appDefault)
    assertEquals(oldDefault, perWidget.appearanceFor(43))
  }

  @Test
  fun randomise_leavesDefaultsAndResetBehaviorUnchanged() {
    val before = WidgetAppearance.DEFAULTS
    var previous = before
    val random = Random(123)
    repeat(200) { previous = AppearanceRandomiser.randomise(previous, random) }

    assertEquals(before, WidgetAppearance.DEFAULTS)
    assertEquals(AppearanceTheme.SYSTEM, before.theme)
    assertEquals(AppearanceIntensity.SOFT, before.intensity)
    assertEquals(ColorMode.AUTO, before.backgroundMode)
    assertEquals(ColorMode.AUTO, before.textMode)
    assertEquals(0, before.accentPreset)
    assertEquals(defaults, AppearancePrefsCodec.decode(AppearancePrefsCodec.encode(before)))

    val reset = AppearanceState(appDefault = previous, widgets = mapOf(7 to previous))
      .withDefaultReset(keepExistingWidgetIds = listOf(7, 9))
    assertEquals(WidgetAppearance.DEFAULTS, reset.appDefault)
    assertEquals(previous, reset.appearanceFor(7))
    assertEquals(previous, reset.appearanceFor(9))
    assertEquals(WidgetAppearance.DEFAULTS, reset.appearanceFor(100))
  }

  @Test
  fun randomise_handlesEveryBgAndIntensityCombinationWithReadablePalette() {
    val random = Random(8080)
    var previous = defaults
    val seen = mutableSetOf<String>()
    repeat(500) {
      val rolled = AppearanceRandomiser.randomise(previous, random)
      assertValidRandomisedAppearance(rolled)
      assertReadableAndNoWarnings(rolled)
      val palette = AppearancePalette.resolve(rolled, systemDark = true)
      assertTrue(palette.textContrast >= AppearancePalette.AA_TEXT_THRESHOLD)
      assertTrue(palette.accentContrast >= AppearancePalette.NON_TEXT_THRESHOLD)
      assertFalse(palette.accentNote)
      seen += "${rolled.intensity.key}/${rolled.backgroundLightness < 50}"
      previous = rolled
    }
    assertEquals(setOf("soft/true", "soft/false", "vivid/true", "vivid/false"), seen)
  }

  private fun assertValidRandomisedAppearance(rolled: WidgetAppearance) {
    assertEquals(ColorMode.CUSTOM, rolled.backgroundMode)
    assertEquals(WidgetAppearance.CUSTOM_ACCENT, rolled.accentPreset)
    assertTrue(rolled.backgroundHue in AppearanceRandomiser.HUE_RANGE)
    assertTrue(rolled.backgroundLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
    assertTrue(rolled.backgroundOpacity in AppearanceRandomiser.OPACITY_RANGE)
    assertTrue(rolled.accentHue in AppearanceRandomiser.HUE_RANGE)
    assertTrue(rolled.accentLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
    assertTrue(rolled.textHue in AppearanceRandomiser.HUE_RANGE)
    if (rolled.textMode == ColorMode.CUSTOM) {
      assertTrue(rolled.textLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
    }
    if (rolled.textMode == ColorMode.AUTO) {
      assertEquals(WidgetAppearance.DEFAULTS.textLightness, rolled.textLightness)
    }
    assertEquals(rolled, rolled.sanitized())
  }

  private fun assertReadableAndNoWarnings(rolled: WidgetAppearance) {
    val report = AppearanceRandomiser.readability(rolled)
    assertTrue(report.readable)
    assertTrue(report.minTitleContrast >= AppearancePalette.AA_TEXT_THRESHOLD)
    assertTrue(report.minSecondaryContrast >= AppearancePalette.AA_TEXT_THRESHOLD)
    assertTrue(report.minControlContrast >= AppearancePalette.AA_TEXT_THRESHOLD)
    assertTrue(report.minAccentContrast >= AppearancePalette.NON_TEXT_THRESHOLD)
    assertTrue(report.minGlyphContrast >= AppearancePalette.NON_TEXT_THRESHOLD)

    for (systemDark in listOf(true, false)) {
      val palette = AppearancePalette.resolve(rolled, systemDark)
      assertTrue(palette.textContrast >= AppearancePalette.AA_TEXT_THRESHOLD)
      assertTrue(
        contrastRatio(palette.secondaryArgb, palette.effectiveBgArgb) >=
          AppearancePalette.AA_TEXT_THRESHOLD,
      )
      assertTrue(
        contrastRatio(
          palette.titleArgb,
          compositeArgb(palette.titleArgb, 0.12, palette.effectiveBgArgb),
        ) >= AppearancePalette.AA_TEXT_THRESHOLD,
      )
      assertTrue(palette.accentContrast >= AppearancePalette.NON_TEXT_THRESHOLD)
      assertTrue(
        contrastRatio(palette.onAccentArgb, palette.accentArgb) >=
          AppearancePalette.NON_TEXT_THRESHOLD,
      )
      assertFalse(palette.accentNote)
      if (rolled.textMode == ColorMode.CUSTOM) {
        assertEquals(ContrastLevel.GOOD, palette.contrastLevel)
      }
    }
  }
}
