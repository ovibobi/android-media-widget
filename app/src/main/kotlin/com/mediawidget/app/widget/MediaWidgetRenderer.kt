package com.mediawidget.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.mediawidget.app.MainActivity
import com.mediawidget.app.R
import com.mediawidget.app.appearance.AppearanceStore
import com.mediawidget.app.appearance.AppearancePalette
import com.mediawidget.app.appearance.WidgetPalette
import com.mediawidget.app.appearance.isSystemDark
import com.mediawidget.app.media.MediaSessionRepository
import com.mediawidget.app.media.NowPlayingState
import com.mediawidget.app.media.formatClockTime
import com.mediawidget.app.media.livePositionMs
import com.mediawidget.app.media.progressLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Renders the one-row (4×1) Media Widget with classic RemoteViews and applies every later change
 * in place with `AppWidgetManager.partiallyUpdateAppWidget()`.
 *
 * Full RemoteViews updates make launchers such as HyperOS tear down and re-inflate the widget view
 * hierarchy (the visible blink and elements jumping into place). Partial updates only re-apply the
 * changed view properties (text, bitmap, icon, chronometer, progress, palette colors) onto the
 * existing views, so:
 * - pressing play/pause, next or previous updates the affected views in place — no redraw, no
 *   rearrangement, no flash;
 * - the progress bar (and the self-ticking Chronometer) advance every second while playing via a
 *   tiny progress-only partial update, without touching the rest of the widget;
 * - appearance changes repaint the palette colors of every widget instance via a tiny partial
 *   update (throttled while dragging sliders, flushed on release/Done).
 */
object MediaWidgetRenderer {
  const val PROGRESS_MAX = 1000
  private const val TICK_MS = 1_000L
  private const val CONTENT_RESYNC_TICKS = 5
  private const val IDLE_RESYNC_MS = 10_000L
  private const val APPEARANCE_DEBOUNCE_MS = 80L
  private const val APPEARANCE_CONFIRM_MS = 500L
  private val RESYNC_PASS_DELAYS_MS = longArrayOf(0L, 350L, 1_200L)
  private const val PROGRESS_BITMAP_WIDTH = 256
  private const val PROGRESS_BITMAP_HEIGHT = 8

  private const val REQUEST_PREVIOUS = 1
  private const val REQUEST_TOGGLE = 2
  private const val REQUEST_NEXT = 3
  private const val REQUEST_OPEN_APP = 4
  private const val REQUEST_OPEN_PLAYER = 5

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var appContext: Context? = null
  private var started = false

  // Main-thread state.
  private var currentState: NowPlayingState = NowPlayingState()
  private var stateReceivedAtMs: Long = 0L
  private var tickerJob: Job? = null
  private var idleResyncJob: Job? = null
  private var appearanceJob: Job? = null
  private var appearanceGeneration: Long = 0L
  private var resyncJob: Job? = null
  private var resyncGeneration: Long = 0L
  private var initialSyncDone = false
  private var appInForeground = false

  /** Starts observing the media session repository and appearance store (idempotent). */
  fun start(context: Context) {
    val app = context.applicationContext
    appContext = app
    if (started) return
    started = true
    scope.launch {
      MediaSessionRepository.state.collect { state ->
        onStateChanged(app, state)
      }
    }
  }

  /** Full render of one widget: inflates the layout and applies the complete current state. */
  fun updateWidget(context: Context, appWidgetId: Int) {
    start(context)
    val app = context.applicationContext
    syncLatestState()
    val remoteViews = buildRemoteViews(
      app = app,
      state = renderState(),
      palette = resolvePalette(app, appWidgetId),
      includeButtonIntents = true,
    )
    AppWidgetManager.getInstance(app).updateAppWidget(appWidgetId, remoteViews)
    ensureTicker(app)
  }

