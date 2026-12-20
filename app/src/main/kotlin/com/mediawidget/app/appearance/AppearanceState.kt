package com.mediawidget.app.appearance

/**
 * Immutable appearance model for the app default plus optional per-widget overrides.
 *
 * - [appDefault] is the last-used appearance edited in the main app Appearance screen. New widgets
 *   start from a copy of it.
 * - [widgets] holds explicit per-widget appearances keyed by `appWidgetId`. A widget without an
 *   entry falls back to [appDefault].
 *
 * When the app default changes, widgets that already exist on the home screen must keep their
 * current look. [withAppDefault] therefore seeds any existing widget that has no explicit entry
 * with a copy of the previous app default before switching the default, so existing widgets are
 * never repainted/changed by a default edit. Newly added widgets (not in `keepExistingWidgetIds`)
 * still inherit the new default.
 */
data class AppearanceState(
  val appDefault: WidgetAppearance = WidgetAppearance.DEFAULTS,
  val widgets: Map<Int, WidgetAppearance> = emptyMap(),
) {
  /** Appearance used to render [appWidgetId]: its own stored entry, else the app default. */
  fun appearanceFor(appWidgetId: Int): WidgetAppearance =
    (widgets[appWidgetId] ?: appDefault).sanitized()

  /** True when [appWidgetId] has an explicit per-widget entry. */
  fun hasWidgetEntry(appWidgetId: Int): Boolean = widgets.containsKey(appWidgetId)

  /** Saves an explicit per-widget appearance (clamped). */
  fun withWidget(appWidgetId: Int, appearance: WidgetAppearance): AppearanceState =
    copy(widgets = widgets + (appWidgetId to appearance.sanitized()))

  /**
   * Copies the current app default into a per-widget entry. Used when a new widget is created from
   * the config flow (Done) and by the config screen's "Use app default" action.
   */
  fun withWidgetUsingAppDefault(appWidgetId: Int): AppearanceState =
    withWidget(appWidgetId, appDefault)

  /** Removes a widget's entry; it falls back to the app default immediately. */
  fun withoutWidget(appWidgetId: Int): AppearanceState =
    copy(widgets = widgets - appWidgetId)

  /**
   * Changes the app default. Every id in [keepExistingWidgetIds] that has no explicit entry is
   * first given a copy of the previous default so existing placed widgets keep their current look.
   */
  fun withAppDefault(
    appearance: WidgetAppearance,
    keepExistingWidgetIds: Collection<Int> = emptyList(),
  ): AppearanceState {
    val seeded = widgets.toMutableMap()
    keepExistingWidgetIds.forEach { id ->
      if (id >= 0 && !seeded.containsKey(id)) {
        seeded[id] = appDefault.sanitized()
      }
    }
    return AppearanceState(appDefault = appearance.sanitized(), widgets = seeded)
  }

  /** Restores the app default to factory defaults while leaving existing widget looks intact. */
  fun withDefaultReset(keepExistingWidgetIds: Collection<Int> = emptyList()): AppearanceState =
    withAppDefault(WidgetAppearance.DEFAULTS, keepExistingWidgetIds)

  companion object {
    val EMPTY = AppearanceState()
  }
}

/**
 * Compact summary shown on the home screen Appearance button, e.g. `Dark · Soft · Violet`.
 * System theme resolves through [systemDark]; custom accent reports `Custom accent`.
 */
fun appearanceSummary(appearance: WidgetAppearance, systemDark: Boolean): String {
  val clean = appearance.sanitized()
  val palette = AppearancePalette.resolve(clean, systemDark)
  val theme = if (palette.resolvedTheme == AppearanceTheme.DARK) "Dark" else "Light"
  val intensity = if (clean.intensity == AppearanceIntensity.VIVID) "Vivid" else "Soft"
  val accent = if (clean.accentPreset == WidgetAppearance.CUSTOM_ACCENT) {
    "Custom accent"
  } else {
    palette.accentName
  }
  return "$theme \u00B7 $intensity \u00B7 $accent"
}
