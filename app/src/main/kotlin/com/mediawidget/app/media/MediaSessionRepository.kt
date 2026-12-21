package com.mediawidget.app.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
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
import com.mediawidget.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Tracks the phone's active media sessions — the same sessions Android shows as media controls in
 * the notification shade — and exposes the one the widget should mirror.
 *
 * Access to other apps' sessions comes from [MediaNotificationListener]: once the user grants
 * notification access, [MediaSessionManager.getActiveSessions] returns a [MediaController] for
 * every player that currently exposes a media session (Spotify, YouTube Music, Tidal, ...).
 *
 * [state] is a snapshot that is re-published on every media session event (metadata, playback
 * state, active-session list, access changes, artwork load). Consumers (the app shell and the
 * widget renderer) extrapolate the playback position locally from [NowPlayingState.positionMs].
 */
object MediaSessionRepository {
  private const val TAG = "MediaSessionRepo"
  private const val ARTWORK_MAX_SIZE_PX = 192

  private val mainHandler = Handler(Looper.getMainLooper())
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  private val _state = MutableStateFlow(NowPlayingState())
  val state: StateFlow<NowPlayingState> = _state.asStateFlow()

  private var appContext: Context? = null

  // Everything below is guarded by `synchronized(this)`.
  private val trackedControllers = mutableListOf<TrackedController>()
  private var sessionsListenerRegistered = false
  private var selectedController: MediaController? = null
  private var artworkSourceKey: String? = null
  private var currentInlineArtworkSignature: InlineArtworkSignature? = null
  private var selectedArtwork: Bitmap? = null
  private var artworkRequestId: Int = 0
  private val appLabelCache = mutableMapOf<String, String>()
  private val launchComponentCache = mutableMapOf<String, ComponentName?>()
  private val appBadgeCache = mutableMapOf<String, Bitmap?>()
  private val appBadgeLoading = mutableSetOf<String>()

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
    // Keep the last-activity timestamp of sessions that are still present, so a refresh (for
    // example on screen-on) does not make every controller look freshly active and reshuffle the
    // selected session among paused sessions.
    val previousLastActiveAtMs = trackedControllers.associate {
      it.controller.sessionToken to it.lastActiveAtMs
    }
    // Re-register callbacks on the fresh controller list, so removed sessions stop calling us.
    trackedControllers.forEach { tracked ->
      runCatching { tracked.controller.unregisterCallback(tracked.callback) }
    }
    trackedControllers.clear()
    newControllers.forEach { controller ->
      val tracked = TrackedController(controller)
      previousLastActiveAtMs[controller.sessionToken]?.let { tracked.lastActiveAtMs = it }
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
      _state.value = NowPlayingState(listenerEnabled = listenerEnabled)
      return
    }

    // Read each controller's playback state once per publish. Metadata is only read up front for
    // controllers without a playback state: every MediaController.metadata read unpickles a fresh
    // full-resolution copy of an inline artwork bitmap, so reading it for every controller (and
    // reading it again for the selected one) allocated several full-size bitmap copies per update.
    val snapshots = trackedControllers.map { tracked ->
      val playbackState = tracked.controller.playbackState
      val metadata = if (playbackState == null) tracked.controller.metadata else null
      ControllerSnapshot(tracked, playbackState, metadata)
    }
    val candidates = snapshots.map { snapshot ->
      SessionCandidate(
        isPlaying = isActivePlaybackState(snapshot.playbackState?.state),
        hasMediaInfo = snapshot.playbackState != null || snapshot.metadata != null,
        lastActiveAtMs = snapshot.tracked.lastActiveAtMs,
      )
    }
    val index = pickActiveSessionIndex(candidates)
    if (index == null) {
      clearSelectionLocked()
      _state.value = NowPlayingState(listenerEnabled = true)
      return
    }

    val selectedSnapshot = snapshots[index]
    val controller = selectedSnapshot.tracked.controller
    val playbackState = selectedSnapshot.playbackState
    val metadata = if (playbackState == null) selectedSnapshot.metadata else controller.metadata
    val now = SystemClock.elapsedRealtime()