  /**
   * Re-applies the current media state to every bound widget. Used when the user returns to the
   * home screen (screen on / unlock / home press, our UI going to the background), when the screen
   * turns off, and when the notification listener reconnects: it refreshes the media session
   * repository first so controllers and state that changed while the process was cached/frozen are
   * picked up, then updates the widgets.
   *
   * With [forceFull] (screen off, widget not visible) a full `updateAppWidget` is sent once, which
   * also refreshes the base RemoteViews cached by AppWidgetService. Otherwise a content partial
   * update is re-applied now and at two later passes — in place, without re-inflating — so a
   * launcher that is still resuming or rebinding its widget host during the transition still lands
   * on the current state.
   */
  fun resync(context: Context, forceFull: Boolean = false, refreshRepository: Boolean = true) {
    val app = context.applicationContext
    start(context)
    if (refreshRepository) MediaSessionRepository.refresh(app)
    syncLatestState()
    scheduleResync(app, full = forceFull)
  }

  /**
   * Tracks whether one of our own activities is in the foreground. While our UI is visible the home
   * screen (and its widget) cannot be on screen, so full updates are safe and keep the launcher's
   * base RemoteViews current. When our UI goes to the background the home screen may be reappearing,
   * so the widget is re-synced in place.
   */
  fun onAppForegroundChanged(context: Context, foreground: Boolean) {
    val app = context.applicationContext
    if (appInForeground == foreground) return
    appInForeground = foreground
    if (!foreground) {
      resync(app, forceFull = false)
    } else {
      ensureTicker(app)
    }
  }

  private fun onStateChanged(app: Context, state: NowPlayingState) {
    currentState = state
    stateReceivedAtMs = SystemClock.elapsedRealtime()
    val isInitialSync = !initialSyncDone
    initialSyncDone = true
    val ids = widgetIds(app)
    val full = widgetUpdateMode(isInteractive(app), appInForeground) == WidgetUpdateMode.FULL
    if (ids.isNotEmpty()) {
      renderAll(app, ids, full = full)
      if (isInitialSync && !full) {
        // A freshly started process (possibly right after the launcher re-inflated the widget)
        // sends its first update as a partial in-place refresh; repeat it shortly afterwards so a
        // launcher that was still binding its widget host when the first pass arrived catches up.
        scheduleResync(app, full = false)
      }
    }
    ensureTicker(app)
  }

  private fun syncLatestState() {
    val latest = MediaSessionRepository.state.value
    if (latest != currentState) {
      currentState = latest
      stateReceivedAtMs = SystemClock.elapsedRealtime()
    }
  }

  private fun scheduleResync(app: Context, full: Boolean) {
    val generation = ++resyncGeneration
    resyncJob?.cancel()
    resyncJob = null
    // Full updates are also safe whenever our own UI is in front (the widget cannot be visible).
    if (full || appInForeground) {
      val ids = widgetIds(app)
      if (ids.isNotEmpty()) renderAll(app, ids, full = true)
      ensureTicker(app)
      return
    }
    resyncJob = scope.launch {
      var previousDelayMs = 0L
      RESYNC_PASS_DELAYS_MS.forEach { delayMs ->
        if (delayMs > previousDelayMs) delay(delayMs - previousDelayMs)
        previousDelayMs = delayMs
        if (generation != resyncGeneration) return@launch
        syncLatestState()
        val ids = widgetIds(app)
        if (ids.isNotEmpty()) renderAll(app, ids, full = false)
        ensureTicker(app)
      }
    }
  }

  private fun renderAll(app: Context, ids: IntArray, full: Boolean) {
    val state = renderState()
    val manager = AppWidgetManager.getInstance(app)
    ids.forEach { id ->
      val remoteViews = buildRemoteViews(
        app = app,
        state = state,
        palette = resolvePalette(app, id),
        includeButtonIntents = full,
      )
      if (full) {
        manager.updateAppWidget(id, remoteViews)
      } else {
        manager.partiallyUpdateAppWidget(id, remoteViews)
      }
    }
  }

