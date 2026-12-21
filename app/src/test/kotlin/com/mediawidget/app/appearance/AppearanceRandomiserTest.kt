package com.mediawidget.app.appearance

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceRandomiserTest {
  private val defaults = WidgetAppearance.DEFAULTS

  private val darkBase = WidgetAppearance(
    intensity = AppearanceIntensity.SOFT,
    theme = AppearanceTheme.DARK,
    backgroundMode = ColorMode.CUSTOM,
    backgroundHue = 248,
    backgroundLightness = 14,
    backgroundOpacity = 100,
    textMode = ColorMode.CUSTOM,
    textHue = 220,
    textLightness = 18,
    accentPreset = WidgetAppearance.CUSTOM_ACCENT,
    accentHue = 252,
    accentLightness = 68,
  )

  private val lightBase = darkBase.copy(
    theme = AppearanceTheme.LIGHT,
    backgroundLightness = 88,
    textLightness = 92,
    accentLightness = 34,
  )

  @Test
  fun constants_useFullLightnessAndHueRangesWithRestrictedOpacityAndTextFloor() {
    assertEquals(0..359, AppearanceRandomiser.HUE_RANGE)
    assertEquals(0..100, AppearanceRandomiser.LIGHTNESS_RANGE)
    assertEquals(88..100, AppearanceRandomiser.OPACITY_RANGE)
    assertEquals(2.0, AppearanceRandomiser.TEXT_CONTRAST_FLOOR, 0.0)
    assertTrue(AppearanceRandomiser.MAX_TEXT_ATTEMPTS in 30..100)
    assertTrue(AppearanceRandomiser.MAX_LOOK_ATTEMPTS > 0)
  }

  @Test
  fun rawBaseDraws_areUniformOverFullDomainsWithoutReadabilityFiltering() {
    val random = Random(424242)
    val backgroundLightness = mutableListOf<Int>()
    val accentLightness = mutableListOf<Int>()
    val opacity = mutableListOf<Int>()
    val backgroundHues = mutableSetOf<Int>()
    val accentHues = mutableSetOf<Int>()
    val themes = mutableSetOf<AppearanceTheme>()
    val intensities = mutableSetOf<AppearanceIntensity>()
    val draws = 4000

    repeat(draws) {
      val base = AppearanceRandomiser.generateBase(random)
      assertEquals(ColorMode.CUSTOM, base.backgroundMode)
      assertEquals(WidgetAppearance.CUSTOM_ACCENT, base.accentPreset)
      assertTrue(base.backgroundHue in AppearanceRandomiser.HUE_RANGE)
      assertTrue(base.backgroundLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
      assertTrue(base.backgroundOpacity in AppearanceRandomiser.OPACITY_RANGE)
      assertTrue(base.accentHue in AppearanceRandomiser.HUE_RANGE)
      assertTrue(base.accentLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
      backgroundLightness += base.backgroundLightness
      accentLightness += base.accentLightness
      opacity += base.backgroundOpacity
      backgroundHues += base.backgroundHue
      accentHues += base.accentHue
      themes += base.theme
      intensities += base.intensity
    }

    assertUniformLightness("background", backgroundLightness)
    assertUniformLightness("accent", accentLightness)
    assertTrue(opacity.all { it in 88..100 })
    assertEquals(88, opacity.min())
    assertEquals(100, opacity.max())
    assertEquals(13, opacity.toSet().size)
    assertTrue(backgroundHues.size >= 340)
    assertTrue(accentHues.size >= 340)
    assertEquals(AppearanceTheme.entries.toSet(), themes)
    assertEquals(AppearanceIntensity.entries.toSet(), intensities)
  }

  @Test
  fun manyRolls_alwaysCustomBackgroundAccentAndText_withValidRangesAndTextFloor() {
    val random = Random(20260301)
    var previous = defaults
    val themes = mutableSetOf<AppearanceTheme>()
    val intensities = mutableSetOf<AppearanceIntensity>()

    repeat(1000) {
      val rolled = AppearanceRandomiser.randomise(previous, random)
      assertValidRandomisedAppearance(rolled)
      assertTextFloorAndGlyph(rolled)
      assertNotEquals(
        "immediate repeat of ${AppearanceRandomiser.signature(previous)}",
        AppearanceRandomiser.signature(previous),
        AppearanceRandomiser.signature(rolled),
      )
      themes += rolled.theme
      intensities += rolled.intensity
      previous = rolled
    }
    assertEquals(AppearanceTheme.entries.toSet(), themes)
    assertEquals(AppearanceIntensity.entries.toSet(), intensities)
  }

  @Test
  fun outputDiversity_backgroundAndAccentLightnessCoverFullRangeIncludingMidtones() {
    val random = Random(606060)
    var previous = defaults
    val backgroundLightness = mutableListOf<Int>()
    val accentLightness = mutableListOf<Int>()
    val opacity = mutableListOf<Int>()
    val backgroundHues = mutableSetOf<Int>()
    val accentHues = mutableSetOf<Int>()

    repeat(1000) {
      val rolled = AppearanceRandomiser.randomise(previous, random)
      assertValidRandomisedAppearance(rolled)
      assertTextFloorAndGlyph(rolled)
      backgroundLightness += rolled.backgroundLightness
      accentLightness += rolled.accentLightness
      opacity += rolled.backgroundOpacity
      backgroundHues += rolled.backgroundHue
      accentHues += rolled.accentHue
      previous = rolled
    }

    assertOutputLightness("background", backgroundLightness)
    assertOutputLightness("accent", accentLightness)
    assertTrue(backgroundLightness.count { it in 27..73 } >= 250)
    assertTrue(accentLightness.count { it in 27..73 } >= 250)
    assertTrue(opacity.all { it in 88..100 })
    assertEquals(88, opacity.min())
    assertEquals(100, opacity.max())
    assertEquals(13, opacity.toSet().size)
    assertTrue(backgroundHues.size >= 200)
    assertTrue(accentHues.size >= 200)
  }

  @Test
  fun textFloor_holdsAcrossManySeedsAndRolls() {
    for (seed in 1..25) {
      val random = Random(seed * 7919)
      var previous = defaults
      repeat(40) {
        val rolled = AppearanceRandomiser.randomise(previous, random)
        assertValidRandomisedAppearance(rolled)
        assertTextFloorAndGlyph(rolled)
        assertNotEquals(
          AppearanceRandomiser.signature(previous),
          AppearanceRandomiser.signature(rolled),
        )
        previous = rolled
      }
    }
  }

  @Test
  fun textRetry_usesSubsequentTextDrawAndKeepsBackgroundAndAccentFixed() {
    val first = 220 to 18
    val second = 220 to 92
    val firstCandidate = darkBase.copy(
      textHue = first.first,
      textLightness = first.second,
    ).sanitized()
    val secondCandidate = darkBase.copy(
      textHue = second.first,
      textLightness = second.second,
    ).sanitized()
    assertFalse(AppearanceRandomiser.hasReadableText(firstCandidate))
    assertTrue(AppearanceRandomiser.hasReadableText(secondCandidate))

    val draws = mutableListOf<Pair<Int, Int>>()
    val rolled = AppearanceRandomiser.applyReadableText(darkBase, textAttempts = 5) {
      val next = if (draws.isEmpty()) first else second
      draws += next
      next
    }
    assertEquals(listOf(first, second), draws)
    assertEquals(secondCandidate, rolled)
    // Only text changed: background/accent/theme/intensity remain exactly as base.
    assertEquals(darkBase.backgroundHue, rolled.backgroundHue)
    assertEquals(darkBase.backgroundLightness, rolled.backgroundLightness)
    assertEquals(darkBase.backgroundOpacity, rolled.backgroundOpacity)
    assertEquals(darkBase.accentHue, rolled.accentHue)
    assertEquals(darkBase.accentLightness, rolled.accentLightness)
    assertEquals(darkBase.theme, rolled.theme)
    assertEquals(darkBase.intensity, rolled.intensity)

    var passDraws = 0
    val directPass = AppearanceRandomiser.applyReadableText(darkBase, textAttempts = 5) {
      passDraws++
      second
    }
    assertEquals(1, passDraws)
    assertEquals(secondCandidate, directPass)
  }

  @Test
  fun textRetryExhaustedOrZeroAttempts_usesFixedReadableCustomFallback() {
    var called = 0
    val darkFallback = AppearanceRandomiser.applyReadableText(darkBase, textAttempts = 0) {
      called++
      error("nextText must not be called when no attempts are allowed")
    }
    assertEquals(0, called)
    assertValidRandomisedAppearance(darkFallback)
    assertTextFloorAndGlyph(darkFallback)
    assertTrue("dark background should pick near-white fallback", darkFallback.textLightness > 50)

    val lightFallback = AppearanceRandomiser.applyReadableText(lightBase, textAttempts = 0) {
      called++
      error("nextText must not be called when no attempts are allowed")
    }
    assertEquals(0, called)
    assertValidRandomisedAppearance(lightFallback)
    assertTextFloorAndGlyph(lightFallback)
    assertTrue("light background should pick near-black fallback", lightFallback.textLightness < 50)

    val failingDraws = mutableListOf<Pair<Int, Int>>()
    val exhausted = AppearanceRandomiser.applyReadableText(darkBase, textAttempts = 3) {
      val failing = 220 to 18
      failingDraws += failing
      failing
    }
    assertEquals(3, failingDraws.size)
    assertValidRandomisedAppearance(exhausted)
    assertTextFloorAndGlyph(exhausted)
    assertEquals(darkFallback, exhausted)
  }

  @Test
  fun zeroTextAttemptsThroughRandomise_alwaysReadableCustomAndAvoidsImmediateRepeat() {
    val random = Random(99)
    var previous = defaults
    repeat(300) {
      val rolled = AppearanceRandomiser.randomise(
        previous = previous,
        random = random,
        textAttempts = 0,
      )
      assertValidRandomisedAppearance(rolled)
      assertTextFloorAndGlyph(rolled)
      assertNotEquals(
        AppearanceRandomiser.signature(previous),
        AppearanceRandomiser.signature(rolled),
      )
      previous = rolled
    }
  }

  @Test
  fun zeroLookAttempts_returnsFixedReadableCustomFallbacksAndAvoidsImmediateRepeat() {
    val first = AppearanceRandomiser.randomise(
      previous = defaults,
      random = Random(1),
      textAttempts = 0,
      lookAttempts = 0,
    )
    assertValidRandomisedAppearance(first)
    assertTextFloorAndGlyph(first)
    assertNotEquals(
      AppearanceRandomiser.signature(defaults),
      AppearanceRandomiser.signature(first),
    )

    val second = AppearanceRandomiser.randomise(
      previous = first,
      random = Random(2),
      textAttempts = 0,
      lookAttempts = 0,
    )
    assertValidRandomisedAppearance(second)
    assertTextFloorAndGlyph(second)
    assertNotEquals(
      AppearanceRandomiser.signature(first),
      AppearanceRandomiser.signature(second),
    )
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
  fun readabilityReport_checksOnlyTheTextFloorAndAllowsManualAccentOrLowContrastHints() {
    val lowText = darkBase.copy(textHue = 220, textLightness = 18)
    val lowReport = AppearanceRandomiser.readability(lowText)
    assertFalse(lowReport.textMeetsFloor)
    assertTrue(lowReport.minTitleContrast < AppearanceRandomiser.TEXT_CONTRAST_FLOOR)
    assertFalse(AppearanceRandomiser.hasReadableText(lowText))

    // Accent is allowed to be close to the background (manual accent note may appear) as long as
    // the text floor and auto-ink glyph are satisfied.
    val accentSameAsBg = darkBase.copy(
      textHue = 220,
      textLightness = 96,
      accentHue = 248,
      accentLightness = 14,
    )
    val accentReport = AppearanceRandomiser.readability(accentSameAsBg)
    assertTrue(accentReport.textMeetsFloor)
    assertTrue(accentReport.minAccentContrast < AppearancePalette.NON_TEXT_THRESHOLD)
    assertTrue(accentReport.glyphPasses)
    assertTrue(AppearanceRandomiser.hasReadableText(accentSameAsBg))
    assertTrue(AppearancePalette.resolve(accentSameAsBg, systemDark = true).accentNote)
  }

  @Test
  fun randomisedLooks_mayShowManualContrastWarningOrAccentNote() {
    val random = Random(777)
    var previous = defaults
    var accentNoteSeen = false
    var belowAaSeen = false
    repeat(300) {
      val rolled = AppearanceRandomiser.randomise(previous, random)
      assertValidRandomisedAppearance(rolled)
      assertTextFloorAndGlyph(rolled)
      val report = AppearanceRandomiser.readability(rolled)
      if (report.minTextContrast < AppearancePalette.AA_TEXT_THRESHOLD) belowAaSeen = true
      for (systemDark in listOf(true, false)) {
        if (AppearancePalette.resolve(rolled, systemDark).accentNote) accentNoteSeen = true
      }
      previous = rolled
    }
    assertTrue("randomised looks may be below 4.5:1 and show the manual text hint", belowAaSeen)
    assertTrue("randomised looks may show the manual accent note", accentNoteSeen)
  }

  @Test
  fun randomiseResult_asAppDefaultKeepsExistingWidgetsAndFeedsNewWidgets() {
    val oldDefault = defaults
    val rolled = AppearanceRandomiser.randomise(oldDefault, Random(5))
    assertValidRandomisedAppearance(rolled)

    val state = AppearanceState(appDefault = oldDefault)
      .withAppDefault(rolled, keepExistingWidgetIds = listOf(42))
    assertEquals(oldDefault, state.appearanceFor(42))
    assertEquals(rolled, state.appearanceFor(43))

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
  fun randomise_handlesEveryBgAndIntensityCombinationWithTextFloor() {
    val random = Random(8080)
    var previous = defaults
    val seen = mutableSetOf<String>()
    repeat(500) {
      val rolled = AppearanceRandomiser.randomise(previous, random)
      assertValidRandomisedAppearance(rolled)
      assertTextFloorAndGlyph(rolled)
      seen += "${rolled.intensity.key}/${rolled.backgroundLightness < 50}"
      previous = rolled
    }
    assertEquals(setOf("soft/true", "soft/false", "vivid/true", "vivid/false"), seen)
  }

  private fun assertUniformLightness(label: String, values: List<Int>) {
    assertEquals("$label min", 0, values.min())
    assertEquals("$label max", 100, values.max())
    assertTrue("$label should be near-uniform (mean ${values.average()})", abs(values.average() - 50.0) < 3.0)
    val deciles = values.groupingBy { minOf(9, it / 10) }.eachCount()
    assertEquals(10, deciles.size)
    assertTrue("$label decile counts $deciles", deciles.values.all { it in 250..550 })
  }

  private fun assertOutputLightness(label: String, values: List<Int>) {
    assertTrue("$label min ${values.min()}", values.min() <= 5)
    assertTrue("$label max ${values.max()}", values.max() >= 95)
    assertTrue("$label should stay near 50 on average (mean ${values.average()})", abs(values.average() - 50.0) < 5.0)
    val mid = values.count { it in 27..73 }
    assertTrue("$label mid-band count $mid", mid >= 250)
  }

  private fun assertValidRandomisedAppearance(rolled: WidgetAppearance) {
    assertEquals(ColorMode.CUSTOM, rolled.backgroundMode)
    assertEquals(WidgetAppearance.CUSTOM_ACCENT, rolled.accentPreset)
    assertEquals(ColorMode.CUSTOM, rolled.textMode)
    assertTrue(rolled.backgroundHue in AppearanceRandomiser.HUE_RANGE)
    assertTrue(rolled.backgroundLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
    assertTrue(rolled.backgroundOpacity in AppearanceRandomiser.OPACITY_RANGE)
    assertTrue(rolled.accentHue in AppearanceRandomiser.HUE_RANGE)
    assertTrue(rolled.accentLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
    assertTrue(rolled.textHue in AppearanceRandomiser.HUE_RANGE)
    assertTrue(rolled.textLightness in AppearanceRandomiser.LIGHTNESS_RANGE)
    assertEquals(rolled, rolled.sanitized())
  }

  private fun assertTextFloorAndGlyph(rolled: WidgetAppearance) {
    val report = AppearanceRandomiser.readability(rolled)
    assertTrue(report.textMeetsFloor)
    assertTrue(report.minTitleContrast >= AppearanceRandomiser.TEXT_CONTRAST_FLOOR)
    assertTrue(report.minSecondaryContrast >= AppearanceRandomiser.TEXT_CONTRAST_FLOOR)
    assertTrue(report.minControlContrast >= AppearanceRandomiser.TEXT_CONTRAST_FLOOR)
    assertTrue(report.minGlyphContrast >= AppearancePalette.NON_TEXT_THRESHOLD)
    assertTrue(report.glyphPasses)

    for (systemDark in listOf(true, false)) {
      val palette = AppearancePalette.resolve(rolled, systemDark)
      assertTrue(palette.textContrast >= AppearanceRandomiser.TEXT_CONTRAST_FLOOR)
      assertTrue(
        contrastRatio(palette.secondaryArgb, palette.effectiveBgArgb) >=
          AppearanceRandomiser.TEXT_CONTRAST_FLOOR,
      )
      assertTrue(
        contrastRatio(
          palette.titleArgb,
          compositeArgb(palette.titleArgb, 0.12, palette.effectiveBgArgb),
        ) >= AppearanceRandomiser.TEXT_CONTRAST_FLOOR,
      )
      assertTrue(
        contrastRatio(palette.onAccentArgb, palette.accentArgb) >=
          AppearancePalette.NON_TEXT_THRESHOLD,
      )
    }
  }
}
