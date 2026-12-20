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
 *
 * Storage layout in `widget_appearance` SharedPreferences:
 * - `appearance_*` keys hold the app default (last-used look edited in the main app).
 * - `widget_<appWidgetId>_appearance_*` keys hold an explicit per-widget appearance, for example
 *   `widget_42_appearance_theme`. Widgets without those keys fall back to the app default.
 */
object AppearancePrefsCodec {
  const val PREFS_NAME = "widget_appearance"

  const val WIDGET_KEY_PREFIX = "widget_"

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

  private val FIELD_KEYS = listOf(
    KEY_INTENSITY,
    KEY_THEME,
    KEY_BG_MODE,
    KEY_BG_HUE,
    KEY_BG_LIGHTNESS,
    KEY_BG_OPACITY,
    KEY_TEXT_MODE,
    KEY_TEXT_HUE,
    KEY_TEXT_LIGHTNESS,
    KEY_ACCENT_PRESET,
    KEY_ACCENT_HUE,
    KEY_ACCENT_LIGHTNESS,
  )
  private val WIDGET_KEY_REGEX = Regex("^widget_(\\d+)_(appearance_.+)$")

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

  /** Key for one field of a widget's stored appearance, e.g. `widget_42_appearance_theme`. */
  fun widgetKey(appWidgetId: Int, fieldKey: String): String =
    "$WIDGET_KEY_PREFIX${appWidgetId}_$fieldKey"

  /** All preference keys that belong to a widget's stored appearance. */
  fun widgetKeys(appWidgetId: Int): List<String> =
    FIELD_KEYS.map { widgetKey(appWidgetId, it) }

  /** Encodes one widget's appearance into namespaced preference keys. */
  fun encodeWidget(appWidgetId: Int, appearance: WidgetAppearance): Map<String, Any> =
    encode(appearance).mapKeys { (key, _) -> widgetKey(appWidgetId, key) }

  /** Decodes one widget's appearance from the full preference map. */
  fun decodeWidget(appWidgetId: Int, values: Map<String, Any?>): WidgetAppearance {
    val fields = FIELD_KEYS.associateWith { field -> values[widgetKey(appWidgetId, field)] }
    return decode(fields)
  }

  /** Widget ids that have at least one recognized per-widget preference key in [values]. */
  fun widgetIds(values: Map<String, Any?>): Set<Int> {
    val recognized = FIELD_KEYS.toSet()
    return values.keys.mapNotNull { key ->
      val match = WIDGET_KEY_REGEX.matchEntire(key) ?: return@mapNotNull null
      val id = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
      if (match.groupValues[2] in recognized) id else null
    }.toSet()
  }

  /**
   * Decodes the complete persisted model: the app default (legacy global keys are treated as the
   * app default) plus every explicit per-widget entry.
   */
  fun decodeState(values: Map<String, Any?>): AppearanceState = AppearanceState(
    appDefault = decode(values),
    widgets = widgetIds(values).associateWith { id -> decodeWidget(id, values) },
  )
}

/**
 * Application-scoped store for the app default and per-widget appearances.
 *
 * Main app Appearance edits the app default; widgets created from the config flow store their own
 * copy in [writeWidget]. Existing placed widgets are never repainted when the app default changes;
 * [updateAppDefault] seeds any unseeded placed widget with the previous default so it keeps its
 * current look whenever the default changes (including Reset).
 */
class AppearanceStore private constructor(context: Context) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(AppearancePrefsCodec.PREFS_NAME, Context.MODE_PRIVATE)

  private val _state = MutableStateFlow(AppearancePrefsCodec.decodeState(prefs.all))
  val state: StateFlow<AppearanceState> = _state.asStateFlow()

  /** Last-used app default. New widgets inherit a copy of this. */
  val appDefault: WidgetAppearance get() = _state.value.appDefault

  /** Appearance used to render [appWidgetId]: its own entry, else the app default. */
  fun appearanceFor(appWidgetId: Int): WidgetAppearance = _state.value.appearanceFor(appWidgetId)

  // Stored in a field so it is never garbage-collected while the store is alive.
  private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
    val decoded = AppearancePrefsCodec.decodeState(prefs.all)
    if (decoded != _state.value) {
      _state.value = decoded
    }
  }

  init {
    prefs.registerOnSharedPreferenceChangeListener(prefsListener)
  }

  /**
   * Persists a new app default (clamped). Any widget in [existingWidgetIds] without an explicit
   * per-widget entry first receives a copy of the previous app default, so existing placed widgets
   * keep their current look. Widgets not listed (for example new widgets) inherit the new default.
   * Does not repaint bound widgets.
   */
  fun updateAppDefault(
    appearance: WidgetAppearance,
    existingWidgetIds: Collection<Int> = emptyList(),
  ) {
    val current = _state.value
    val seededIds = existingWidgetIds.distinct().filter { it >= 0 && !current.widgets.containsKey(it) }
    val newState = current.withAppDefault(appearance, existingWidgetIds)
    val editor = prefs.edit()
    editor.putEncoded(AppearancePrefsCodec.encode(newState.appDefault))
    seededIds.forEach { id ->
      editor.putEncoded(AppearancePrefsCodec.encodeWidget(id, current.appDefault))
    }
    editor.apply()
    if (_state.value != newState) {
      _state.value = newState
    }
  }

  /** Restores the app default to [WidgetAppearance.DEFAULTS]; existing widgets keep their look. */
  fun resetAppDefault(existingWidgetIds: Collection<Int> = emptyList()) {
    updateAppDefault(WidgetAppearance.DEFAULTS, existingWidgetIds)
  }

  /** Saves one widget's own appearance (Done in the per-widget config screen). */
  fun writeWidget(appWidgetId: Int, appearance: WidgetAppearance) {
    val clean = appearance.sanitized()
    val newState = _state.value.withWidget(appWidgetId, clean)
    val editor = prefs.edit()
    editor.putEncoded(AppearancePrefsCodec.encodeWidget(appWidgetId, clean))
    editor.apply()
    if (_state.value != newState) {
      _state.value = newState
    }
  }

  /** Deletes a removed widget's entry; it would otherwise fall back to the app default. */
  fun removeWidget(appWidgetId: Int) {
    val editor = prefs.edit()
    AppearancePrefsCodec.widgetKeys(appWidgetId).forEach { editor.remove(it) }
    editor.apply()
    val newState = _state.value.withoutWidget(appWidgetId)
    if (_state.value != newState) {
      _state.value = newState
    }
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

private fun SharedPreferences.Editor.putEncoded(values: Map<String, Any>) {
  values.forEach { (key, value) ->
    when (value) {
      is Int -> putInt(key, value)
      is String -> putString(key, value)
      else -> Unit
    }
  }
}

/** True when the device is currently in night mode (used to resolve the System theme). */
fun isSystemDark(context: Context): Boolean {
  val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
  return mode == Configuration.UI_MODE_NIGHT_YES
}