  /**
   * Repaints every bound widget in place using its own resolved appearance (per-widget entry or
   * app default fallback). Called when system dark mode changes (System theme) and available for
   * explicit full repaints; editing the app default never calls this, so existing widgets keep their
   * own look. Per-widget Done calls [updateWidget] for that widget.
   */
  fun applyAppearanceNow(context: Context) {
    val app = context.applicationContext
    appearanceGeneration++
    appearanceJob?.cancel()
    appearanceJob = null
    applyAppearance(app, widgetIds(app), systemDarkOverride = null)
  }

  /**
   * System configuration changed (for example dark mode toggled): repaint every bound widget with
   * its own palette using the new System theme.
   *
   * [systemDarkOverride] is supplied by `Application.onConfigurationChanged(newConfig)` from the
   * authoritative new configuration. Callers that only observe the configuration broadcast pass
   * `null`; the scheduled repaint then reads the application configuration and performs a second
   * confirmation pass after it has settled, which covers the configuration-broadcast race where
   * `resources.configuration.uiMode` still reports the old mode for a moment.
   */
  fun onConfigurationChanged(context: Context, systemDarkOverride: Boolean? = null) {
    scheduleAppearanceApply(context.applicationContext, systemDarkOverride)
  }

  private fun scheduleAppearanceApply(app: Context, systemDarkOverride: Boolean?) {
    val generation = ++appearanceGeneration
    appearanceJob?.cancel()
    appearanceJob = scope.launch {
      delay(APPEARANCE_DEBOUNCE_MS)
      if (generation != appearanceGeneration) return@launch
      applyAppearance(app, widgetIds(app), systemDarkOverride)
      // Confirmation pass: a launcher may drop the first partial update while it is transitioning
      // (and a broadcast-only trigger may have read a stale uiMode at the first pass). Re-applying
      // the idempotent palette update once more guarantees the widget lands in the new theme.
      delay(APPEARANCE_CONFIRM_MS)
      if (generation != appearanceGeneration) return@launch
      applyAppearance(app, widgetIds(app), systemDarkOverride)
    }
  }

  private fun applyAppearance(app: Context, ids: IntArray, systemDarkOverride: Boolean?) {
    if (ids.isEmpty()) return
    val sdkInt = Build.VERSION.SDK_INT
    val manager = AppWidgetManager.getInstance(app)
    ids.forEach { id ->
      val palette = resolvePalette(app, id, systemDarkOverride)
      val partial = RemoteViews(app.packageName, R.layout.media_widget_root)
      RemoteViewsPalette.apply(partial, palette, sdkInt)
      if (sdkInt < Build.VERSION_CODES.S) {
        partial.setImageViewBitmap(
          R.id.progress_img,
          buildProgressBitmap(currentProgressLevel(), palette),
        )
      }
      manager.partiallyUpdateAppWidget(id, partial)
    }
  }

  private fun resolvePalette(
    app: Context,
    appWidgetId: Int,
    systemDarkOverride: Boolean? = null,
  ): WidgetPalette =
    AppearancePalette.resolveForWidget(
      state = AppearanceStore.get(app).state.value,
      appWidgetId = appWidgetId,
      systemDark = systemDarkOverride ?: isSystemDark(app),
    )

  private fun currentProgressLevel(): Int {
    val state = currentState
    if (!state.hasSession || state.durationMs <= 0L) return 0
    val elapsed = (SystemClock.elapsedRealtime() - stateReceivedAtMs).coerceAtLeast(0L)
    val position = livePositionMs(state, elapsed)
    return progressLevel(position, state.durationMs, PROGRESS_MAX)
  }