    if (selectedController !== controller) {
      // A fresh MediaController instance for the selected session (e.g. after refresh) must not
      // reset the artwork: updateArtworkLocked() keeps it when the artwork source is unchanged.
      selectedController = controller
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
    val appBadge = appBadgeLocked(app, packageName)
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
      appBadge = appBadge,
    )
    _state.value = newState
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

    if (inlineBitmap != null) {
      // Inline artwork has to be compared by content, not just by track text: players often
      // publish new metadata in stages (new title with the previous song's bitmap first, then an
      // updated bitmap for the same title/artist/album). Keying only on the text kept the previous
      // song's cover on screen; comparing the bitmap makes the artwork catch up immediately.
      // Compare a compact sampled signature instead of retaining the original bitmap: inline
      // artwork is full resolution (commonly 544x544 = ~1.2 MB, up to several MB), while only the
      // 192 px `selectedArtwork` is ever drawn.
      val signature = runCatching { artworkSignature(inlineBitmap) }.getOrNull()
      val sameAsCurrent = signature != null &&
        signature == currentInlineArtworkSignature &&
        selectedArtwork != null
      artworkSourceKey = "$packageName|$title|$artist|$album|bitmap"
      if (sameAsCurrent) {
        if (inlineBitmap !== selectedArtwork) runCatching { inlineBitmap.recycle() }
        return
      }

      artworkRequestId++ // invalidate any pending URI load for an older track
      // Scale immediately so a track change publishes text and artwork in one state.
      val scaled = runCatching { scaleArtwork(inlineBitmap, ARTWORK_MAX_SIZE_PX) }.getOrNull()
      // The inline bitmap is a process-local copy owned by this metadata snapshot; once it has
      // been scaled down it can be recycled instead of lingering until the next GC. Never recycle
      // it when scaling returned it unchanged (small artwork is stored as-is).
      if (scaled != null && scaled !== inlineBitmap) {
        runCatching { inlineBitmap.recycle() }
      }
      currentInlineArtworkSignature = signature
      selectedArtwork = scaled
      return
    }

    currentInlineArtworkSignature = null
    val sourceKey = "$packageName|$title|$artist|$album|${artUri?.let { "uri:$it" } ?: "none"}"
    if (sourceKey == artworkSourceKey) return

