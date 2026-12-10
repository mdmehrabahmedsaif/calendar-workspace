package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.ui.WorkspaceImeLayout
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkspaceImeLayoutTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun contentResizesAboveKeyboardAndHidesBottomBarWhenImeOpens() {
    var imeBottom by mutableStateOf(0.dp)

    composeTestRule.setContent {
      Box(modifier = Modifier.size(width = 300.dp, height = 400.dp)) {
        WorkspaceImeLayout(
          modifier = Modifier.fillMaxSize(),
          imeInsets = WindowInsets(bottom = imeBottom),
          content = { Box(modifier = Modifier.fillMaxSize().testTag("workspace_content")) },
          bottomBar = {
            Box(modifier = Modifier.fillMaxWidth().height(80.dp).testTag("workspace_bottom_bar"))
          },
        )
      }
    }

    // Keyboard closed: content ends right above the 80dp bottom bar.
    composeTestRule.onNodeWithTag("workspace_content").assertHeightIsEqualTo(320.dp)
    composeTestRule.onNodeWithTag("workspace_bottom_bar").assertIsDisplayed()

    // Partial IME smaller than bottom bar: content stays above bottom bar without jumping down.
    imeBottom = 40.dp
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("workspace_content").assertHeightIsEqualTo(320.dp)
    composeTestRule.onNodeWithTag("workspace_bottom_bar").assertIsDisplayed()

    // Keyboard open (200dp > 80dp): content shrinks above keyboard and bottom bar stays hidden.
    imeBottom = 200.dp
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("workspace_content").assertHeightIsEqualTo(200.dp)
    composeTestRule.onNodeWithTag("workspace_bottom_bar").assertIsNotDisplayed()

    // Keyboard closed again: bottom bar reappears and content restores to full height above it.
    imeBottom = 0.dp
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("workspace_content").assertHeightIsEqualTo(320.dp)
    composeTestRule.onNodeWithTag("workspace_bottom_bar").assertIsDisplayed()
  }
}