  /**
   * Current state with the playback position advanced to "now". Rendering a snapshot received
   * seconds ago must use the live position so the Chronometer base and progress bar do not jump
   * backwards when a re-sync/confirmation pass renders an older state snapshot.
   */
  private fun renderState(): NowPlayingState {
    val state = currentState
    if (!state.isPlaying) return state
    val elapsed = (SystemClock.elapsedRealtime() - stateReceivedAtMs).coerceAtLeast(0L)
    val live = livePositionMs(state, elapsed)
    return if (live == state.positionMs) state else state.copy(positionMs = live)
  }

  private fun ensureTicker(app: Context) {
    val state = currentState
    val hasWidgets = widgetIds(app).isNotEmpty()
    val screenInteractive = isInteractive(app)
    val shouldTick = shouldTickWidgetProgress(
      screenInteractive = screenInteractive,
      hasSession = state.hasSession,
      isPlaying = state.isPlaying,
      durationMs = state.durationMs,
      hasWidgets = hasWidgets,
    )
    if (!shouldTick) {
      tickerJob?.cancel()
      tickerJob = null
    } else if (tickerJob?.isActive != true) {
      tickerJob = scope.launch {
        var ticks = 0
        while (isActive) {
          delay(TICK_MS)
          val ctx = appContext ?: return@launch
          if (!isInteractive(ctx)) return@launch
          val ids = widgetIds(ctx)
          val latest = currentState
          if (ids.isEmpty() || !latest.hasSession || !latest.isPlaying || latest.durationMs <= 0L) {
            return@launch
          }
          ticks++
          if (ticks % CONTENT_RESYNC_TICKS == 0) {
            // Self-heal: a launcher that was not showing/binding the widget can drop partial
            // updates while the home screen is hidden. Re-apply full content in place every few
            // seconds while playing, reusing the existing ticker (no extra wakeups).
            syncLatestState()
            renderAll(ctx, ids, full = false)
            continue
          }
          val elapsed = (SystemClock.elapsedRealtime() - stateReceivedAtMs).coerceAtLeast(0L)
          val position = livePositionMs(latest, elapsed)
          val progress = progressLevel(position, latest.durationMs, PROGRESS_MAX)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val partial = RemoteViews(ctx.packageName, R.layout.media_widget_root)
            partial.setProgressBar(R.id.progress_bar, PROGRESS_MAX, progress, false)
            AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(ids, partial)
          } else {
            val manager = AppWidgetManager.getInstance(ctx)
            ids.forEach { id ->
              val partial = RemoteViews(ctx.packageName, R.layout.media_widget_root)
              partial.setImageViewBitmap(
                R.id.progress_img,
                buildProgressBitmap(progress, resolvePalette(ctx, id)),
              )
              manager.partiallyUpdateAppWidget(id, partial)
            }
          }
        }
      }
    }

