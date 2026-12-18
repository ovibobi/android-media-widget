package com.mediawidget.app.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Tracks the phone's active media sessions — the same sessions Android shows as media controls in
 * the notification shade — and exposes the one the widget should mirror.
 *
 * Access to other apps' sessions comes from [MediaNotificationListener]: once the user grants
 * notification access, [MediaSessionManager.getActiveSessions] returns a [MediaController] for
 * every player that currently exposes a media session (Spotify, YouTube Music, Tidal, ...).
 *
 * Two flows are published:
 * - [state]: full snapshot, updated on every media session event; used by the app shell, which
 *   animates the playback position locally.
 * - [widgetState]: only re-emits when something the widget actually renders changes (track,
 *   artwork, play state, controls, session, access) or when the playback position jumps (seek /
 *   restart). The widget does NOT get refreshed once per second while a track plays — the elapsed
 *   time on the widget ticks by itself inside a native Chronometer. This avoids the full widget
 *   re-inflation (blink / elements jumping) some launchers such as HyperOS perform on every
 *   RemoteViews update.
 */
object MediaSessionRepository {
  private const val TAG = "MediaSessionRepo"
  private const val ARTWORK_MAX_SIZE_PX = 192
  private const val POSITION_RESYNC_TOLERANCE_MS = 2_000L

  private val mainHandler = Handler(Looper.getMainLooper())
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  private val _state = MutableStateFlow(NowPlayingState())
  val state: StateFlow<NowPlayingState> = _state.asStateFlow()

  private val _widgetState = MutableStateFlow(NowPlayingState())
  val widgetState: StateFlow<NowPlayingState> = _widgetState.asStateFlow()

  private var appContext: Context? = null

  // Everything below is guarded by `synchronized(this)`.
  private val trackedControllers = mutableListOf<TrackedController>()
  private var sessionsListenerRegistered = false
  private var selectedController: MediaController? = null
  private var widgetStateBaseAtMs: Long = 0L
  private var artworkSourceKey: String? = null
  private var selectedArtwork: Bitmap? = null
  private var artworkRequestId: Int = 0
  private val appLabelCache = mutableMapOf<String, String>()
  private val launchComponentCache = mutableMapOf<String, ComponentName?>()

