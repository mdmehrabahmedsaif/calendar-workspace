package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.model.WorkspaceConfig
import com.example.security.SiteScheduleManager
import com.example.ui.FacebookPlainTimer
import com.example.ui.ScrollableWorkspaceBottomBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BottomBarOpenedTabsTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun bottomBarShowsHomeOpenedTabsDesktopBeforeReloadInOrder() {
    val all = WorkspaceConfig.PROFILES
    var openOrder by mutableStateOf(emptyList<Int>())
    var activeIndex by mutableStateOf(WorkspaceConfig.HOME_INDEX)
    val desktopPerTab = mutableStateOf(mapOf<Int, Boolean>())
    var measuredBarHeightDp = 0f

    composeTestRule.setContent {
      val density = LocalDensity.current
      val isDesktopActive = desktopPerTab.value[activeIndex] ?: false
      Box(
        modifier =
          Modifier.width(360.dp).onSizeChanged { size ->
            measuredBarHeightDp = with(density) { size.height.toDp().value }
          }
      ) {
        ScrollableWorkspaceBottomBar(
          openedProfiles =
            openOrder.take(WorkspaceConfig.MAX_BOTTOM_BAR_TABS).map { idx -> all[idx] },
          activeIndex = activeIndex,
          isDesktopModeActive = isDesktopActive,
          onSelectProfile = { activeIndex = it },
          onToggleDesktop = {
            if (activeIndex >= 0) {
              val current = desktopPerTab.value[activeIndex] ?: false
              desktopPerTab.value = desktopPerTab.value + (activeIndex to !current)
            }
          },
          onReload = {},
        )
      }
    }

    // 0 opened: Home, Desktop, Reload in 1 compact row (< 60dp)
    composeTestRule.onNodeWithTag("tab_home").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_desktop_mode").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_reload_tab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tab_${all[0].id}").assertDoesNotExist()
    assertTrue("Expected 1-row bar height < 60dp, was $measuredBarHeightDp", measuredBarHeightDp < 60f)

    // Desktop sits immediately before Reload
    val desktopBounds = composeTestRule.onNodeWithTag("btn_desktop_mode").getUnclippedBoundsInRoot()
    val reloadBounds = composeTestRule.onNodeWithTag("btn_reload_tab").getUnclippedBoundsInRoot()
    assertTrue(desktopBounds.right <= reloadBounds.left)

    // 3 opened (total 6 items: Home + 3 + Desktop + Reload): still 1 single row
    openOrder = listOf(2, 0, 5)
    activeIndex = 2
    composeTestRule.waitForIdle()
    listOf(2, 0, 5).forEach { idx ->
      composeTestRule.onNodeWithTag("tab_${all[idx].id}").assertIsDisplayed()
    }
    assertTrue("Expected 1-row bar height < 60dp, was $measuredBarHeightDp", measuredBarHeightDp < 60f)

    // Toggle Desktop ON for active tab 2 only, leaving tab 0 OFF; pressing again turns tab 2 OFF
    composeTestRule.onNodeWithTag("btn_desktop_mode").performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, desktopPerTab.value[2])
    assertEquals(null, desktopPerTab.value[0])

    composeTestRule.onNodeWithTag("btn_desktop_mode").performClick()
    composeTestRule.waitForIdle()
    assertEquals(false, desktopPerTab.value[2])

    // 12 opened in custom order: only first 10 appear in bottom bar, within <= 86dp 2-row height
    openOrder = listOf(2, 0, 5, 8, 1, 3, 4, 6, 7, 9, 10, 11)
    composeTestRule.waitForIdle()
    openOrder.take(10).forEach { idx ->
      composeTestRule.onNodeWithTag("tab_${all[idx].id}").assertIsDisplayed()
    }
    composeTestRule.onNodeWithTag("tab_${all[10].id}").assertDoesNotExist()
    composeTestRule.onNodeWithTag("tab_${all[11].id}").assertDoesNotExist()
    composeTestRule.onNodeWithTag("btn_desktop_mode").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_reload_tab").assertIsDisplayed()
    assertTrue("Expected 2-row bar height <= 86dp, was $measuredBarHeightDp", measuredBarHeightDp <= 86f)

    // Close the 1st opened tab (index 2): 2nd (index 0) shifts to 1st, 11th (index 10) moves into bottom bar
    openOrder = openOrder - 2
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tab_${all[2].id}").assertDoesNotExist()
    composeTestRule.onNodeWithTag("tab_${all[0].id}").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tab_${all[10].id}").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tab_${all[11].id}").assertDoesNotExist()
  }

  @Test
  fun facebookPlainTimerFormatsCompactMinutesWithoutLeadingZero() {
    assertEquals("1:20", SiteScheduleManager.formatCompactDuration(80L))
    assertEquals("0:45", SiteScheduleManager.formatCompactDuration(45L))
    assertEquals("15:00", SiteScheduleManager.formatCompactDuration(900L))

    composeTestRule.setContent {
      FacebookPlainTimer(remainingSeconds = 80L)
    }
    composeTestRule.onNodeWithTag("fb_timer_label").assertIsDisplayed().assertTextEquals("1:20")
  }
}