    // While paused/idle (the progress ticker is off), keep a slow in-place content self-heal
    // running while the screen is on and our own UI is not in front. This covers returning to the
    // home screen from another app via gesture navigation, which sends no home-key broadcast.
    // It stops while the screen is off or our app is foreground, so it adds no background wakeups.
    val shouldIdleResync = screenInteractive && !appInForeground && hasWidgets && !shouldTick
    if (!shouldIdleResync) {
      idleResyncJob?.cancel()
      idleResyncJob = null
      return
    }
    if (idleResyncJob?.isActive == true) return
    idleResyncJob = scope.launch {
      while (isActive) {
        delay(IDLE_RESYNC_MS)
        val ctx = appContext ?: return@launch
        if (!isInteractive(ctx) || appInForeground) return@launch
        val ids = widgetIds(ctx)
        if (ids.isEmpty()) return@launch
        val latest = currentState
        if (shouldTickWidgetProgress(true, latest.hasSession, latest.isPlaying, latest.durationMs, true)) {
          return@launch
        }
        syncLatestState()
        renderAll(ctx, ids, full = false)
      }
    }
  }

  private fun widgetIds(app: Context): IntArray =
    AppWidgetManager.getInstance(app)
      .getAppWidgetIds(ComponentName(app, MediaWidgetReceiver::class.java))

  private fun isInteractive(app: Context): Boolean {
    val powerManager = app.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return powerManager.isInteractive
  }

  /**
   * Builds a RemoteViews for the widget. With [includeButtonIntents] the button click listeners
   * are attached too (full render); otherwise the returned RemoteViews carries only the content
   * and palette actions for a partial in-place update.
   */
  private fun buildRemoteViews(
    app: Context,
    state: NowPlayingState,
    palette: WidgetPalette,
    includeButtonIntents: Boolean,
  ): RemoteViews {
    val sdkInt = Build.VERSION.SDK_INT
    val rv = RemoteViews(app.packageName, R.layout.media_widget_root)
    val hasContent = state.listenerEnabled && state.hasSession

    if (hasContent) {
      val title = state.title?.takeIf { it.isNotBlank() } ?: app.getString(R.string.widget_unknown_title)
      val artist = state.artist?.takeIf { it.isNotBlank() } ?: state.appLabel
        ?: app.getString(R.string.widget_unknown_artist)
      val durationMs = state.durationMs
      val hasDuration = durationMs > 0L

      rv.setViewVisibility(R.id.content_group, View.VISIBLE)
      rv.setViewVisibility(R.id.placeholder_group, View.GONE)
      rv.setTextViewText(R.id.track_title, title)
      rv.setTextViewText(R.id.track_artist, artist)

      val artwork = state.artwork
      if (artwork != null) {
        rv.setImageViewBitmap(R.id.album_art, artwork)
        rv.setViewVisibility(R.id.album_art, View.VISIBLE)
        rv.setViewVisibility(R.id.art_placeholder, View.GONE)
      } else {
        rv.setViewVisibility(R.id.album_art, View.GONE)
        rv.setViewVisibility(R.id.art_placeholder, View.VISIBLE)
      }

      val appBadge = state.appBadge
      if (appBadge != null) {
        rv.setImageViewBitmap(R.id.app_badge, appBadge)
        rv.setViewVisibility(R.id.app_badge, View.VISIBLE)
      } else {
        rv.setViewVisibility(R.id.app_badge, View.GONE)
      }

      rv.setImageViewResource(
        R.id.play_icon,
        if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
      )
      rv.setContentDescription(
        R.id.btn_play_pause,
        app.getString(if (state.isPlaying) R.string.widget_pause else R.string.widget_play),
      )
      rv.setBoolean(R.id.btn_previous, "setEnabled", state.canSkipPrevious)
      rv.setInt(R.id.prev_icon, "setImageAlpha", if (state.canSkipPrevious) 255 else 96)
      rv.setBoolean(R.id.btn_play_pause, "setEnabled", state.canTogglePlayPause)
      rv.setInt(R.id.play_icon, "setImageAlpha", if (state.canTogglePlayPause) 255 else 96)
      rv.setBoolean(R.id.btn_next, "setEnabled", state.canSkipNext)
      rv.setInt(R.id.next_icon, "setImageAlpha", if (state.canSkipNext) 255 else 96)

      // Keep the clock row and progress bar in the layout even when the player has not reported a
      // duration yet (players commonly omit it for a moment while skipping tracks). Hiding them
      // would shrink the vertically centred content column and make the whole row jump up and
      // down, so they are always shown — empty progress + elapsed clock until the duration arrives.
      val baseElapsedRealtimeMs = SystemClock.elapsedRealtime() - state.positionMs.coerceAtLeast(0L)
      rv.setChronometer(R.id.clock_elapsed, baseElapsedRealtimeMs, null, state.isPlaying)
      rv.setTextViewText(
        R.id.clock_total,
        if (hasDuration) " / " + formatClockTime(durationMs) else "",
      )
      val progress = if (hasDuration) progressLevel(state.positionMs, durationMs, PROGRESS_MAX) else 0
      if (sdkInt >= Build.VERSION_CODES.S) {
        rv.setViewVisibility(R.id.progress_bar, View.VISIBLE)
        rv.setViewVisibility(R.id.progress_img, View.GONE)
        rv.setProgressBar(R.id.progress_bar, PROGRESS_MAX, progress, false)
      } else {
        rv.setViewVisibility(R.id.progress_bar, View.GONE)
        rv.setViewVisibility(R.id.progress_img, View.VISIBLE)
        rv.setImageViewBitmap(R.id.progress_img, buildProgressBitmap(progress, palette))
      }

      rv.setOnClickPendingIntent(R.id.widget_root, openPlayerPendingIntent(app, state.packageName))
    } else {
      rv.setViewVisibility(R.id.content_group, View.GONE)
      rv.setViewVisibility(R.id.placeholder_group, View.VISIBLE)
      val titleRes =
        if (!state.listenerEnabled) R.string.widget_need_access_title else R.string.widget_nothing_playing_title
      val bodyRes =
        if (!state.listenerEnabled) R.string.widget_need_access_body else R.string.widget_nothing_playing_body
      rv.setTextViewText(R.id.placeholder_title, app.getString(titleRes))
      rv.setTextViewText(R.id.placeholder_body, app.getString(bodyRes))
      rv.setOnClickPendingIntent(R.id.widget_root, mainActivityPendingIntent(app))
    }

    // Apply the palette last so no content action can overwrite a color.
    RemoteViewsPalette.apply(rv, palette, sdkInt)

    if (includeButtonIntents) {
      rv.setOnClickPendingIntent(
        R.id.btn_previous,
        actionPendingIntent(app, MediaWidgetActionReceiver.ACTION_PREVIOUS, REQUEST_PREVIOUS),
      )
      rv.setOnClickPendingIntent(
        R.id.btn_play_pause,
        actionPendingIntent(app, MediaWidgetActionReceiver.ACTION_TOGGLE_PLAY_PAUSE, REQUEST_TOGGLE),
      )
      rv.setOnClickPendingIntent(
        R.id.btn_next,
        actionPendingIntent(app, MediaWidgetActionReceiver.ACTION_NEXT, REQUEST_NEXT),
      )
    }
    return rv
  }

  /**
   * Bitmap-backed progress bar for API 24-30 (and any launcher where ProgressBar tinting is
   * unreliable): rounded track + rounded accent fill, drawn with the resolved palette colors.
   */
  private fun buildProgressBitmap(level: Int, palette: WidgetPalette): Bitmap {
    val width = PROGRESS_BITMAP_WIDTH
    val height = PROGRESS_BITMAP_HEIGHT
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val radius = height / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = palette.trackArgb
    canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), radius, radius, paint)
    val fraction = (level.toFloat() / PROGRESS_MAX).coerceIn(0f, 1f)
    if (fraction > 0f) {
      paint.color = palette.accentArgb
      val fillWidth = max(height.toFloat(), width * fraction)
      canvas.drawRoundRect(RectF(0f, 0f, fillWidth, height.toFloat()), radius, radius, paint)
    }
    return bitmap
  }

  private fun actionPendingIntent(app: Context, action: String, requestCode: Int): PendingIntent {
    val intent = Intent(app, MediaWidgetActionReceiver::class.java).setAction(action)
    return PendingIntent.getBroadcast(
      app,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun mainActivityPendingIntent(app: Context): PendingIntent {
    val intent = Intent(app, MainActivity::class.java)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    return PendingIntent.getActivity(
      app,
      REQUEST_OPEN_APP,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun openPlayerPendingIntent(app: Context, packageName: String?): PendingIntent {
    val launchIntent = packageName?.let { pkg ->
      runCatching { app.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
    }
    if (launchIntent != null) {
      launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
      return PendingIntent.getActivity(
        app,
        REQUEST_OPEN_PLAYER,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    }
    return mainActivityPendingIntent(app)
  }
}
