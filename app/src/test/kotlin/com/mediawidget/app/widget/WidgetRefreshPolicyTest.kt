package com.mediawidget.app.widget

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRefreshPolicyTest {
  @Test
  fun fullUpdateIsUsedOnlyWhenTheWidgetCannotBeVisible() {
    // Screen off or our own UI in front: full update is invisible and refreshes the cached base.
    assertEquals(WidgetUpdateMode.FULL, widgetUpdateMode(screenInteractive = false, appInForeground = false))
    assertEquals(WidgetUpdateMode.FULL, widgetUpdateMode(screenInteractive = false, appInForeground = true))
    assertEquals(WidgetUpdateMode.FULL, widgetUpdateMode(screenInteractive = true, appInForeground = true))

    // Screen on and our app in the background (home screen or another app): partial update in
    // place, avoiding the HyperOS re-inflation blink.
    assertEquals(WidgetUpdateMode.PARTIAL, widgetUpdateMode(screenInteractive = true, appInForeground = false))
  }

  @Test
  fun progressTickerOnlyRunsWhileInteractiveAndPlaying() {
    assertTrue(
      shouldTickWidgetProgress(
        screenInteractive = true,
        hasSession = true,
        isPlaying = true,
        durationMs = 180_000L,
        hasWidgets = true,
      ),
    )
    assertFalse(
      shouldTickWidgetProgress(
        screenInteractive = false,
        hasSession = true,
        isPlaying = true,
        durationMs = 180_000L,
        hasWidgets = true,
      ),
    )
    assertFalse(
      shouldTickWidgetProgress(
        screenInteractive = true,
        hasSession = true,
        isPlaying = false,
        durationMs = 180_000L,
        hasWidgets = true,
      ),
    )
    assertFalse(
      shouldTickWidgetProgress(
        screenInteractive = true,
        hasSession = true,
        isPlaying = true,
        durationMs = 0L,
        hasWidgets = true,
      ),
    )
    assertFalse(
      shouldTickWidgetProgress(
        screenInteractive = true,
        hasSession = true,
        isPlaying = true,
        durationMs = 180_000L,
        hasWidgets = false,
      ),
    )
    assertFalse(
      shouldTickWidgetProgress(
        screenInteractive = true,
        hasSession = false,
        isPlaying = false,
        durationMs = 0L,
        hasWidgets = true,
      ),
    )
  }

  @Test
  fun wakeUnlockAndHomePressTriggerPartialResync() {
    assertEquals(WidgetResyncMode.PARTIAL, widgetResyncModeForAction(Intent.ACTION_SCREEN_ON))
    assertEquals(WidgetResyncMode.PARTIAL, widgetResyncModeForAction(Intent.ACTION_USER_PRESENT))
    assertEquals(WidgetResyncMode.PARTIAL, widgetResyncModeForAction(ACTION_HOME_PRESSED))
  }

  @Test
  fun screenOffTriggersFullResync() {
    assertEquals(WidgetResyncMode.FULL, widgetResyncModeForAction(Intent.ACTION_SCREEN_OFF))
  }

  @Test
  fun unrelatedActionsDoNotTriggerResync() {
    assertNull(widgetResyncModeForAction(null))
    assertNull(widgetResyncModeForAction(Intent.ACTION_BATTERY_CHANGED))
    assertNull(widgetResyncModeForAction(Intent.ACTION_CONFIGURATION_CHANGED))
  }
}