    artworkSourceKey = sourceKey
    val requestId = ++artworkRequestId
    selectedArtwork = null
    if (artUri != null) {
      scope.launch {
        val loaded = loadArtworkFromUri(app, artUri, ARTWORK_MAX_SIZE_PX)
        onArtworkLoaded(requestId, sourceKey, loaded)
      }
    }
  }

  private fun onArtworkLoaded(requestId: Int, sourceKey: String, bitmap: Bitmap?) {
    synchronized(this) {
      if (requestId != artworkRequestId || sourceKey != artworkSourceKey) return
      selectedArtwork = bitmap
      // Artwork arrived asynchronously: publish it together with the current state.
      _state.value = _state.value.copy(artwork = bitmap)
    }
  }

  /**
   * Returns the cached monochrome badge for [packageName] (white app glyph + soft dark shadow, S1
   * treatment) or schedules its background rendering and returns null until it is ready. The
   * finished badge is published with the current state so the widget shows it via a partial update.
   */
  private fun appBadgeLocked(app: Context, packageName: String): Bitmap? {
    if (appBadgeCache.containsKey(packageName)) return appBadgeCache[packageName]
    if (appBadgeLoading.add(packageName)) {
      scope.launch {
        val badge = buildAppBadge(app, packageName)
        synchronized(this@MediaSessionRepository) {
          appBadgeLoading.remove(packageName)
          appBadgeCache[packageName] = badge
          val current = _state.value
          if (current.packageName == packageName && current.appBadge !== badge) {
            _state.value = current.copy(appBadge = badge)
          }
        }
      }
    }
    return null
  }

  /**
   * Renders the badge bitmap: 22 dp glyph area with 6 dp padding (the widget places a 34 dp
   * ImageView at the corner so the glyph sits 6 dp inside the artwork corner), white glyph over
   * the O2 "soft halo" treatment — a dark silhouette slightly enlarged (~1.3 dp) and blurred
   * (~2 dp radius, 62 % black) all around the glyph, with no directional offset.
   */
  private fun buildAppBadge(context: Context, packageName: String): Bitmap? {
    val density = context.resources.displayMetrics.density
    val glyphSize = (22f * density).roundToInt().coerceAtLeast(16)
    val pad = (6f * density).roundToInt().coerceAtLeast(2)
    val size = glyphSize + pad * 2
    val glyph = loadMonochromeGlyph(context, packageName, glyphSize) ?: return null

    // O2 "soft halo" (matches docs/mockups/widget-4x1-app-icon-badge-soft-outline.html):
    // dilate the glyph silhouette by 1.4/24 of the glyph box, Gaussian-blur it with
    // sigma = 2/24 of the glyph box, lay it down as 62 % black on all sides (no offset), then
    // draw the white glyph on top. BlurMaskFilter has no effect on drawBitmap on Android, so the
    // blur is computed directly on the small cached badge mask (a few ms, once per app package).
    val dilate = glyphSize * (1.4f / 24f)
    val sigma = glyphSize * (2f / 24f)
    val mask = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val maskCanvas = Canvas(mask)
    val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
      color = Color.WHITE
    }
    maskCanvas.drawBitmap(
      glyph,
      Rect(0, 0, glyphSize, glyphSize),
      RectF(pad - dilate, pad - dilate, pad + glyphSize + dilate, pad + glyphSize + dilate),
      maskPaint,
    )
    val maskPixels = IntArray(size * size)
    mask.getPixels(maskPixels, 0, size, 0, 0, size, size)
    val alphaMask = FloatArray(size * size) { Color.alpha(maskPixels[it]) / 255f }
    val blurred = gaussianBlur(alphaMask, size, size, sigma)
    val haloPixels = IntArray(size * size) {
      val alpha = (blurred[it] * 0.62f * 255f).roundToInt().coerceIn(0, 255)
      Color.argb(alpha, 0, 0, 0)
    }
    mask.recycle()

    val badge = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    badge.setPixels(haloPixels, 0, size, 0, 0, size, size)
    val canvas = Canvas(badge)
    val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
      colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
    }
    canvas.drawBitmap(glyph, pad.toFloat(), pad.toFloat(), glyphPaint)
    return badge
  }

  /** Separable Gaussian blur of a single-channel float mask (edge pixels clamped). */
  private fun gaussianBlur(source: FloatArray, width: Int, height: Int, sigma: Float): FloatArray {
    val radius = ceil(3f * sigma).toInt().coerceAtLeast(1)
    val kernel = FloatArray(radius * 2 + 1)
    var sum = 0f
    for (i in -radius..radius) {
      val weight = exp(-(i * i) / (2f * sigma * sigma))
      kernel[i + radius] = weight
      sum += weight
    }
    for (i in kernel.indices) kernel[i] /= sum

    val horizontal = FloatArray(width * height)
    for (y in 0 until height) {
      val row = y * width
      for (x in 0 until width) {
        var acc = 0f
        for (k in -radius..radius) {
          val sx = (x + k).coerceIn(0, width - 1)
          acc += source[row + sx] * kernel[k + radius]
        }
        horizontal[row + x] = acc
      }
    }
    val out = FloatArray(width * height)
    for (y in 0 until height) {
      for (x in 0 until width) {
        var acc = 0f
        for (k in -radius..radius) {
          val sy = (y + k).coerceIn(0, height - 1)
          acc += horizontal[sy * width + x] * kernel[k + radius]
        }
        out[y * width + x] = acc
      }
    }
    return out
  }

  /**
   * Draws the app's monochrome glyph (alpha mask) into a square bitmap. Prefers the Android 13+
   * themed monochrome layer, then the adaptive foreground layer (API 26+); other icons fall back
   * to the music-note glyph.
   */
  private fun loadMonochromeGlyph(context: Context, packageName: String, sizePx: Int): Bitmap? {
    val drawable = monochromeDrawable(context, packageName)
      ?: context.getDrawable(R.drawable.ic_music_note)
      ?: return null
    // Rasterize at 2x, crop to the visible alpha bounds, and fit that into the badge box. This
    // normalizes the visual size across apps: adaptive/monochrome layers carry large safe-zone
    // padding, while the fallback note glyph does not.
    val rawSize = sizePx * 2
    val raw = Bitmap.createBitmap(rawSize, rawSize, Bitmap.Config.ARGB_8888)
    val rawCanvas = Canvas(raw)
    drawable.setBounds(0, 0, rawSize, rawSize)
    drawable.draw(rawCanvas)

    var minX = rawSize
    var minY = rawSize
    var maxX = -1
    var maxY = -1
    for (y in 0 until rawSize) {
      for (x in 0 until rawSize) {
        if (Color.alpha(raw.getPixel(x, y)) > 12) {
          if (x < minX) minX = x
          if (x > maxX) maxX = x
          if (y < minY) minY = y
          if (y > maxY) maxY = y
        }
      }
    }
    if (maxX < minX || maxY < minY) {
      raw.recycle()
      return null
    }

    val srcWidth = maxX - minX + 1
    val srcHeight = maxY - minY + 1
    val scale = minOf(sizePx.toFloat() / srcWidth, sizePx.toFloat() / srcHeight)
    val dstWidth = (srcWidth * scale).roundToInt().coerceAtLeast(1)
    val dstHeight = (srcHeight * scale).roundToInt().coerceAtLeast(1)
    val left = (sizePx - dstWidth) / 2
    val top = (sizePx - dstHeight) / 2
    val glyph = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(glyph)
    canvas.drawBitmap(
      raw,
      Rect(minX, minY, maxX + 1, maxY + 1),
      Rect(left, top, left + dstWidth, top + dstHeight),
      Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
    )
    raw.recycle()
    return glyph
  }

  private fun monochromeDrawable(context: Context, packageName: String): Drawable? {
    val icon = runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
    val adaptive = icon as? AdaptiveIconDrawable ?: return null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      runCatching { adaptive.monochrome }.getOrNull()?.let { return it }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      runCatching { adaptive.foreground }.getOrNull()?.let { return it }
    }
    return null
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
    currentInlineArtworkSignature = null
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

  private class ControllerSnapshot(
    val tracked: TrackedController,
    val playbackState: PlaybackState?,
    val metadata: MediaMetadata?,
  )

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

