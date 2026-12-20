package com.mediawidget.app.appearance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceStateTest {
  private val defaults = WidgetAppearance.DEFAULTS
  private val coralLight = WidgetAppearance(
    intensity = AppearanceIntensity.VIVID,
    theme = AppearanceTheme.LIGHT,
    accentPreset = 5,
    backgroundMode = ColorMode.CUSTOM,
    backgroundHue = 285,
    backgroundLightness = 30,
    backgroundOpacity = 55,
  )

  // ---------------------------------------------------------------------------------------------
  // Per-widget preference codec
  // ---------------------------------------------------------------------------------------------

  @Test
  fun prefsCodec_widgetKeysAreNamespacedAndRoundTrip() {
    assertEquals("widget_42_appearance_theme", AppearancePrefsCodec.widgetKey(42, AppearancePrefsCodec.KEY_THEME))
    assertEquals("widget_7_appearance_accent_preset", AppearancePrefsCodec.widgetKey(7, AppearancePrefsCodec.KEY_ACCENT_PRESET))
    val keys = AppearancePrefsCodec.widgetKeys(42)
    assertEquals(12, keys.size)
    assertTrue(keys.contains("widget_42_appearance_theme"))
    assertTrue(keys.contains("widget_42_appearance_accent_lightness"))

    val encoded = AppearancePrefsCodec.encodeWidget(42, coralLight)
    assertEquals("vivid", encoded["widget_42_appearance_intensity"])
    assertEquals("light", encoded["widget_42_appearance_theme"])
    assertEquals("custom", encoded["widget_42_appearance_bg_mode"])
    assertEquals(55, encoded["widget_42_appearance_bg_opacity"])
    assertEquals(5, encoded["widget_42_appearance_accent_preset"])
    assertEquals(coralLight, AppearancePrefsCodec.decodeWidget(42, encoded))
    // The app-default encoder stays unprefixed and unchanged.
    assertTrue(AppearancePrefsCodec.encode(coralLight).containsKey(AppearancePrefsCodec.KEY_THEME))
    assertFalse(AppearancePrefsCodec.encode(coralLight).keys.any { it.startsWith("widget_") })
  }

  @Test
  fun prefsCodec_decodeWidget_clampsCorruptValuesAndDefaultsMissingFields() {
    assertEquals(defaults, AppearancePrefsCodec.decodeWidget(9, emptyMap()))
    val decoded = AppearancePrefsCodec.decodeWidget(
      9,
      mapOf(
        "widget_9_appearance_theme" to "neon",
        "widget_9_appearance_bg_hue" to 999,
        "widget_9_appearance_bg_opacity" to -20,
        "widget_9_appearance_text_mode" to "custom",
        "widget_9_appearance_accent_preset" to 99,
        "widget_9_appearance_accent_lightness" to "bad",
      ),
    )
    assertEquals(AppearanceTheme.SYSTEM, decoded.theme)
    assertEquals(360, decoded.backgroundHue)
    assertEquals(0, decoded.backgroundOpacity)
    assertEquals(ColorMode.CUSTOM, decoded.textMode)
    assertEquals(WidgetAppearance.CUSTOM_ACCENT, decoded.accentPreset)
    assertEquals(defaults.accentLightness, decoded.accentLightness)
  }

  @Test
  fun prefsCodec_widgetIds_ignoreUnknownAndMalformedKeys() {
    val values = mapOf(
      "appearance_theme" to "dark",
      "widget_12_appearance_theme" to "light",
      "widget_13_appearance_unknown_field" to "ignored",
      "widget_abc_appearance_theme" to "dark",
      "widget__appearance_theme" to "dark",
      "widget_14_appearance_bg_opacity" to 70,
    )
    assertEquals(setOf(12, 14), AppearancePrefsCodec.widgetIds(values))
  }

  @Test
  fun prefsCodec_decodeState_treatsLegacyGlobalStoreAsAppDefaultAndReadsWidgetEntries() {
    val legacyDefault = WidgetAppearance(
      intensity = AppearanceIntensity.SOFT,
      theme = AppearanceTheme.DARK,
      accentPreset = 1,
    )
    val widgetEntry = coralLight.copy(theme = AppearanceTheme.DARK)
    val values = buildMap<String, Any?> {
      putAll(AppearancePrefsCodec.encode(legacyDefault))
      putAll(AppearancePrefsCodec.encodeWidget(7, widgetEntry))
      put("unknown_key", "ignored")
      put("widget_abc_appearance_theme", "light")
    }
    val state = AppearancePrefsCodec.decodeState(values)
    assertEquals(legacyDefault, state.appDefault)
    assertEquals(setOf(7), state.widgets.keys)
    assertEquals(widgetEntry, state.widgets[7])

    // Legacy-only preferences migrate cleanly: app default is the old global look, no widget entries.
    val legacyOnly = AppearancePrefsCodec.decodeState(AppearancePrefsCodec.encode(legacyDefault))
    assertEquals(legacyDefault, legacyOnly.appDefault)
    assertTrue(legacyOnly.widgets.isEmpty())
    assertEquals(legacyOnly.appDefault, legacyOnly.appearanceFor(1))
  }

  @Test
  fun prefsCodec_removingAllWidgetKeysCleansEntry() {
    val values = AppearancePrefsCodec.encodeWidget(5, coralLight).toMutableMap<String, Any?>()
    assertEquals(setOf(5), AppearancePrefsCodec.widgetIds(values))
    AppearancePrefsCodec.widgetKeys(5).forEach { values.remove(it) }
    assertTrue(AppearancePrefsCodec.widgetIds(values).isEmpty())
    val state = AppearancePrefsCodec.decodeState(values)
    assertFalse(state.hasWidgetEntry(5))
    assertEquals(state.appDefault, state.appearanceFor(5))
  }

  // ---------------------------------------------------------------------------------------------
  // App default vs per-widget behavior
  // ---------------------------------------------------------------------------------------------

  @Test
  fun state_fallsBackToAppDefaultCopyOnAddAndRemove() {
    val state = AppearanceState(appDefault = coralLight.sanitized())
    assertEquals(coralLight.sanitized(), state.appearanceFor(10))
    assertFalse(state.hasWidgetEntry(10))

    val added = state.withWidgetUsingAppDefault(10)
    assertTrue(added.hasWidgetEntry(10))
    assertEquals(coralLight.sanitized(), added.appearanceFor(10))

    val removed = added.withoutWidget(10)
    assertFalse(removed.hasWidgetEntry(10))
    assertEquals(removed.appDefault, removed.appearanceFor(10))
  }

  @Test
  fun updatingAppDefault_seedsExistingWidgetsWithOldDefaultSoTheyKeepLook() {
    val oldDefault = WidgetAppearance(theme = AppearanceTheme.DARK, accentPreset = 5, intensity = AppearanceIntensity.SOFT)
    val newDefault = WidgetAppearance(theme = AppearanceTheme.LIGHT, accentPreset = 0, intensity = AppearanceIntensity.VIVID)
    var state = AppearanceState(appDefault = oldDefault)
    // Existing placed widget 10 has no explicit entry yet: it currently resolves to the old default.
    assertEquals(oldDefault, state.appearanceFor(10))

    state = state.withAppDefault(newDefault, keepExistingWidgetIds = listOf(10, AppWidgetManagerIds.INVALID))
    // Existing widget must keep its old look and now owns a copy so later default edits cannot change it.
    assertEquals(oldDefault, state.appearanceFor(10))
    assertTrue(state.hasWidgetEntry(10))
    assertFalse(state.hasWidgetEntry(-1))
    // A new widget added after the default edit inherits the new app default.
    assertEquals(newDefault, state.appearanceFor(11))
    // Done in the new widget's config saves its own copy of the current app default.
    state = state.withWidgetUsingAppDefault(11)
    assertTrue(state.hasWidgetEntry(11))
    assertEquals(newDefault, state.appearanceFor(11))

    // A later app-default edit must not change either existing widget.
    val newerDefault = WidgetAppearance(theme = AppearanceTheme.SYSTEM, accentPreset = 2)
    state = state.withAppDefault(newerDefault, keepExistingWidgetIds = listOf(10, 11))
    assertEquals(oldDefault, state.appearanceFor(10))
    assertEquals(newDefault, state.appearanceFor(11))
    // Unseeded fallback widgets (not placed before the edit) resolve the new default.
    assertEquals(newerDefault, state.appearanceFor(12))
  }

  @Test
  fun appDefaultReset_keepsExistingWidgetsAndSeedsUnseededOnes() {
    val oldDefault = WidgetAppearance(theme = AppearanceTheme.LIGHT, accentPreset = 5, intensity = AppearanceIntensity.VIVID)
    val ownWidget = WidgetAppearance(theme = AppearanceTheme.DARK, accentPreset = 3)
    val state = AppearanceState(
      appDefault = oldDefault,
      widgets = mapOf(5 to ownWidget, 6 to oldDefault),
    )
    val reset = state.withDefaultReset(keepExistingWidgetIds = listOf(5, 6, 10))
    assertEquals(WidgetAppearance.DEFAULTS, reset.appDefault)
    assertEquals(ownWidget, reset.appearanceFor(5))
    assertEquals(oldDefault, reset.appearanceFor(6))
    // Id 10 existed on the home screen without an entry: it keeps the pre-reset default look.
    assertTrue(reset.hasWidgetEntry(10))
    assertEquals(oldDefault, reset.appearanceFor(10))
    // New widgets resolve the reset default.
    assertEquals(WidgetAppearance.DEFAULTS, reset.appearanceFor(77))
  }

  @Test
  fun widgetEntriesAreSanitizedAndResolveToIndependentPalettes() {
    val appDefault = WidgetAppearance.DEFAULTS
    val state = AppearanceState(
      appDefault = appDefault,
      widgets = mapOf(
        1 to WidgetAppearance(
          theme = AppearanceTheme.LIGHT,
          intensity = AppearanceIntensity.VIVID,
          accentPreset = 2,
          backgroundMode = ColorMode.CUSTOM,
          backgroundHue = 999,
          backgroundOpacity = -50,
        ),
      ),
    )
    val widgetAppearance = state.appearanceFor(1)
    assertEquals(360, widgetAppearance.backgroundHue)
    assertEquals(0, widgetAppearance.backgroundOpacity)

    val defaultPalette = AppearancePalette.resolveForWidget(state, appWidgetId = 2, systemDark = true)
    val widgetPalette = AppearancePalette.resolveForWidget(state, appWidgetId = 1, systemDark = true)
    assertEquals(AppearanceTheme.DARK, defaultPalette.resolvedTheme)
    assertEquals(AppearanceTheme.LIGHT, widgetPalette.resolvedTheme)
    assertEquals("#7C5CFF", rgbToHex(defaultPalette.accentArgb))
    assertNotEquals(rgbToHex(defaultPalette.accentArgb), rgbToHex(widgetPalette.accentArgb))
    assertNotEquals(rgbToHex(defaultPalette.cardArgb), rgbToHex(widgetPalette.cardArgb))
    assertEquals(0, alphaOf(widgetPalette.cardArgb))
  }

  @Test
  fun appearanceSummary_matchesDesignExamples() {
    assertEquals("Dark \u00B7 Soft \u00B7 Violet", appearanceSummary(defaults, systemDark = true))
    assertEquals("Light \u00B7 Soft \u00B7 Violet", appearanceSummary(defaults, systemDark = false))
    assertEquals(
      "Dark \u00B7 Soft \u00B7 Violet",
      appearanceSummary(defaults.copy(theme = AppearanceTheme.DARK), systemDark = false),
    )
    assertEquals(
      "Light \u00B7 Vivid \u00B7 Teal",
      appearanceSummary(
        defaults.copy(theme = AppearanceTheme.LIGHT, intensity = AppearanceIntensity.VIVID, accentPreset = 2),
        systemDark = true,
      ),
    )
    assertEquals(
      "Dark \u00B7 Vivid \u00B7 Custom accent",
      appearanceSummary(
        defaults.copy(
          theme = AppearanceTheme.DARK,
          intensity = AppearanceIntensity.VIVID,
          accentPreset = WidgetAppearance.CUSTOM_ACCENT,
        ),
        systemDark = false,
      ),
    )
    // Out-of-range presets are sanitized to Custom accent in the summary.
    assertEquals(
      "Light \u00B7 Soft \u00B7 Custom accent",
      appearanceSummary(defaults.copy(theme = AppearanceTheme.LIGHT, accentPreset = 99), systemDark = true),
    )
  }

  @Test
  fun systemThemeWidgetsFlipWithSystemDarkWhileExplicitWidgetsStayPut() {
    val state = AppearanceState(
      appDefault = WidgetAppearance.DEFAULTS,
      widgets = mapOf(
        1 to WidgetAppearance.DEFAULTS, // System / Soft / Auto / Auto / Violet
        2 to WidgetAppearance.DEFAULTS.copy(theme = AppearanceTheme.LIGHT, accentPreset = 0),
        3 to WidgetAppearance.DEFAULTS.copy(theme = AppearanceTheme.DARK, accentPreset = 0),
      ),
    )

    val systemLight = AppearancePalette.resolveForWidget(state, 1, systemDark = false)
    val systemDark = AppearancePalette.resolveForWidget(state, 1, systemDark = true)
    assertEquals(AppearanceTheme.LIGHT, systemLight.resolvedTheme)
    assertEquals(AppearanceTheme.DARK, systemDark.resolvedTheme)
    assertEquals("#F4F4F8", rgbToHex(systemLight.cardArgb))
    assertEquals("#14141B", rgbToHex(systemDark.cardArgb))
    assertEquals("#16161D", rgbToHex(systemLight.titleArgb))
    assertEquals("#F5F5FA", rgbToHex(systemDark.titleArgb))
    assertEquals(31, alphaOf(systemLight.controlBgArgb))
    assertEquals(0x0016161D, systemLight.controlBgArgb and 0x00FFFFFF)
    assertEquals(0x00F5F5FA, systemDark.controlBgArgb and 0x00FFFFFF)
    assertEquals(41, alphaOf(systemLight.trackArgb))
    assertEquals(0x00F5F5FA, systemDark.trackArgb and 0x00FFFFFF)
    assertEquals(AppearancePalette.WHITE_ARGB, systemDark.onAccentArgb)
    assertNotEquals(rgbToHex(systemLight.secondaryArgb), rgbToHex(systemDark.secondaryArgb))

    // Explicit Light / Dark widgets ignore the device System setting.
    val lightOnDark = AppearancePalette.resolveForWidget(state, 2, systemDark = true)
    val lightOnLight = AppearancePalette.resolveForWidget(state, 2, systemDark = false)
    assertEquals(lightOnLight, lightOnDark)
    val darkOnLight = AppearancePalette.resolveForWidget(state, 3, systemDark = false)
    val darkOnDark = AppearancePalette.resolveForWidget(state, 3, systemDark = true)
    assertEquals(darkOnDark, darkOnLight)
  }
}

private object AppWidgetManagerIds {
  /** Mirrors android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID without Android dependencies. */
  const val INVALID = -1
}
