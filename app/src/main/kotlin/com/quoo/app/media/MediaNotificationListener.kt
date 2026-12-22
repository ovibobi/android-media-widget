package com.quoo.app.media

import android.service.notification.NotificationListenerService
import com.quoo.app.widget.MediaWidgetRenderer

/**
 * Notification listener whose only job is to give Quoo access to the system's active
 * media sessions (the same ones that power the media controls in the notification shade).
 *
 * The system binds this service after the user enables "Quoo" under system
 * **Notification access**. Once bound, [MediaSessionRepository] can call
 * `MediaSessionManager.getActiveSessions()` and receive `OnActiveSessionsChangedListener`
 * callbacks for every player exposing a media session.
 */
class MediaNotificationListener : NotificationListenerService() {
  override fun onListenerConnected() {
    super.onListenerConnected()
    MediaSessionRepository.onListenerConnected(applicationContext)
    // The listener (re)binding may follow a process restart or the system reconnecting us while the
    // home screen is showing: re-sync bound widgets from the freshly loaded session state.
    MediaWidgetRenderer.resync(applicationContext, refreshRepository = false)
  }

  override fun onListenerDisconnected() {
    super.onListenerDisconnected()
    MediaSessionRepository.onListenerDisconnected(applicationContext)
  }
}
