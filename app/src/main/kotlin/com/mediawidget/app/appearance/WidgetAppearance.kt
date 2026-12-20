package com.mediawidget.app.appearance

/** Base palette theme for the widget. */
enum class AppearanceTheme(val key: String) {
  SYSTEM("system"),
  LIGHT("light"),
  DARK("dark");

  companion object {
    fun fromKey(value: String?): AppearanceTheme =
      entries.firstOrNull { it.key == value } ?: SYSTEM
  }
}

/** Auto/Custom switch used for the background and text color sections. */
enum class ColorMode(val key: String) {
  AUTO("auto"),
  CUSTOM("custom");

  companion object {
    fun fromKey(value: String?): ColorMode =
      entries.firstOrNull { it.key == value } ?: AUTO
  }
}

/** Overall saturation level. Soft preserves the original pastel-like look, Vivid boosts saturation. */
enum class AppearanceIntensity(val key: String) {
  SOFT("soft"),
  VIVID("vivid");

  companion object {
    fun fromKey(value: String?): AppearanceIntensity =
      entries.firstOrNull { it.key == value } ?: SOFT
  }
}

/** One of the eight curated accent presets, with a Soft and a Vivid variant. */
data class AccentPreset(
  val name: String,
  val softArgb: Int,
  val vividArgb: Int,
) {
  fun argbFor(intensity: AppearanceIntensity): Int =
    if (intensity == AppearanceIntensity.VIVID) vividArgb else softArgb
}

/**
 * Global widget appearance model (MVP: one appearance shared by every widget instance).
 *
 * The defaults are the original widget look: System theme, Soft saturation, Auto background,
 * Auto text and the Violet accent preset.
 */
data class WidgetAppearance(
  val intensity: AppearanceIntensity = AppearanceIntensity.SOFT,
  val theme: AppearanceTheme = AppearanceTheme.SYSTEM,
  val backgroundMode: ColorMode = ColorMode.AUTO,
  val backgroundHue: Int = 248,
  val backgroundLightness: Int = 14,
  val backgroundOpacity: Int = 100,
  val textMode: ColorMode = ColorMode.AUTO,
  val textHue: Int = 220,
  val textLightness: Int = 92,
  val accentPreset: Int = 0,
  val accentHue: Int = 252,
  val accentLightness: Int = 68,
) {
  /** Clamps every numeric field and the accent preset into its valid range. */
  fun sanitized(): WidgetAppearance = copy(
    backgroundHue = backgroundHue.coerceIn(0, 360),
    backgroundLightness = backgroundLightness.coerceIn(0, 100),
    backgroundOpacity = backgroundOpacity.coerceIn(0, 100),
    textHue = textHue.coerceIn(0, 360),
    textLightness = textLightness.coerceIn(0, 100),
    accentPreset = accentPreset.coerceIn(0, CUSTOM_ACCENT),
    accentHue = accentHue.coerceIn(0, 360),
    accentLightness = accentLightness.coerceIn(0, 100),
  )

  companion object {
    const val PRESET_COUNT = 8
    const val CUSTOM_ACCENT = PRESET_COUNT

    val DEFAULTS = WidgetAppearance()

    data class Saturation(
      val background: Double,
      val text: Double,
      val accent: Double,
    )

    val SOFT_SATURATION = Saturation(background = 0.36, text = 0.45, accent = 0.85)
    val VIVID_SATURATION = Saturation(background = 0.60, text = 0.70, accent = 0.96)

    fun saturationFor(intensity: AppearanceIntensity): Saturation =
      if (intensity == AppearanceIntensity.VIVID) VIVID_SATURATION else SOFT_SATURATION

    val ACCENT_PRESETS = listOf(
      AccentPreset("Violet", 0xFF7C5CFF.toInt(), 0xFF684BFB.toInt()),
      AccentPreset("Blue", 0xFF3B82F6.toInt(), 0xFF0F71F0.toInt()),
      AccentPreset("Teal", 0xFF0D9488.toInt(), 0xFF009985.toInt()),
      AccentPreset("Green", 0xFF16A34A.toInt(), 0xFF079D34.toInt()),
      AccentPreset("Amber", 0xFFCC7A00.toInt(), 0xFFD06A00.toInt()),
      AccentPreset("Coral", 0xFFE5533D.toInt(), 0xFFF2482F.toInt()),
      AccentPreset("Pink", 0xFFD946A8.toInt(), 0xFFE83A9B.toInt()),
      AccentPreset("Slate", 0xFF64748B.toInt(), 0xFF4F6FE8.toInt()),
    )
  }
}
