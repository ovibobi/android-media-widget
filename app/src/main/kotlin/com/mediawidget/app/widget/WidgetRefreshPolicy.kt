package com.mediawidget.app.widget

import android.content.Intent

/**
 * Protected broadcast sent by the system when the Home key is pressed. `Intent` marks the constant
 * deprecated (apps can no longer send it), but dynamically registered receivers still receive it.
 */
internal const val ACTION_HOME_PRESSED = "android.intent.action.CLOSE_SYSTEM_DIALOGS"

/** How a content update should be delivered to bound widgets. */
internal enum class WidgetUpdateMode {
  /** `AppWidgetManager.updateAppWidget`: also refreshes the launcher's cached base RemoteViews. */
  FULL,

  /** `AppWidgetManager.partiallyUpdateAppWidget`: updates the existing view tree in place. */
  PARTIAL,
}

/** How a system/lifecycle trigger should re-sync bound widgets. */
internal enum class WidgetResyncMode {
  FULL,
  PARTIAL,
}

/**
 * Picks the content update mode for a media state change.
 *
 * Partial updates are the default because they update the widget in place (no re-inflation blink on
 * HyperOS). Whenever the widget certainly cannot be on screen — the display is off, or our own UI is
 * in the foreground — a full update is both invisible and useful: it refreshes the base RemoteViews
 * that AppWidgetService keeps and hands back to a launcher that re-inflates the widget later.
 */
internal fun widgetUpdateMode(screenInteractive: Boolean, appInForeground: Boolean): WidgetUpdateMode =
  if (!screenInteractive || appInForeground) WidgetUpdateMode.FULL else WidgetUpdateMode.PARTIAL

/**
 * Maps a broadcast action to the resync it should trigger, or null when the action is unrelated.
 * Screen-off is invisible so it uses a full resync; wake/unlock/home-press resync in place so a
 * visible home screen never blinks.
 */
internal fun widgetResyncModeForAction(action: String?): WidgetResyncMode? = when (action) {
  Intent.ACTION_SCREEN_ON,
  Intent.ACTION_USER_PRESENT,
  ACTION_HOME_PRESSED,
  -> WidgetResyncMode.PARTIAL

  Intent.ACTION_SCREEN_OFF -> WidgetResyncMode.FULL
  else -> null
}

/** Whether the 1 s progress ticker should be active for the current state. */
internal fun shouldTickWidgetProgress(
  screenInteractive: Boolean,
  hasSession: Boolean,
  isPlaying: Boolean,
  durationMs: Long,
  hasWidgets: Boolean,
): Boolean =
  screenInteractive && hasSession && isPlaying && durationMs > 0L && hasWidgets
