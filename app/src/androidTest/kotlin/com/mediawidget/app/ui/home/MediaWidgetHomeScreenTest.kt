package com.mediawidget.app.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** UI tests for [MediaWidgetHomeScreen]. */
class MediaWidgetHomeScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun setup() {
    composeTestRule.setContent { MediaWidgetHomeScreen() }
  }

  @Test
  fun headline_andWidgetSetupSteps_areShown() {
    composeTestRule.onNodeWithText("Your media controls, on the home screen").assertExists()
    composeTestRule.onNodeWithText("Add the widget to your home screen").assertExists()
  }

  @Test
  fun realWidgetPreview_andAppearanceAndNotificationRows_areShown() {
    composeTestRule.onNodeWithText("YOUR WIDGET", substring = true).assertExists()
    composeTestRule.onNodeWithText("Appearance").assertExists()
    composeTestRule.onNodeWithText("Notification access").assertExists()
  }
}
