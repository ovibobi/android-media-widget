package com.mediawidget.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.mediawidget.app.MainActivity
import com.mediawidget.app.R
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

/**
 * Renders the one-row (4×1) Media Widget with classic RemoteViews and applies every later change
 * in place with `AppWidgetManager.partiallyUpdateAppWidget()`.
 *
 * Full RemoteViews updates make launchers such as HyperOS tear down and re-inflate the widget view
 * hierarchy (the visible blink and elements jumping into place). Partial updates only re-apply the
 * changed view properties (text, bitmap, icon, chronometer, progress) onto the existing views, so:
 * - pressing play/pause, next or previous updates the affected views in place — no redraw, no
 *   rearrangement, no flash;
 * - the progress bar (and the self-ticking Chronometer) advance every second while playing via a
 *   tiny progress-only partial update, without touching the rest of the widget.
 */
object MediaWidgetRenderer {
  const val PROGRESS_MAX = 1000
  private const val TICK_MS = 1_000L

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

  /** Starts observing the media session repository (idempotent). */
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
    val remoteViews = buildRemoteViews(app, currentState, includeButtonIntents = true)
    AppWidgetManager.getInstance(app).updateAppWidget(appWidgetId, remoteViews)
    ensureTicker(app)
  }

  private fun onStateChanged(app: Context, state: NowPlayingState) {
    currentState = state
    stateReceivedAtMs = SystemClock.elapsedRealtime()
    val ids = widgetIds(app)
    if (ids.isNotEmpty()) {
      AppWidgetManager.getInstance(app)
        .partiallyUpdateAppWidget(ids, buildRemoteViews(app, state, includeButtonIntents = false))
    }
    ensureTicker(app)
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
        val partial = RemoteViews(ctx.packageName, R.layout.media_widget_root).apply {
          setProgressBar(R.id.progress_bar, PROGRESS_MAX, progress, false)
        }
        AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(ids, partial)
      }
    }
  }

  private fun widgetIds(app: Context): IntArray =
    AppWidgetManager.getInstance(app)
      .getAppWidgetIds(ComponentName(app, MediaWidgetReceiver::class.java))

  /**
   * Builds a RemoteViews for the widget. With [includeButtonIntents] the button click listeners
   * are attached too (full render); otherwise the returned RemoteViews carries only the content
   * actions for a partial in-place update.
   */
  private fun buildRemoteViews(
    app: Context,
    state: NowPlayingState,
    includeButtonIntents: Boolean,
  ): RemoteViews {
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
        R.id.btn_play_pause,
        if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
      )
      rv.setContentDescription(
        R.id.btn_play_pause,
        app.getString(if (state.isPlaying) R.string.widget_pause else R.string.widget_play),
      )
      rv.setBoolean(R.id.btn_previous, "setEnabled", state.canSkipPrevious)
      rv.setInt(R.id.btn_previous, "setImageAlpha", if (state.canSkipPrevious) 255 else 96)
      rv.setBoolean(R.id.btn_play_pause, "setEnabled", state.canTogglePlayPause)
      rv.setInt(R.id.btn_play_pause, "setImageAlpha", if (state.canTogglePlayPause) 255 else 96)
      rv.setBoolean(R.id.btn_next, "setEnabled", state.canSkipNext)
      rv.setInt(R.id.btn_next, "setImageAlpha", if (state.canSkipNext) 255 else 96)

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
      rv.setProgressBar(
        R.id.progress_bar,
        PROGRESS_MAX,
        if (hasDuration) progressLevel(state.positionMs, durationMs, PROGRESS_MAX) else 0,
        false,
      )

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
