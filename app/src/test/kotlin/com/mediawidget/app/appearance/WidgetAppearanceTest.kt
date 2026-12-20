package com.mediawidget.app.appearance

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetAppearanceTest {
  @Test
  fun defaultsMatchAcceptedDesign() {
    val d = WidgetAppearance.DEFAULTS
    assertEquals(AppearanceIntensity.SOFT, d.intensity)
    assertEquals(AppearanceTheme.SYSTEM, d.theme)
    assertEquals(ColorMode.AUTO, d.backgroundMode)
    assertEquals(248, d.backgroundHue)
    assertEquals(14, d.backgroundLightness)
    assertEquals(100, d.backgroundOpacity)
    assertEquals(ColorMode.AUTO, d.textMode)
    assertEquals(220, d.textHue)
    assertEquals(92, d.textLightness)
    assertEquals(0, d.accentPreset)
    assertEquals(252, d.accentHue)
    assertEquals(68, d.accentLightness)
  }

  @Test
  fun sanitizedClampsEveryNumericField() {
    val corrupt = WidgetAppearance(
      backgroundHue = 400,
      backgroundLightness = -5,
      backgroundOpacity = 150,
      textHue = -10,
      textLightness = 101,
      accentPreset = 99,
      accentHue = 361,
      accentLightness = -1,
    ).sanitized()
    assertEquals(360, corrupt.backgroundHue)
    assertEquals(0, corrupt.backgroundLightness)
    assertEquals(100, corrupt.backgroundOpacity)
    assertEquals(0, corrupt.textHue)
    assertEquals(100, corrupt.textLightness)
    assertEquals(WidgetAppearance.CUSTOM_ACCENT, corrupt.accentPreset)
    assertEquals(360, corrupt.accentHue)
    assertEquals(0, corrupt.accentLightness)

    assertEquals(0, WidgetAppearance().copy(backgroundHue = -5).sanitized().backgroundHue)
    assertEquals(0, WidgetAppearance().copy(accentPreset = -3).sanitized().accentPreset)
    assertEquals(8, WidgetAppearance().copy(accentPreset = 500).sanitized().accentPreset)
    assertEquals(100, WidgetAppearance().copy(textLightness = 200).sanitized().textLightness)
  }

  @Test
  fun enumParsingFallsBackForUnknownAndLegacyValues() {
    assertEquals(AppearanceIntensity.SOFT, AppearanceIntensity.fromKey(null))
    assertEquals(AppearanceIntensity.SOFT, AppearanceIntensity.fromKey(""))
    assertEquals(AppearanceIntensity.SOFT, AppearanceIntensity.fromKey("unknown"))
    assertEquals(AppearanceIntensity.SOFT, AppearanceIntensity.fromKey("soft"))
    assertEquals(AppearanceIntensity.VIVID, AppearanceIntensity.fromKey("vivid"))

    assertEquals(AppearanceTheme.SYSTEM, AppearanceTheme.fromKey(null))
    assertEquals(AppearanceTheme.SYSTEM, AppearanceTheme.fromKey("neon"))
    assertEquals(AppearanceTheme.LIGHT, AppearanceTheme.fromKey("light"))
    assertEquals(AppearanceTheme.DARK, AppearanceTheme.fromKey("dark"))

    assertEquals(ColorMode.AUTO, ColorMode.fromKey(null))
    assertEquals(ColorMode.AUTO, ColorMode.fromKey("bogus"))
    assertEquals(ColorMode.CUSTOM, ColorMode.fromKey("custom"))
  }

  @Test
  fun prefsCodec_usesDesignKeyNamesAndRoundTripsEveryField() {
    assertEquals("widget_appearance", AppearancePrefsCodec.PREFS_NAME)
    assertEquals("appearance_intensity", AppearancePrefsCodec.KEY_INTENSITY)
    assertEquals("appearance_theme", AppearancePrefsCodec.KEY_THEME)
    assertEquals("appearance_bg_mode", AppearancePrefsCodec.KEY_BG_MODE)
    assertEquals("appearance_bg_hue", AppearancePrefsCodec.KEY_BG_HUE)
    assertEquals("appearance_bg_lightness", AppearancePrefsCodec.KEY_BG_LIGHTNESS)
    assertEquals("appearance_bg_opacity", AppearancePrefsCodec.KEY_BG_OPACITY)
    assertEquals("appearance_text_mode", AppearancePrefsCodec.KEY_TEXT_MODE)
    assertEquals("appearance_text_hue", AppearancePrefsCodec.KEY_TEXT_HUE)
    assertEquals("appearance_text_lightness", AppearancePrefsCodec.KEY_TEXT_LIGHTNESS)
    assertEquals("appearance_accent_preset", AppearancePrefsCodec.KEY_ACCENT_PRESET)
    assertEquals("appearance_accent_hue", AppearancePrefsCodec.KEY_ACCENT_HUE)
    assertEquals("appearance_accent_lightness", AppearancePrefsCodec.KEY_ACCENT_LIGHTNESS)

    val appearance = WidgetAppearance(
      intensity = AppearanceIntensity.VIVID,
      theme = AppearanceTheme.LIGHT,
      backgroundMode = ColorMode.CUSTOM,
      backgroundHue = 38,
      backgroundLightness = 88,
      backgroundOpacity = 55,
      textMode = ColorMode.CUSTOM,
      textHue = 190,
      textLightness = 85,
      accentPreset = 7,
      accentHue = 150,
      accentLightness = 72,
    )
    val encoded = AppearancePrefsCodec.encode(appearance)
    assertEquals("vivid", encoded[AppearancePrefsCodec.KEY_INTENSITY])
    assertEquals("light", encoded[AppearancePrefsCodec.KEY_THEME])
    assertEquals("custom", encoded[AppearancePrefsCodec.KEY_BG_MODE])
    assertEquals("custom", encoded[AppearancePrefsCodec.KEY_TEXT_MODE])
    assertEquals(55, encoded[AppearancePrefsCodec.KEY_BG_OPACITY])
    assertEquals(7, encoded[AppearancePrefsCodec.KEY_ACCENT_PRESET])
    assertEquals(appearance, AppearancePrefsCodec.decode(encoded))
  }

  @Test
  fun prefsCodec_missingIntensityOnLegacyPrefsReadsAsSoft() {
    val legacy = AppearancePrefsCodec.encode(WidgetAppearance.DEFAULTS).toMutableMap()
    legacy.remove(AppearancePrefsCodec.KEY_INTENSITY)
    val decoded = AppearancePrefsCodec.decode(legacy)
    assertEquals(AppearanceIntensity.SOFT, decoded.intensity)
    assertEquals(WidgetAppearance.DEFAULTS, decoded)
    assertEquals(WidgetAppearance.DEFAULTS, AppearancePrefsCodec.decode(emptyMap()))
  }

  @Test
  fun prefsCodec_clampsCorruptValuesAndIgnoresUnknownKeys() {
    val decoded = AppearancePrefsCodec.decode(
      mapOf(
        AppearancePrefsCodec.KEY_INTENSITY to "nonsense",
        AppearancePrefsCodec.KEY_THEME to "neon",
        AppearancePrefsCodec.KEY_BG_MODE to 42,
        AppearancePrefsCodec.KEY_BG_HUE to -5,
        AppearancePrefsCodec.KEY_BG_LIGHTNESS to 400,
        AppearancePrefsCodec.KEY_BG_OPACITY to 150,
        AppearancePrefsCodec.KEY_TEXT_MODE to "custom",
        AppearancePrefsCodec.KEY_TEXT_HUE to "999",
        AppearancePrefsCodec.KEY_TEXT_LIGHTNESS to "not-a-number",
        AppearancePrefsCodec.KEY_ACCENT_PRESET to 99,
        AppearancePrefsCodec.KEY_ACCENT_HUE to 400,
        AppearancePrefsCodec.KEY_ACCENT_LIGHTNESS to -20,
        "unknown_key" to "ignored",
      ),
    )
    assertEquals(AppearanceIntensity.SOFT, decoded.intensity)
    assertEquals(AppearanceTheme.SYSTEM, decoded.theme)
    assertEquals(ColorMode.AUTO, decoded.backgroundMode)
    assertEquals(0, decoded.backgroundHue)
    assertEquals(100, decoded.backgroundLightness)
    assertEquals(100, decoded.backgroundOpacity)
    assertEquals(ColorMode.CUSTOM, decoded.textMode)
    assertEquals(360, decoded.textHue)
    assertEquals(92, decoded.textLightness)
    assertEquals(WidgetAppearance.CUSTOM_ACCENT, decoded.accentPreset)
    assertEquals(360, decoded.accentHue)
    assertEquals(0, decoded.accentLightness)
  }

  @Test
  fun prefsCodec_encodeClampsOutOfRangeValues() {
    val encoded = AppearancePrefsCodec.encode(
      WidgetAppearance(
        backgroundHue = 999,
        backgroundOpacity = -10,
        accentPreset = 99,
        textLightness = 400,
      ),
    )
    assertEquals(360, encoded[AppearancePrefsCodec.KEY_BG_HUE])
    assertEquals(0, encoded[AppearancePrefsCodec.KEY_BG_OPACITY])
    assertEquals(WidgetAppearance.CUSTOM_ACCENT, encoded[AppearancePrefsCodec.KEY_ACCENT_PRESET])
    assertEquals(100, encoded[AppearancePrefsCodec.KEY_TEXT_LIGHTNESS])
  }

  @Test
  fun accentPresetArgbForIntensity() {
    val violet = WidgetAppearance.ACCENT_PRESETS[0]
    assertEquals(0xFF7C5CFF.toInt(), violet.argbFor(AppearanceIntensity.SOFT))
    assertEquals(0xFF684BFB.toInt(), violet.argbFor(AppearanceIntensity.VIVID))
    assertEquals("Violet", accentPresetName(0))
    assertEquals("Custom", accentPresetName(WidgetAppearance.CUSTOM_ACCENT))
  }
}