  private val sessionsChangedListener =
    MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
      onActiveSessionsChanged(controllers)
    }

  /** True when the user has enabled Media Widget under system "Notification access". */
  fun hasNotificationAccess(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

  /**
   * Starts tracking media sessions (idempotent). Called from every entry point of the app:
   * Application.onCreate, the listener service, the activity and the widget.
   */
  fun ensureStarted(context: Context) {
    val app = context.applicationContext
    synchronized(this) {
      appContext = app
      refreshLocked(app)
    }
  }

  /** Re-reads notification access and the active sessions; call when returning to the app. */
  fun refresh(context: Context) {
    ensureStarted(context)
  }

  /** Called by [MediaNotificationListener] once Android binds the listener service. */
  fun onListenerConnected(context: Context) {
    ensureStarted(context)
  }

  /** Called by [MediaNotificationListener] when notification access is revoked. */
  fun onListenerDisconnected(context: Context) {
    val app = context.applicationContext
    synchronized(this) {
      appContext = app
      unregisterSessionsListenerLocked(app)
      clearTrackingLocked()
      publishStateLocked(app)
    }
  }

  /** Plays or pauses the currently mirrored session. */
  fun togglePlayPause() {
    synchronized(this) {
      val controller = selectedController ?: return
      val playing = isActivePlaybackState(controller.playbackState?.state)
      runCatching {
        if (playing) controller.transportControls.pause() else controller.transportControls.play()
      }.onFailure { Log.w(TAG, "togglePlayPause failed for ${controller.packageName}", it) }
    }
  }

  /** Skips to the next track on the currently mirrored session. */
  fun skipNext() {
    synchronized(this) {
      val controller = selectedController ?: return
      runCatching { controller.transportControls.skipToNext() }
        .onFailure { Log.w(TAG, "skipToNext failed for ${controller.packageName}", it) }
    }
  }

  /** Skips to the previous track on the currently mirrored session. */
  fun skipPrevious() {
    synchronized(this) {
      val controller = selectedController ?: return
      runCatching { controller.transportControls.skipToPrevious() }
        .onFailure { Log.w(TAG, "skipToPrevious failed for ${controller.packageName}", it) }
    }
  }

  private fun listenerComponent(app: Context): ComponentName =
    ComponentName(app, MediaNotificationListener::class.java)

  private fun refreshLocked(app: Context) {
    if (!hasNotificationAccess(app)) {
      unregisterSessionsListenerLocked(app)
      clearTrackingLocked()
      publishStateLocked(app)
      return
    }
    registerSessionsListenerLocked(app)
    val sessions = try {
      app.getSystemService(MediaSessionManager::class.java)
        ?.getActiveSessions(listenerComponent(app))
        .orEmpty()
    } catch (e: SecurityException) {
      Log.w(TAG, "No access to active media sessions yet", e)
      emptyList()
    }
    applyControllersLocked(app, sessions)
  }

  private fun registerSessionsListenerLocked(app: Context) {
    if (sessionsListenerRegistered) return
    val manager = app.getSystemService(MediaSessionManager::class.java) ?: return
    try {
      manager.addOnActiveSessionsChangedListener(
        sessionsChangedListener,
        listenerComponent(app),
        mainHandler,
      )
      sessionsListenerRegistered = true
    } catch (e: SecurityException) {
      Log.w(TAG, "Could not register active sessions listener yet", e)
    }
  }

  private fun unregisterSessionsListenerLocked(app: Context) {
    if (!sessionsListenerRegistered) return
    val manager = app.getSystemService(MediaSessionManager::class.java)
    runCatching { manager?.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
    sessionsListenerRegistered = false
  }

  private fun onActiveSessionsChanged(controllers: List<MediaController>?) {
    synchronized(this) {
      val app = appContext ?: return
      if (!hasNotificationAccess(app)) {
        clearTrackingLocked()
        publishStateLocked(app)
        return
      }
      applyControllersLocked(app, controllers.orEmpty())
    }
  }

  private fun applyControllersLocked(app: Context, newControllers: List<MediaController>) {
    // Re-register callbacks on the fresh controller list, so removed sessions stop calling us.
    trackedControllers.forEach { tracked ->
      runCatching { tracked.controller.unregisterCallback(tracked.callback) }
    }
    trackedControllers.clear()
    newControllers.forEach { controller ->
      val tracked = TrackedController(controller)
      val callback = ControllerCallback(
        tracked = tracked,
        onEvent = { mainHandler.post { onControllerEvent(it) } },
        onDestroyed = { mainHandler.post { onControllerDestroyed(it) } },
      )
      tracked.callback = callback
      runCatching { controller.registerCallback(callback, mainHandler) }
        .onFailure { Log.w(TAG, "Could not register callback for ${controller.packageName}", it) }
      trackedControllers += tracked
    }
    publishStateLocked(app)
  }

  private fun onControllerEvent(tracked: TrackedController) {
    synchronized(this) {
      val app = appContext ?: return
      if (trackedControllers.none { it === tracked }) return
      tracked.lastActiveAtMs = SystemClock.elapsedRealtime()
      publishStateLocked(app)
    }
  }

  private fun onControllerDestroyed(tracked: TrackedController) {
    synchronized(this) {
      val app = appContext ?: return
      if (!trackedControllers.remove(tracked)) return
      runCatching { tracked.controller.unregisterCallback(tracked.callback) }
      if (selectedController === tracked.controller) clearSelectionLocked()
      publishStateLocked(app)
    }
  }

  private fun publishStateLocked(app: Context) {
    val listenerEnabled = hasNotificationAccess(app)
    if (!listenerEnabled || trackedControllers.isEmpty()) {
      clearSelectionLocked()
      val empty = NowPlayingState(listenerEnabled = listenerEnabled)
      updateStatesLocked(empty, SystemClock.elapsedRealtime())
      return
    }

    val candidates = trackedControllers.map { tracked ->
      val metadata = tracked.controller.metadata
      val playbackState = tracked.controller.playbackState
      SessionCandidate(
        isPlaying = isActivePlaybackState(playbackState?.state),
        hasMediaInfo = metadata != null || playbackState != null,
        lastActiveAtMs = tracked.lastActiveAtMs,
      )
    }
    val index = pickActiveSessionIndex(candidates)
    if (index == null) {
      clearSelectionLocked()
      updateStatesLocked(NowPlayingState(listenerEnabled = true), SystemClock.elapsedRealtime())
      return
    }

    val controller = trackedControllers[index].controller
    val metadata = controller.metadata
    val playbackState = controller.playbackState
    val now = SystemClock.elapsedRealtime()

    if (selectedController !== controller) {
      selectedController = controller
      artworkSourceKey = null
      selectedArtwork = null
      artworkRequestId++
    }

    val playbackStateCode = playbackState?.state ?: PlaybackState.STATE_NONE
    val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L } ?: 0L
    val positionMs = estimatePositionMs(playbackState, now, durationMs)

    val actions = playbackState?.actions ?: 0L
    val canTogglePlayPause = actions == 0L ||
      (actions and (PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE)) != 0L
    val canSkipNext = actions == 0L || (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
    val canSkipPrevious = actions == 0L || (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L

    val packageName = controller.packageName
    val title = metadata.firstNonBlank(
      MediaMetadata.METADATA_KEY_TITLE,
      MediaMetadata.METADATA_KEY_DISPLAY_TITLE,
      MediaMetadata.METADATA_KEY_ALBUM,
    )
    val artist = metadata.firstNonBlank(
      MediaMetadata.METADATA_KEY_ARTIST,
      MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
      MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
    )
    val album = metadata.firstNonBlank(MediaMetadata.METADATA_KEY_ALBUM)

    updateArtworkLocked(app, packageName, metadata, title, artist, album)

    val newState = NowPlayingState(
      listenerEnabled = true,
      hasSession = true,
      packageName = packageName,
      appLabel = appLabelLocked(app, packageName),
      launchComponent = launchComponentLocked(app, packageName),
      title = title,
      artist = artist,
      album = album,
      isPlaying = isActivePlaybackState(playbackStateCode),
      positionMs = positionMs,
      durationMs = durationMs,
      canTogglePlayPause = canTogglePlayPause,
      canSkipNext = canSkipNext,
      canSkipPrevious = canSkipPrevious,
      artwork = selectedArtwork,
    )
    updateStatesLocked(newState, now)
  }

  /**
   * Publishes [newState] to the app flow and, only when something the widget renders changed (or
   * the position jumped), to the widget flow.
   */
  private fun updateStatesLocked(newState: NowPlayingState, nowElapsedMs: Long) {
    _state.value = newState
    val previousWidgetState = _widgetState.value
    val elapsedSinceWidgetUpdate = (nowElapsedMs - widgetStateBaseAtMs).coerceAtLeast(0L)
    val expectedPositionMs = if (previousWidgetState.isPlaying) {
      previousWidgetState.positionMs + elapsedSinceWidgetUpdate
    } else {
      previousWidgetState.positionMs
    }
    if (shouldPublishWidgetState(
        previous = previousWidgetState,
        next = newState,
        expectedPositionMs = expectedPositionMs,
        positionToleranceMs = POSITION_RESYNC_TOLERANCE_MS,
      )
    ) {
      _widgetState.value = newState
      widgetStateBaseAtMs = nowElapsedMs
    }
  }

  /** Estimates the position at [nowElapsedMs] from the player's last reported position and speed. */
  private fun estimatePositionMs(playbackState: PlaybackState?, nowElapsedMs: Long, durationMs: Long): Long {
    if (playbackState == null) return 0L
    val reported = playbackState.position.coerceAtLeast(0L)
    val position = if (playbackState.state == PlaybackState.STATE_PLAYING) {
      val speed = playbackState.playbackSpeed.takeIf { it > 0f } ?: 1f
      val updatedAt = playbackState.lastPositionUpdateTime
      val elapsed = if (updatedAt > 0L) (nowElapsedMs - updatedAt).coerceAtLeast(0L) else 0L
      reported + (elapsed * speed).toLong()
    } else {
      reported
    }
    return if (durationMs > 0L) position.coerceIn(0L, durationMs) else position
  }

  private fun updateArtworkLocked(
    app: Context,
    packageName: String,
    metadata: MediaMetadata?,
    title: String?,
    artist: String?,
    album: String?,
  ) {
    val inlineBitmap = metadata?.let { m ->
      m.getBitmap(MediaMetadata.METADATA_KEY_ART)
        ?: m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
    }
    val artUri = metadata?.getString(MediaMetadata.METADATA_KEY_ART_URI)?.takeIf { it.isNotBlank() }
      ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)?.takeIf { it.isNotBlank() }
    val sourceKey = "$packageName|$title|$artist|$album|${if (inlineBitmap != null) "bitmap" else artUri ?: "none"}"
    if (sourceKey == artworkSourceKey) return

    artworkSourceKey = sourceKey
    selectedArtwork = null
    val requestId = ++artworkRequestId
    when {
      inlineBitmap != null -> scope.launch {
        val scaled = runCatching { scaleArtwork(inlineBitmap, ARTWORK_MAX_SIZE_PX) }.getOrNull()
        onArtworkLoaded(requestId, sourceKey, scaled)
      }
      artUri != null -> scope.launch {
        val loaded = loadArtworkFromUri(app, artUri, ARTWORK_MAX_SIZE_PX)
        onArtworkLoaded(requestId, sourceKey, loaded)
      }
    }
  }

  private fun onArtworkLoaded(requestId: Int, sourceKey: String, bitmap: Bitmap?) {
    synchronized(this) {
      if (requestId != artworkRequestId || sourceKey != artworkSourceKey) return
      selectedArtwork = bitmap
      if (bitmap != null) {
        // Artwork arrived asynchronously: refresh both flows with the loaded bitmap.
        val now = SystemClock.elapsedRealtime()
        _state.value = _state.value.copy(artwork = bitmap)
        _widgetState.value = _widgetState.value.copy(artwork = bitmap)
        widgetStateBaseAtMs = now
      }
    }
  }

  private fun scaleArtwork(bitmap: Bitmap, maxSize: Int): Bitmap {
    val largest = max(bitmap.width, bitmap.height)
    if (largest <= maxSize) return bitmap
    val scale = maxSize.toFloat() / largest.toFloat()
    val width = max(1, (bitmap.width * scale).toInt())
    val height = max(1, (bitmap.height * scale).toInt())
    return Bitmap.createScaledBitmap(bitmap, width, height, true)
  }

  private fun loadArtworkFromUri(app: Context, uriString: String, maxSize: Int): Bitmap? {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val thumbnail = runCatching {
        app.contentResolver.loadThumbnail(uri, Size(maxSize, maxSize), null)
      }.getOrNull()
      if (thumbnail != null) return scaleArtwork(thumbnail, maxSize)
    }
    return runCatching {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
      var sampleSize = 1
      while (bounds.outWidth / (sampleSize * 2) >= maxSize &&
        bounds.outHeight / (sampleSize * 2) >= maxSize
      ) {
        sampleSize *= 2
      }
      val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
      app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?.let { scaleArtwork(it, maxSize) }
    }.getOrNull()
  }

  private fun clearSelectionLocked() {
    selectedController = null
    artworkSourceKey = null
    selectedArtwork = null
    artworkRequestId++
  }

  private fun clearTrackingLocked() {
    trackedControllers.forEach { tracked ->
      runCatching { tracked.controller.unregisterCallback(tracked.callback) }
    }
    trackedControllers.clear()
    clearSelectionLocked()
  }

  private fun appLabelLocked(app: Context, packageName: String): String =
    appLabelCache.getOrPut(packageName) {
      runCatching {
        val pm = app.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
      }.getOrDefault(packageName)
    }

  private fun launchComponentLocked(app: Context, packageName: String): ComponentName? =
    if (launchComponentCache.containsKey(packageName)) {
      launchComponentCache[packageName]
    } else {
      val component = runCatching {
        app.packageManager.getLaunchIntentForPackage(packageName)?.component
      }.getOrNull()
      launchComponentCache[packageName] = component
      component
    }

  private class TrackedController(val controller: MediaController) {
    lateinit var callback: MediaController.Callback
    var lastActiveAtMs: Long = SystemClock.elapsedRealtime()
  }

  private class ControllerCallback(
    private val tracked: TrackedController,
    private val onEvent: (TrackedController) -> Unit,
    private val onDestroyed: (TrackedController) -> Unit,
  ) : MediaController.Callback() {
    override fun onPlaybackStateChanged(state: PlaybackState?) = onEvent(tracked)

    override fun onMetadataChanged(metadata: MediaMetadata?) = onEvent(tracked)

    override fun onSessionDestroyed() = onDestroyed(tracked)
  }
}

internal fun isActivePlaybackState(state: Int?): Boolean =
  state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

private fun MediaMetadata?.firstNonBlank(vararg keys: String): String? {
  if (this == null) return null
  for (key in keys) {
    val value = getString(key)
    if (!value.isNullOrBlank()) return value
  }
  return null
}
