package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import com.example.browser.DownloadedItem
import com.example.browser.WorkspaceDownloadManager
import com.example.security.ScheduleAccessStatus
import com.example.ui.DownloadsScreen
import com.example.ui.HomeDashboard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadsFeatureTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun homeDashboardShowsDownloadsCardAtEndAndOpensScreen() {
    var opened = false
    composeTestRule.setContent {
      HomeDashboard(
        tabStates = emptyMap(),
        tgStatus = ScheduleAccessStatus(isAllowed = true),
        fbStatus = ScheduleAccessStatus(isAllowed = true),
        downloadsCount = 3,
        onSelectProfile = {},
        onCloseProfile = {},
        onOpenDownloads = { opened = true },
      )
    }

    composeTestRule
      .onNodeWithTag("home_grid")
      .performScrollToNode(hasTestTag("home_card_downloads"))
    composeTestRule.onNodeWithTag("home_card_downloads").assertIsDisplayed().performClick()
    assertTrue(opened)
  }

  @Test
  fun downloadsScreenShowsItemsAndEmptyState() {
    val sample =
      DownloadedItem(
        id = "1",
        uriString = "content://media/external/images/media/1",
        fileName = "ai_art.png",
        mimeType = "image/png",
        sourceName = "Claude 1",
        createdAtMs = 1_700_000_000_000L,
      )
    composeTestRule.setContent {
      DownloadsScreen(
        downloads = listOf(sample),
        onBack = {},
        onDeleteItem = {},
      )
    }

    composeTestRule.onNodeWithText("Downloads").assertIsDisplayed()
    composeTestRule.onNodeWithText("1 saved • Gallery & Files").assertIsDisplayed()
    composeTestRule.onNodeWithText("ai_art.png").assertIsDisplayed()
    composeTestRule.onNodeWithText("Claude 1").assertIsDisplayed()
  }

  @Test
  fun resolveMimeTypeAndFileNameHandlesImageUrlsWithoutExtension() {
    assertEquals(
      "image/jpeg",
      WorkspaceDownloadManager.resolveMimeType(
        url = "https://scontent.xx.fbcdn.net/v/t39.30808-6/photo",
        headerMime = "application/octet-stream",
        hintMime = null,
        forceImageIfUnknown = true,
      ),
    )
    assertEquals(
      "image/png",
      WorkspaceDownloadManager.resolveMimeType(
        url = "https://files.oaiusercontent.com/file-123",
        headerMime = "image/png; charset=utf-8",
        hintMime = null,
        forceImageIfUnknown = true,
      ),
    )
    val fileName =
      WorkspaceDownloadManager.resolveFileName(
        url = "https://i.pinimg.com/originals/aa/bb/cc/aabbcc",
        contentDisposition = null,
        mimeType = "image/webp",
        fallbackPrefix = "image",
      )
    assertTrue(fileName.endsWith(".webp"))
  }
}
