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
  private const val APPEARANCE_DEBOUNCE_MS = 80L
  private const val APPEARANCE_CONFIRM_MS = 500L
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
  private var appearanceJob: Job? = null
  private var appearanceGeneration: Long = 0L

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
    val remoteViews = buildRemoteViews(
      app = app,
      state = currentState,
      palette = resolvePalette(app, appWidgetId),
      includeButtonIntents = true,
    )
    AppWidgetManager.getInstance(app).updateAppWidget(appWidgetId, remoteViews)
    ensureTicker(app)
  }

  private fun onStateChanged(app: Context, state: NowPlayingState) {
    currentState = state
    stateReceivedAtMs = SystemClock.elapsedRealtime()
    val ids = widgetIds(app)
    if (ids.isNotEmpty()) {
      val manager = AppWidgetManager.getInstance(app)
      ids.forEach { id ->
        manager.partiallyUpdateAppWidget(
          id,
          buildRemoteViews(
            app = app,
            state = state,
            palette = resolvePalette(app, id),
            includeButtonIntents = false,
          ),
        )
      }
    }
    ensureTicker(app)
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

  private fun ensureTicker(app: Context) {
    val state = currentState
    val shouldTick =
      state.hasSession && state.isPlaying && state.durationMs > 0L && widgetIds(app).isNotEmpty()
    if (!shouldTick) {
      tickerJob?.cancel()
      tickerJob = null
      return
    }
    if (tickerJob?.isActive == true) return
    tickerJob = scope.launch {
      while (isActive) {
        delay(TICK_MS)
        val ctx = appContext ?: return@launch
        val ids = widgetIds(ctx)
        val latest = currentState
        if (ids.isEmpty() || !latest.hasSession || !latest.isPlaying || latest.durationMs <= 0L) {
          return@launch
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

  private fun widgetIds(app: Context): IntArray =
    AppWidgetManager.getInstance(app)
      .getAppWidgetIds(ComponentName(app, MediaWidgetReceiver::class.java))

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
