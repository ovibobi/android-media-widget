package com.mediawidget.app.widget

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.mediawidget.app.appearance.AppearanceStore

/** Result of a quick-add ("pin to home screen") request. */
enum class WidgetPinOutcome {
  /** The request was accepted and a launcher/configuration UI appears to have opened. */
  LAUNCHED_UI,

  /** The request was accepted and a new widget instance appeared (silent add on some launchers). */
  ADDED,

  /** Pinning is unsupported, the request returned false, or the launcher silently ignored it. */
  REFUSED,
}

/**
 * Pure outcome decision so the quick-add fallback logic is unit-testable:
 * - a rejected request is refused;
 * - a new widget id means the launcher added it directly (silent add, e.g. MIUI with permission);
 * - if our activity lost foreground/resumed state, some launcher UI opened;
 * - otherwise the launcher returned true but silently did nothing (e.g. HyperOS/MIUI missing the
 *   "Home screen shortcuts" special permission).
 */
internal fun resolvePinOutcome(
  requestAccepted: Boolean,
  widgetIdsBefore: Set<Int>,
  widgetIdsAfter: Set<Int>,
  activityInForeground: Boolean,
): WidgetPinOutcome = when {
  !requestAccepted -> WidgetPinOutcome.REFUSED
  (widgetIdsAfter - widgetIdsBefore).isNotEmpty() -> WidgetPinOutcome.ADDED
  !activityInForeground -> WidgetPinOutcome.LAUNCHED_UI
  else -> WidgetPinOutcome.REFUSED
}

/**
 * Quick-add request for the home-screen widget.
 *
 * The base request path is Android's `AppWidgetManager.requestPinAppWidget` with a non-null
 * success-callback PendingIntent (so launchers and the pin receiver can confirm the new widget).
 * On some OEM launchers (notably HyperOS/MIUI) the call can return true and then silently do
 * nothing when the app is missing the launcher's "Home screen shortcuts" special permission. We
 * therefore compare the bound widget ids shortly afterwards and report [WidgetPinOutcome.REFUSED]
 * when nothing happened and our activity is still in the foreground, letting the UI show manual
 * instructions instead of appearing dead.
 */
object WidgetPin {
  const val ACTION_WIDGET_PINNED = "com.mediawidget.app.action.WIDGET_PINNED"
  private const val REQUEST_CODE = 41
  private const val OUTCOME_CHECK_MS = 1_200L

  fun isSupported(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
      AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

  fun boundWidgetIds(context: Context): Set<Int> =
    AppWidgetManager.getInstance(context)
      .getAppWidgetIds(ComponentName(context, MediaWidgetReceiver::class.java))
      .toSet()

  /**
   * Returns false when the launcher cannot accept a pin request at all (API < 26 or unsupported);
   * otherwise calls [onOutcome] on the main thread once the outcome is known.
   */
  fun request(context: Context, onOutcome: (WidgetPinOutcome) -> Unit): Boolean {
    if (!isSupported(context)) return false
    val appContext = context.applicationContext
    val manager = AppWidgetManager.getInstance(appContext)
    val provider = ComponentName(appContext, MediaWidgetReceiver::class.java)
    val before = boundWidgetIds(appContext)
    val successCallback = PendingIntent.getBroadcast(
      appContext,
      REQUEST_CODE,
      Intent(appContext, WidgetPinReceiver::class.java).setAction(ACTION_WIDGET_PINNED),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val accepted = runCatching {
      manager.requestPinAppWidget(provider, null, successCallback)
    }.getOrElse { false }
    if (!accepted) return false

    val activity = context.findActivity()
    fun isForeground(): Boolean = activity?.let { act ->
      val resumed = (act as? LifecycleOwner)?.lifecycle?.currentState
        ?.isAtLeast(Lifecycle.State.RESUMED) ?: true
      resumed && act.hasWindowFocus()
    } ?: false
    val handler = Handler(Looper.getMainLooper())
    val startedAtMs = SystemClock.elapsedRealtime()
    var everLeftForeground = false
    fun poll() {
      val after = boundWidgetIds(appContext)
      val foreground = isForeground()
      if (!foreground) everLeftForeground = true
      val added = (after - before).isNotEmpty()
      if (added || SystemClock.elapsedRealtime() - startedAtMs >= OUTCOME_CHECK_MS) {
        onOutcome(
          resolvePinOutcome(
            requestAccepted = true,
            widgetIdsBefore = before,
            widgetIdsAfter = after,
            // If our activity ever lost focus during the window, a launcher UI (pin prompt or
            // configuration activity) opened — even if the user already dismissed it.
            activityInForeground = !everLeftForeground && foreground,
          ),
        )
        return
      }
      handler.postDelayed({ poll() }, 100L)
    }
    handler.postDelayed({ poll() }, 100L)
    return true
  }
}

/**
 * Success callback for `requestPinAppWidget`: gives the newly pinned widget its own copy of the
 * current app default (so pinned widgets follow the same per-widget model as picker-added ones)
 * and renders it immediately.
 */
class WidgetPinReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context?, intent: Intent?) {
    if (context == null || intent?.action != WidgetPin.ACTION_WIDGET_PINNED) return
    val appWidgetId = intent.getIntExtra(
      AppWidgetManager.EXTRA_APPWIDGET_ID,
      AppWidgetManager.INVALID_APPWIDGET_ID,
    )
    if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
    val appContext = context.applicationContext
    val store = AppearanceStore.get(appContext)
    if (!store.state.value.hasWidgetEntry(appWidgetId)) {
      store.writeWidget(appWidgetId, store.state.value.appDefault)
    }
    MediaWidgetRenderer.updateWidget(appContext, appWidgetId)
  }
}

private fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