private const val ARTWORK_SIGNATURE_SAMPLE_GRID = 16

/** Content signature of an inline artwork bitmap (dimensions plus a fixed grid of sampled pixels). */
internal data class InlineArtworkSignature(
  val width: Int,
  val height: Int,
  val hash: Long,
)

/**
 * Computes a lightweight content signature for a bitmap of [width] x [height] pixels without
 * retaining or copying it. Sampling a fixed grid (including all corners) is enough to tell two
 * covers apart and always yields the same signature for identical artwork.
 */
internal fun artworkSignature(
  width: Int,
  height: Int,
  sampleGrid: Int = ARTWORK_SIGNATURE_SAMPLE_GRID,
  pixelAt: (x: Int, y: Int) -> Int,
): InlineArtworkSignature {
  var hash = -0x340d631b7bdddcdbL // FNV-1a 64-bit offset basis
  fun mix(value: Int) {
    hash = (hash xor (value.toLong() and 0xffffffffL)) * 0x100000001b3L
  }
  mix(width)
  mix(height)
  if (width > 0 && height > 0) {
    val grid = sampleGrid.coerceAtLeast(2)
    for (gy in 0 until grid) {
      val y = gy * (height - 1) / (grid - 1)
      for (gx in 0 until grid) {
        val x = gx * (width - 1) / (grid - 1)
        mix(pixelAt(x, y))
      }
    }
  }
  return InlineArtworkSignature(width, height, hash)
}

private fun artworkSignature(bitmap: Bitmap): InlineArtworkSignature =
  artworkSignature(bitmap.width, bitmap.height) { x, y -> bitmap.getPixel(x, y) }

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
