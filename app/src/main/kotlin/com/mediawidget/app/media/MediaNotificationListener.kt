package com.mediawidget.app.media

import android.service.notification.NotificationListenerService

/**
 * Notification listener whose only job is to give Media Widget access to the system's active
 * media sessions (the same ones that power the media controls in the notification shade).
 *
 * The system binds this service after the user enables "Media Widget" under system
 * **Notification access**. Once bound, [MediaSessionRepository] can call
 * `MediaSessionManager.getActiveSessions()` and receive `OnActiveSessionsChangedListener`
 * callbacks for every player exposing a media session.
 */
class MediaNotificationListener : NotificationListenerService() {
  override fun onListenerConnected() {
    super.onListenerConnected()
    MediaSessionRepository.onListenerConnected(applicationContext)
  }

  override fun onListenerDisconnected() {
    super.onListenerDisconnected()
    MediaSessionRepository.onListenerDisconnected(applicationContext)
  }
}
