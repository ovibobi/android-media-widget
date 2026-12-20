package com.mediawidget.app.appearance

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearancePaletteTest {
  private val defaults = WidgetAppearance.DEFAULTS

  // ---------------------------------------------------------------------------------------------
  // HSL conversion
  // ---------------------------------------------------------------------------------------------

  @Test
  fun hslToRgb_lightnessZeroIsBlackAndOneIsWhite() {
    assertArrayEquals(intArrayOf(0, 0, 0), hslToRgb(210.0, 0.8, 0.0))
    assertArrayEquals(intArrayOf(255, 255, 255), hslToRgb(210.0, 0.8, 1.0))
  }

  @Test
  fun hslToRgb_hueWrapsAt360AndNormalizesNegativeHues() {
    assertArrayEquals(hslToRgb(0.0, 1.0, 0.5), hslToRgb(360.0, 1.0, 0.5))
    assertArrayEquals(hslToRgb(300.0, 1.0, 0.5), hslToRgb(-60.0, 1.0, 0.5))
    assertArrayEquals(hslToRgb(0.0, 1.0, 0.5), hslToRgb(720.0, 1.0, 0.5))
    assertEquals(hslColorInt(360, 0.5, 0.5), hslColorInt(0, 0.5, 0.5))
  }

  @Test
  fun hslToRgb_primariesAtEverySectorBoundary() {
    assertArrayEquals(intArrayOf(255, 0, 0), hslToRgb(0.0, 1.0, 0.5))
    assertArrayEquals(intArrayOf(255, 255, 0), hslToRgb(60.0, 1.0, 0.5))
    assertArrayEquals(intArrayOf(0, 255, 0), hslToRgb(120.0, 1.0, 0.5))
    assertArrayEquals(intArrayOf(0, 255, 255), hslToRgb(180.0, 1.0, 0.5))
    assertArrayEquals(intArrayOf(0, 0, 255), hslToRgb(240.0, 1.0, 0.5))
    assertArrayEquals(intArrayOf(255, 0, 255), hslToRgb(300.0, 1.0, 0.5))
  }

  @Test
  fun hslToRgb_achromaticSaturationZeroProducesGray() {
    assertArrayEquals(intArrayOf(128, 128, 128), hslToRgb(123.0, 0.0, 0.5))
    assertArrayEquals(intArrayOf(64, 64, 64), hslToRgb(250.0, 0.0, 0.25))
  }

  @Test
  fun rgbToHex_formatsOpaqueChannelsUppercase() {
    assertEquals("#14141B", rgbToHex(0xFF14141B.toInt()))
    assertEquals("#7C5CFF", rgbToHex(0xFF7C5CFF.toInt()))
    assertEquals("#000000", rgbToHex(0xFF000000.toInt()))
  }

  // ---------------------------------------------------------------------------------------------
  // WCAG luminance and contrast
  // ---------------------------------------------------------------------------------------------

  @Test
  fun luminance_isZeroForBlackAndOneForWhite() {
    assertEquals(0.0, luminance(0xFF000000.toInt()), 1e-9)
    assertEquals(1.0, luminance(0xFFFFFFFF.toInt()), 1e-9)
  }

  @Test
  fun contrastRatio_blackWhiteIs21AndSymmetric() {
    val black = 0xFF000000.toInt()
    val white = 0xFFFFFFFF.toInt()
    assertEquals(21.0, contrastRatio(black, white), 1e-6)
    assertEquals(
      contrastRatio(0xFF14141B.toInt(), 0xFFF5F5FA.toInt()),
      contrastRatio(0xFFF5F5FA.toInt(), 0xFF14141B.toInt()),
      1e-9,
    )
  }

  @Test
  fun contrastRatio_matchesDesignReferencePairs() {
    // Default dark title 16.9:1, default light title 16.4:1.
    assertEquals(16.9, contrastRatio(0xFFF5F5FA.toInt(), 0xFF14141B.toInt()), 0.15)
    assertEquals(16.4, contrastRatio(0xFF16161D.toInt(), 0xFFF4F4F8.toInt()), 0.15)
    // Custom text good example: #C8E4EA on #213945 -> 9.1:1.
    assertEquals(
      9.1,
      contrastRatio(hslColorInt(190, 0.45, 0.85), hslColorInt(200, 0.36, 0.20)),
      0.2,
    )
  }

  // ---------------------------------------------------------------------------------------------
  // Alpha helpers / derived surfaces
  // ---------------------------------------------------------------------------------------------

  @Test
  fun withAlphaFraction_roundsAlphaChannel() {
    val white = AppearancePalette.WHITE_ARGB
    assertEquals(0, alphaOf(withAlphaFraction(white, 0.0)))
    assertEquals(31, alphaOf(withAlphaFraction(white, 0.12)))
    assertEquals(41, alphaOf(withAlphaFraction(white, 0.16)))
    assertEquals(128, alphaOf(withAlphaFraction(white, 0.5)))
    assertEquals(140, alphaOf(withAlphaFraction(white, 0.55)))
    assertEquals(255, alphaOf(withAlphaFraction(white, 1.0)))
  }

  @Test
  fun opaqueTintColor_forcesOpaqueAlphaAndPreservesRgb() {
    // Regression guard for RemoteViews setColorFilter(SRC_ATOP): alpha-0 tint colors are no-ops
    // that leave white shapes white, so tint colors must always be forced opaque.
    assertEquals(0xFFF5F5FA.toInt(), opaqueTintColor(0x00F5F5FA))
    assertEquals(0xFF7C5CFF.toInt(), opaqueTintColor(0x807C5CFF.toInt()))
    assertEquals(0xFF000000.toInt(), opaqueTintColor(0x00000000))
    assertEquals(0xFFFFFFFF.toInt(), opaqueTintColor(0xFFFFFFFF.toInt()))

    // Palette-derived translucent surfaces keep their RGB; only the alpha channel is stripped for
    // the color filter, while the alpha is still available separately for setImageAlpha.
    val dark = AppearancePalette.resolve(defaults, systemDark = true)
    assertEquals(31, alphaOf(dark.controlBgArgb))
    assertEquals(AppearancePalette.AUTO_LIGHT_TEXT_ARGB, opaqueTintColor(dark.controlBgArgb))
    assertEquals(41, alphaOf(dark.trackArgb))
    assertEquals(AppearancePalette.AUTO_LIGHT_TEXT_ARGB, opaqueTintColor(dark.trackArgb))
    assertEquals(AppearancePalette.AUTO_LIGHT_TEXT_ARGB, opaqueTintColor(dark.titleArgb))
    assertEquals(AppearancePalette.WHITE_ARGB, opaqueTintColor(dark.onAccentArgb))

    // Translucent custom card: RGB is preserved for the filter and opacity stays in cardArgb alpha.
    val translucent = AppearancePalette.resolve(
      defaults.copy(
        theme = AppearanceTheme.DARK,
        backgroundMode = ColorMode.CUSTOM,
        backgroundHue = 285,
        backgroundLightness = 30,
        backgroundOpacity = 55,
      ),
      systemDark = true,
    )
    assertEquals(140, alphaOf(translucent.cardArgb))
    assertEquals(0xFF5A3168.toInt(), opaqueTintColor(translucent.cardArgb))
  }

  @Test
  fun derivedSurfaces_matchDesignTokens() {
    val dark = AppearancePalette.resolve(defaults, systemDark = true)
    assertEquals("#C4C4C9", rgbToHex(dark.secondaryArgb))
    assertEquals(31, alphaOf(dark.controlBgArgb))
    assertEquals(0x00F5F5FA, dark.controlBgArgb and 0x00FFFFFF)
    assertEquals(41, alphaOf(dark.trackArgb))
    assertEquals(
      mixArgb(0xFF14141B.toInt(), 0xFFF5F5FA.toInt(), 0.10),
      dark.artPlaceholderArgb,
    )

    val light = AppearancePalette.resolve(defaults, systemDark = false)
    assertEquals("#47474D", rgbToHex(light.secondaryArgb))
    assertEquals(31, alphaOf(light.controlBgArgb))
    assertEquals(0x0016161D, light.controlBgArgb and 0x00FFFFFF)
    assertEquals(mixArgb(0xFFF4F4F8.toInt(), 0xFF16161D.toInt(), 0.10), light.artPlaceholderArgb)
  }

  // ---------------------------------------------------------------------------------------------
  // Theme resolution and auto text polarity
  // ---------------------------------------------------------------------------------------------

  @Test
  fun defaultThemeSystemResolvesFromDeviceDarkMode() {
    val dark = AppearancePalette.resolve(defaults, systemDark = true)
    assertEquals(AppearanceTheme.DARK, dark.resolvedTheme)
    assertEquals("#14141B", rgbToHex(dark.cardArgb))
    assertEquals(255, alphaOf(dark.cardArgb))
    assertEquals("#F5F5FA", rgbToHex(dark.titleArgb))
    assertEquals("#7C5CFF", rgbToHex(dark.accentArgb))
    assertTrue(dark.autoTextIsLight)
    assertTrue(dark.textContrast > 16.0)

    val light = AppearancePalette.resolve(defaults, systemDark = false)
    assertEquals(AppearanceTheme.LIGHT, light.resolvedTheme)
    assertEquals("#F4F4F8", rgbToHex(light.cardArgb))
    assertEquals("#16161D", rgbToHex(light.titleArgb))
    assertFalse(light.autoTextIsLight)
    assertTrue(light.textContrast > 16.0)
  }

  @Test
  fun explicitThemeOverridesDeviceDarkMode() {
    val lightOnDarkDevice =
      AppearancePalette.resolve(defaults.copy(theme = AppearanceTheme.LIGHT), systemDark = true)
    assertEquals(AppearanceTheme.LIGHT, lightOnDarkDevice.resolvedTheme)
    assertEquals("#F4F4F8", rgbToHex(lightOnDarkDevice.cardArgb))
    assertEquals("#16161D", rgbToHex(lightOnDarkDevice.titleArgb))

    val darkOnLightDevice =
      AppearancePalette.resolve(defaults.copy(theme = AppearanceTheme.DARK), systemDark = false)
    assertEquals(AppearanceTheme.DARK, darkOnLightDevice.resolvedTheme)
    assertEquals("#14141B", rgbToHex(darkOnLightDevice.cardArgb))
    assertEquals("#F5F5FA", rgbToHex(darkOnLightDevice.titleArgb))
  }

  @Test
  fun autoTextPolarity_switchesAtLuminanceThreshold019() {
    assertTrue(autoTextIsLightForLuminance(0.0))
    assertTrue(autoTextIsLightForLuminance(0.1899))
    assertFalse(autoTextIsLightForLuminance(0.19))
    assertFalse(autoTextIsLightForLuminance(0.907))
  }

  @Test
  fun autoText_customDarkAndLightBackgroundsPickHigherContrastCandidate() {
    // Soft dark indigo seed HSL(248,36%,14%) = #1A1731 -> light text.
    val darkCustom = AppearancePalette.resolve(
      defaults.copy(backgroundMode = ColorMode.CUSTOM),
      systemDark = true,
    )
    assertEquals("#1A1731", rgbToHex(darkCustom.rawBgArgb))
    assertEquals("#1A1731", rgbToHex(darkCustom.effectiveBgArgb))
    assertEquals("#F5F5FA", rgbToHex(darkCustom.titleArgb))
    assertTrue(darkCustom.autoTextIsLight)
    val darkLightAlt = contrastRatio(AppearancePalette.AUTO_LIGHT_TEXT_ARGB, darkCustom.effectiveBgArgb)
    val darkDarkAlt = contrastRatio(AppearancePalette.AUTO_DARK_TEXT_ARGB, darkCustom.effectiveBgArgb)
    assertEquals(maxOf(darkLightAlt, darkDarkAlt), darkCustom.textContrast, 1e-9)

    // Light warm background HSL(38,36%,88%) = #EBE3D5 -> dark text.
    val warmCustom = AppearancePalette.resolve(
      defaults.copy(
        theme = AppearanceTheme.LIGHT,
        backgroundMode = ColorMode.CUSTOM,
        backgroundHue = 38,
        backgroundLightness = 88,
      ),
      systemDark = false,
    )
    assertEquals("#EBE3D5", rgbToHex(warmCustom.effectiveBgArgb))
    assertEquals("#16161D", rgbToHex(warmCustom.titleArgb))
    assertFalse(warmCustom.autoTextIsLight)
    val warmLightAlt = contrastRatio(AppearancePalette.AUTO_LIGHT_TEXT_ARGB, warmCustom.effectiveBgArgb)
    val warmDarkAlt = contrastRatio(AppearancePalette.AUTO_DARK_TEXT_ARGB, warmCustom.effectiveBgArgb)
    assertEquals(maxOf(warmLightAlt, warmDarkAlt), warmCustom.textContrast, 1e-9)
  }

  // ---------------------------------------------------------------------------------------------
  // Background opacity / effective background
  // ---------------------------------------------------------------------------------------------

  @Test
  fun backgroundOpacity_alphaChannelAndEffectiveComposite() {
    // Design example: HSL(285,36%,30%) = #5A3168 at 55% over #14141B -> effective #3B2445.
    val blended = AppearancePalette.resolve(
      defaults.copy(
        backgroundMode = ColorMode.CUSTOM,
        backgroundHue = 285,
        backgroundLightness = 30,
        backgroundOpacity = 55,
      ),
      systemDark = true,
    )
    assertEquals("#5A3168", rgbToHex(blended.rawBgArgb))
    assertEquals(140, alphaOf(blended.cardArgb)) // round(55 / 100 * 255)
    assertEquals("#3B2445", rgbToHex(blended.effectiveBgArgb))
    assertEquals(255, alphaOf(blended.effectiveBgArgb))
    assertTrue(blended.autoTextIsLight)
    assertTrue(blended.textContrast > 12.0)
  }

  @Test
  fun backgroundOpacity_zeroFallsBackToAnchorCardAndAutoPolarity() {
    val transparentDark = AppearancePalette.resolve(
      defaults.copy(
        theme = AppearanceTheme.DARK,
        backgroundMode = ColorMode.CUSTOM,
        backgroundHue = 38,
        backgroundLightness = 88,
        backgroundOpacity = 0,
      ),
      systemDark = true,
    )
    assertEquals(0, alphaOf(transparentDark.cardArgb))
    assertEquals("#14141B", rgbToHex(transparentDark.effectiveBgArgb))
    assertTrue(transparentDark.autoTextIsLight)
    assertEquals("#F5F5FA", rgbToHex(transparentDark.titleArgb))

    val transparentLight = AppearancePalette.resolve(
      defaults.copy(
        theme = AppearanceTheme.LIGHT,
        backgroundMode = ColorMode.CUSTOM,
        backgroundHue = 248,
        backgroundLightness = 14,
        backgroundOpacity = 0,
      ),
      systemDark = false,
    )
    assertEquals(0, alphaOf(transparentLight.cardArgb))
    assertEquals("#F4F4F8", rgbToHex(transparentLight.effectiveBgArgb))
    assertFalse(transparentLight.autoTextIsLight)
    assertEquals("#16161D", rgbToHex(transparentLight.titleArgb))
  }

  @Test
  fun backgroundAuto_ignoresStoredCustomValuesAndStaysOpaque() {
    val autoWithCustomValues = AppearancePalette.resolve(
      defaults.copy(
        backgroundMode = ColorMode.AUTO,
        backgroundHue = 120,
        backgroundLightness = 90,
        backgroundOpacity = 10,
      ),
      systemDark = true,
    )
    assertEquals("#14141B", rgbToHex(autoWithCustomValues.cardArgb))
    assertEquals(255, alphaOf(autoWithCustomValues.cardArgb))
    assertEquals("#14141B", rgbToHex(autoWithCustomValues.effectiveBgArgb))
    assertEquals("#14141B", rgbToHex(autoWithCustomValues.rawBgArgb))
  }

  // ---------------------------------------------------------------------------------------------
  // Soft / Vivid saturation
  // ---------------------------------------------------------------------------------------------

  @Test
  fun softAndVividSaturationConstantsAreExact() {
    assertEquals(defaults.intensity, AppearanceIntensity.SOFT)
    val soft = WidgetAppearance.saturationFor(AppearanceIntensity.SOFT)
    assertEquals(0.36, soft.background, 0.0)
    assertEquals(0.45, soft.text, 0.0)
    assertEquals(0.85, soft.accent, 0.0)
    val vivid = WidgetAppearance.saturationFor(AppearanceIntensity.VIVID)
    assertEquals(0.60, vivid.background, 0.0)
    assertEquals(0.70, vivid.text, 0.0)
    assertEquals(0.96, vivid.accent, 0.0)
  }

  @Test
  fun softAndVividDefaultSeedsMatchDesignValues() {
    val softBg = AppearancePalette.resolve(
      defaults.copy(backgroundMode = ColorMode.CUSTOM),
      systemDark = true,
    )
    assertEquals("#1A1731", rgbToHex(softBg.rawBgArgb))

    val softText = AppearancePalette.resolve(
      defaults.copy(textMode = ColorMode.CUSTOM),
      systemDark = true,
    )
    assertEquals("#E1E8F4", rgbToHex(softText.titleArgb))

    val softAccent = AppearancePalette.resolve(
      defaults.copy(accentPreset = WidgetAppearance.CUSTOM_ACCENT),
      systemDark = true,
    )
    assertEquals("#8468F3", rgbToHex(softAccent.accentArgb))
    assertEquals("Custom", softAccent.accentName)

    val vivid = defaults.copy(
      intensity = AppearanceIntensity.VIVID,
      backgroundMode = ColorMode.CUSTOM,
      textMode = ColorMode.CUSTOM,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
    )
    val vividPalette = AppearancePalette.resolve(vivid, systemDark = true)
    assertEquals("#140E39", rgbToHex(vividPalette.rawBgArgb))
    assertEquals("#DCE6F9", rgbToHex(vividPalette.titleArgb))
    assertEquals("#7E5FFC", rgbToHex(vividPalette.accentArgb))
  }

  @Test
  fun vividChangesOnlySaturationForSameHueLightnessAndOpacity() {
    val base = WidgetAppearance(
      intensity = AppearanceIntensity.SOFT,
      theme = AppearanceTheme.DARK,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 248,
      backgroundLightness = 14,
      backgroundOpacity = 80,
      textMode = ColorMode.CUSTOM,
      textHue = 220,
      textLightness = 92,
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = 252,
      accentLightness = 68,
    )
    val vivid = base.copy(intensity = AppearanceIntensity.VIVID)

    // Toggling intensity never mutates hue/lightness/opacity inputs.
    assertEquals(base, vivid.copy(intensity = AppearanceIntensity.SOFT))

    val softPalette = AppearancePalette.resolve(base, systemDark = true)
    val vividPalette = AppearancePalette.resolve(vivid, systemDark = true)
    assertNotEquals(softPalette.rawBgArgb, vividPalette.rawBgArgb)
    assertNotEquals(softPalette.titleArgb, vividPalette.titleArgb)
    assertNotEquals(softPalette.accentArgb, vividPalette.accentArgb)
    assertEquals(alphaOf(softPalette.cardArgb), alphaOf(vividPalette.cardArgb))
    assertEquals(alphaOf(softPalette.cardArgb), 204) // round(0.80 * 255)
    assertEquals("#140E39", rgbToHex(vividPalette.rawBgArgb))
  }

  @Test
  fun vividWarmBackgroundFlipsAutoTextToDark() {
    val vividWarm = defaults.copy(
      intensity = AppearanceIntensity.VIVID,
      theme = AppearanceTheme.LIGHT,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 38,
      backgroundLightness = 88,
    )
    val palette = AppearancePalette.resolve(vividWarm, systemDark = false)
    assertEquals("#F3E5CE", rgbToHex(palette.effectiveBgArgb))
    assertFalse(palette.autoTextIsLight)
    assertEquals("#16161D", rgbToHex(palette.titleArgb))
    assertTrue(palette.textContrast > 14.0)
  }

  @Test
  fun contrastGuardLevels_matchThresholdsInBothIntensities() {
    // Boundary helper: GOOD >= 4.5, WARN >= 3.0, LOW < 3.0.
    assertEquals(ContrastLevel.GOOD, contrastLevelFor(4.5))
    assertEquals(ContrastLevel.WARN, contrastLevelFor(4.49))
    assertEquals(ContrastLevel.WARN, contrastLevelFor(3.0))
    assertEquals(ContrastLevel.LOW, contrastLevelFor(2.99))

    // Soft custom text examples from the design.
    val good = WidgetAppearance(
      intensity = AppearanceIntensity.SOFT,
      theme = AppearanceTheme.DARK,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 200,
      backgroundLightness = 20,
      textMode = ColorMode.CUSTOM,
      textHue = 190,
      textLightness = 85,
    )
    val goodPalette = AppearancePalette.resolve(good, systemDark = true)
    assertEquals("#213945", rgbToHex(goodPalette.rawBgArgb))
    assertEquals("#C8E4EA", rgbToHex(goodPalette.titleArgb))
    assertEquals(9.1, goodPalette.textContrast, 0.25)
    assertEquals(ContrastLevel.GOOD, goodPalette.contrastLevel)

    val warn = WidgetAppearance(
      intensity = AppearanceIntensity.SOFT,
      theme = AppearanceTheme.DARK,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 250,
      backgroundLightness = 22,
      textMode = ColorMode.CUSTOM,
      textHue = 250,
      textLightness = 61,
    )
    val warnPalette = AppearancePalette.resolve(warn, systemDark = true)
    assertEquals("#2B244C", rgbToHex(warnPalette.rawBgArgb))
    assertEquals("#7E6FC8", rgbToHex(warnPalette.titleArgb))
    assertEquals(3.4, warnPalette.textContrast, 0.2)
    assertEquals(ContrastLevel.WARN, warnPalette.contrastLevel)

    val lowPalette = AppearancePalette.resolve(warn.copy(textLightness = 40), systemDark = true)
    assertEquals(ContrastLevel.LOW, lowPalette.contrastLevel)
    assertTrue(lowPalette.textContrast < 3.0)

    // Vivid guard example: bg #22165A, text #7863E3 -> 3.5:1 WARN.
    val vividWarn = WidgetAppearance(
      intensity = AppearanceIntensity.VIVID,
      theme = AppearanceTheme.DARK,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 250,
      backgroundLightness = 22,
      backgroundOpacity = 100,
      textMode = ColorMode.CUSTOM,
      textHue = 250,
      textLightness = 64,
    )
    val vividWarnPalette = AppearancePalette.resolve(vividWarn, systemDark = true)
    assertEquals("#22165A", rgbToHex(vividWarnPalette.rawBgArgb))
    assertEquals("#7863E3", rgbToHex(vividWarnPalette.titleArgb))
    assertEquals(3.5, vividWarnPalette.textContrast, 0.2)
    assertEquals(ContrastLevel.WARN, vividWarnPalette.contrastLevel)

    val vividLowPalette =
      AppearancePalette.resolve(vividWarn.copy(textLightness = 45), systemDark = true)
    assertEquals(ContrastLevel.LOW, vividLowPalette.contrastLevel)
  }

  @Test
  fun autoTextModeAlwaysReportsGoodGuardLevel() {
    val palette = AppearancePalette.resolve(
      defaults.copy(
        backgroundMode = ColorMode.CUSTOM,
        backgroundHue = 250,
        backgroundLightness = 22,
        textMode = ColorMode.AUTO,
      ),
      systemDark = true,
    )
    assertEquals(ContrastLevel.GOOD, palette.contrastLevel)
    assertEquals(AppearancePalette.AUTO_LIGHT_TEXT_ARGB, palette.titleArgb)
  }

  // ---------------------------------------------------------------------------------------------
  // Accent presets, custom accent and glyph auto-ink
  // ---------------------------------------------------------------------------------------------

  @Test
  fun accentPresets_matchCuratedSoftAndVividValues() {
    assertEquals(8, WidgetAppearance.ACCENT_PRESETS.size)
    val expectedSoft = listOf(
      "#7C5CFF", "#3B82F6", "#0D9488", "#16A34A",
      "#CC7A00", "#E5533D", "#D946A8", "#64748B",
    )
    val expectedVivid = listOf(
      "#684BFB", "#0F71F0", "#009985", "#079D34",
      "#D06A00", "#F2482F", "#E83A9B", "#4F6FE8",
    )
    expectedSoft.forEachIndexed { index, hex ->
      assertEquals(hex, rgbToHex(WidgetAppearance.ACCENT_PRESETS[index].softArgb))
    }
    expectedVivid.forEachIndexed { index, hex ->
      assertEquals(hex, rgbToHex(WidgetAppearance.ACCENT_PRESETS[index].vividArgb))
    }
    assertEquals("Violet", WidgetAppearance.ACCENT_PRESETS[0].name)
    assertEquals("Slate", WidgetAppearance.ACCENT_PRESETS[7].name)
    assertEquals("#7C5CFF", rgbToHex(presetArgb(0, AppearanceIntensity.SOFT)))
    assertEquals("#684BFB", rgbToHex(presetArgb(0, AppearanceIntensity.VIVID)))

    val softDefault = AppearancePalette.resolve(defaults, systemDark = true)
    assertEquals("#7C5CFF", rgbToHex(softDefault.accentArgb))
    assertEquals("Violet", softDefault.accentName)
    val vividDefault = AppearancePalette.resolve(
      defaults.copy(intensity = AppearanceIntensity.VIVID),
      systemDark = true,
    )
    assertEquals("#684BFB", rgbToHex(vividDefault.accentArgb))
  }

  @Test
  fun allPresetsClearThreeToOneAgainstBothCardsAndWhiteGlyph() {
    for (intensity in AppearanceIntensity.entries) {
      for (index in 0 until WidgetAppearance.ACCENT_PRESETS.size) {
        val palette = AppearancePalette.resolve(
          defaults.copy(intensity = intensity, accentPreset = index),
          systemDark = true,
        )
        assertTrue(
          "$intensity preset $index vs dark card",
          contrastRatio(palette.accentArgb, AppearancePalette.DARK_CARD_ARGB) >= 3.0,
        )
        assertTrue(
          "$intensity preset $index vs light card",
          contrastRatio(palette.accentArgb, AppearancePalette.LIGHT_CARD_ARGB) >= 3.0,
        )
        assertTrue(
          "$intensity preset $index vs white glyph",
          contrastRatio(palette.accentArgb, AppearancePalette.WHITE_ARGB) >= 3.0,
        )
        assertEquals(AppearancePalette.WHITE_ARGB, palette.onAccentArgb)
      }
    }
  }

  @Test
  fun customAccentGlyphAutoInkFlipsToDarkInkOnPaleAccents() {
    val softMint = AppearancePalette.resolve(
      defaults.copy(
        intensity = AppearanceIntensity.SOFT,
        accentPreset = WidgetAppearance.CUSTOM_ACCENT,
        accentHue = 150,
        accentLightness = 72,
      ),
      systemDark = true,
    )
    assertEquals("#7BF4B8", rgbToHex(softMint.accentArgb))
    assertEquals(AppearancePalette.INK_ARGB, softMint.onAccentArgb)
    assertTrue(contrastRatio(softMint.accentArgb, AppearancePalette.WHITE_ARGB) < 3.0)
    assertTrue(contrastRatio(softMint.accentArgb, AppearancePalette.INK_ARGB) > 10.0)

    val vividMint = AppearancePalette.resolve(
      defaults.copy(
        intensity = AppearanceIntensity.VIVID,
        accentPreset = WidgetAppearance.CUSTOM_ACCENT,
        accentHue = 150,
        accentLightness = 72,
      ),
      systemDark = true,
    )
    assertEquals("#73FCB8", rgbToHex(vividMint.accentArgb))
    assertEquals(AppearancePalette.INK_ARGB, vividMint.onAccentArgb)

    // Pure white or very pale accents also use dark ink; 3:1 boundary uses white.
    assertEquals(AppearancePalette.INK_ARGB, onAccentColorFor(AppearancePalette.WHITE_ARGB))
    assertEquals(AppearancePalette.INK_ARGB, onAccentColorFor(0xFFCCCCCC.toInt()))
    assertEquals(AppearancePalette.WHITE_ARGB, onAccentColorFor(0xFF7C5CFF.toInt()))
  }

  @Test
  fun accentNoteAppearsOnlyForLowContrastCustomAccent() {
    val closeToCard = defaults.copy(
      accentPreset = WidgetAppearance.CUSTOM_ACCENT,
      accentHue = 248,
      accentLightness = 14,
    )
    val palette = AppearancePalette.resolve(closeToCard, systemDark = true)
    assertTrue(palette.accentContrast < 3.0)
    assertTrue(palette.accentNote)

    val preset = AppearancePalette.resolve(defaults, systemDark = true)
    assertFalse(preset.accentNote)
    assertTrue(preset.accentContrast >= 3.0)

    val vividMint = AppearancePalette.resolve(
      defaults.copy(
        accentPreset = WidgetAppearance.CUSTOM_ACCENT,
        accentHue = 150,
        accentLightness = 72,
      ),
      systemDark = true,
    )
    assertTrue(vividMint.accentContrast >= 3.0)
    assertFalse(vividMint.accentNote)
  }

  @Test
  fun resolveSanitizesOutOfRangeInputs() {
    val corrupt = WidgetAppearance(
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 400,
      backgroundLightness = 150,
      backgroundOpacity = -20,
      textHue = -5,
      textLightness = 999,
      accentPreset = 99,
      accentHue = 999,
      accentLightness = -5,
    )
    val sanitized = corrupt.sanitized()
    assertEquals(
      AppearancePalette.resolve(sanitized, systemDark = true),
      AppearancePalette.resolve(corrupt, systemDark = true),
    )
    // Hue 360 wraps to hue 0.
    assertEquals(
      AppearancePalette.resolve(defaults.copy(backgroundMode = ColorMode.CUSTOM, backgroundHue = 0), true),
      AppearancePalette.resolve(defaults.copy(backgroundMode = ColorMode.CUSTOM, backgroundHue = 360), true),
    )
  }
}
