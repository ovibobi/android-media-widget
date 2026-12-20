package com.mediawidget.app.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetPinTest {
  @Test
  fun rejectedRequestIsRefusedEvenIfWidgetSetChanged() {
    assertEquals(
      WidgetPinOutcome.REFUSED,
      resolvePinOutcome(
        requestAccepted = false,
        widgetIdsBefore = setOf(10),
        widgetIdsAfter = setOf(10, 11),
        activityInForeground = false,
      ),
    )
  }

  @Test
  fun newWidgetIdMeansLauncherAddedItDirectly() {
    // MIUI/HyperOS with the Home screen shortcuts permission adds the widget without a dialog
    // while our activity stays in the foreground.
    assertEquals(
      WidgetPinOutcome.ADDED,
      resolvePinOutcome(
        requestAccepted = true,
        widgetIdsBefore = setOf(10),
        widgetIdsAfter = setOf(10, 11),
        activityInForeground = true,
      ),
    )
  }

  @Test
  fun lostForegroundWithNoNewWidgetMeansLauncherUiOpened() {
    // Normal launchers show a confirmation dialog / activity, pausing our activity.
    assertEquals(
      WidgetPinOutcome.LAUNCHED_UI,
      resolvePinOutcome(
        requestAccepted = true,
        widgetIdsBefore = setOf(10),
        widgetIdsAfter = setOf(10),
        activityInForeground = false,
      ),
    )
  }

  @Test
  fun silentIgnoreIsReportedAsRefusedForFallbackInstructions() {
    // HyperOS/MIUI without the required special permission returns true from
    // requestPinAppWidget but shows no dialog and adds no widget.
    assertEquals(
      WidgetPinOutcome.REFUSED,
      resolvePinOutcome(
        requestAccepted = true,
        widgetIdsBefore = emptySet(),
        widgetIdsAfter = emptySet(),
        activityInForeground = true,
      ),
    )
  }
}
