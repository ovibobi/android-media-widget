package com.mediawidget.app.appearance

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure key/value codec for the appearance preferences.
 *
 * Missing keys fall back to [WidgetAppearance.DEFAULTS], unknown keys are ignored, invalid enum
 * strings fall back to their defaults and numeric values are clamped by [WidgetAppearance.sanitized].
 */
object AppearancePrefsCodec {
  const val PREFS_NAME = "widget_appearance"

  const val KEY_INTENSITY = "appearance_intensity"
  const val KEY_THEME = "appearance_theme"
  const val KEY_BG_MODE = "appearance_bg_mode"
  const val KEY_BG_HUE = "appearance_bg_hue"
  const val KEY_BG_LIGHTNESS = "appearance_bg_lightness"
  const val KEY_BG_OPACITY = "appearance_bg_opacity"
  const val KEY_TEXT_MODE = "appearance_text_mode"
  const val KEY_TEXT_HUE = "appearance_text_hue"
  const val KEY_TEXT_LIGHTNESS = "appearance_text_lightness"
  const val KEY_ACCENT_PRESET = "appearance_accent_preset"
  const val KEY_ACCENT_HUE = "appearance_accent_hue"
  const val KEY_ACCENT_LIGHTNESS = "appearance_accent_lightness"

  fun encode(appearance: WidgetAppearance): Map<String, Any> {
    val a = appearance.sanitized()
    return mapOf(
      KEY_INTENSITY to a.intensity.key,
      KEY_THEME to a.theme.key,
      KEY_BG_MODE to a.backgroundMode.key,
      KEY_BG_HUE to a.backgroundHue,
      KEY_BG_LIGHTNESS to a.backgroundLightness,
      KEY_BG_OPACITY to a.backgroundOpacity,
      KEY_TEXT_MODE to a.textMode.key,
      KEY_TEXT_HUE to a.textHue,
      KEY_TEXT_LIGHTNESS to a.textLightness,
      KEY_ACCENT_PRESET to a.accentPreset,
      KEY_ACCENT_HUE to a.accentHue,
      KEY_ACCENT_LIGHTNESS to a.accentLightness,
    )
  }

  fun decode(values: Map<String, Any?>): WidgetAppearance {
    val defaults = WidgetAppearance.DEFAULTS
    return WidgetAppearance(
      intensity = AppearanceIntensity.fromKey(values[KEY_INTENSITY] as? String),
      theme = AppearanceTheme.fromKey(values[KEY_THEME] as? String),
      backgroundMode = ColorMode.fromKey(values[KEY_BG_MODE] as? String),
      backgroundHue = readInt(values[KEY_BG_HUE], defaults.backgroundHue),
      backgroundLightness = readInt(values[KEY_BG_LIGHTNESS], defaults.backgroundLightness),
      backgroundOpacity = readInt(values[KEY_BG_OPACITY], defaults.backgroundOpacity),
      textMode = ColorMode.fromKey(values[KEY_TEXT_MODE] as? String),
      textHue = readInt(values[KEY_TEXT_HUE], defaults.textHue),
      textLightness = readInt(values[KEY_TEXT_LIGHTNESS], defaults.textLightness),
      accentPreset = readInt(values[KEY_ACCENT_PRESET], defaults.accentPreset),
      accentHue = readInt(values[KEY_ACCENT_HUE], defaults.accentHue),
      accentLightness = readInt(values[KEY_ACCENT_LIGHTNESS], defaults.accentLightness),
    ).sanitized()
  }

  private fun readInt(value: Any?, default: Int): Int = when (value) {
    is Number -> value.toInt()
    is String -> value.trim().toIntOrNull() ?: default
    else -> default
  }
}

/**
 * Application-scoped store for the global widget appearance. Exposes a [StateFlow] used by the
 * Compose screens and by [com.mediawidget.app.widget.MediaWidgetRenderer] to repaint widgets.
 */
class AppearanceStore private constructor(context: Context) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(AppearancePrefsCodec.PREFS_NAME, Context.MODE_PRIVATE)

  private val _appearance = MutableStateFlow(AppearancePrefsCodec.decode(prefs.all))
  val appearance: StateFlow<WidgetAppearance> = _appearance.asStateFlow()

  // Stored in a field so it is never garbage-collected while the store is alive.
  private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
    val decoded = AppearancePrefsCodec.decode(prefs.all)
    if (decoded != _appearance.value) {
      _appearance.value = decoded
    }
  }

  init {
    prefs.registerOnSharedPreferenceChangeListener(prefsListener)
  }

  /** Persists [appearance] (clamped) and publishes it to collectors. */
  fun write(appearance: WidgetAppearance) {
    val clean = appearance.sanitized()
    val editor = prefs.edit()
    AppearancePrefsCodec.encode(clean).forEach { (key, value) ->
      when (value) {
        is Int -> editor.putInt(key, value)
        is String -> editor.putString(key, value)
        else -> Unit
      }
    }
    editor.apply()
    if (_appearance.value != clean) {
      _appearance.value = clean
    }
  }

  /** Restores every value to [WidgetAppearance.DEFAULTS]. */
  fun reset() {
    write(WidgetAppearance.DEFAULTS)
  }

  companion object {
    @Volatile
    private var instance: AppearanceStore? = null

    fun get(context: Context): AppearanceStore =
      instance ?: synchronized(this) {
        instance ?: AppearanceStore(context.applicationContext).also { instance = it }
      }
  }
}

/** True when the device is currently in night mode (used to resolve the System theme). */
fun isSystemDark(context: Context): Boolean {
  val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
  return mode == Configuration.UI_MODE_NIGHT_YES
}
