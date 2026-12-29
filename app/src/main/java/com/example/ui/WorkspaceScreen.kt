package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.browser.ProfileWebViewPool
import com.example.browser.WorkspaceDownloadManager
import com.example.model.ProfileTabState
import com.example.model.SiteFamily
import com.example.model.WorkspaceConfig
import com.example.security.BiometricAvailability
import com.example.security.ScheduleAccessStatus
import com.example.security.SiteScheduleManager
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateTextPrimary
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.TerminalBorder
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TerminalSurfaceElevated
import kotlinx.coroutines.delay

@Composable
fun WorkspaceScreen(
  webViewPool: ProfileWebViewPool,
  scheduleManager: SiteScheduleManager,
  downloadManager: WorkspaceDownloadManager,
  isUnlocked: Boolean,
  isFingerprintEnabled: Boolean = false,
  biometricAvailability: BiometricAvailability = BiometricAvailability.UNAVAILABLE,
  onFingerprintEnabledChanged: (Boolean) -> Unit = {},
  onRefreshBiometricAvailability: () -> BiometricAvailability = { biometricAvailability },
  onUnlocked: () -> Unit,
  blockedUrlEvent: String?,
  onClearBlockedUrl: () -> Unit,
  downloadStatusEvent: String?,
  onClearDownloadStatus: () -> Unit,
  onMinimizeRequested: () -> Unit,
  onExitRequested: () -> Unit,
) {
  val activeIndex by webViewPool.activeIndex.collectAsStateWithLifecycle()
  val isPopupOpen by webViewPool.isPopupOpen.collectAsStateWithLifecycle()
  val tabStates by webViewPool.tabStates.collectAsStateWithLifecycle()
  val openOrder by webViewPool.openOrder.collectAsStateWithLifecycle()
  val downloads by downloadManager.downloads.collectAsStateWithLifecycle()
  var showDownloads by remember { mutableStateOf(false) }
  var showSettings by remember { mutableStateOf(false) }

  val tgProfile = WorkspaceConfig.PROFILES.first { it.family == SiteFamily.TELEGRAM }
  val fbProfile = WorkspaceConfig.PROFILES.first { it.family == SiteFamily.FACEBOOK }

  var tgStatus by remember {
    mutableStateOf(scheduleManager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = false))
  }
  var fbStatus by remember {
    mutableStateOf(scheduleManager.evaluateAndTick(SiteFamily.FACEBOOK, isCurrentlyViewing = false))
  }

  var showExitHint by remember { mutableStateOf(false) }
  var lastBackPressMs by remember { mutableLongStateOf(0L) }

  fun syncScheduleAndEnforce() {
    val isViewingTg = isUnlocked && activeIndex == tgProfile.index
    val isViewingFb = isUnlocked && activeIndex == fbProfile.index
    val nextTg = scheduleManager.evaluateAndTick(SiteFamily.TELEGRAM, isViewingTg)
    val nextFb = scheduleManager.evaluateAndTick(SiteFamily.FACEBOOK, isViewingFb)
    tgStatus = nextTg
    fbStatus = nextFb

    if (!nextTg.isAllowed && tabStates[tgProfile.index]?.isInitialized == true) {
      webViewPool.closeProfile(tgProfile.index)
    }
    if (!nextFb.isAllowed && tabStates[fbProfile.index]?.isInitialized == true) {
      webViewPool.closeProfile(fbProfile.index)
    }
  }

  fun selectTab(targetIndex: Int) {
    showDownloads = false
    showSettings = false
    if (activeIndex == fbProfile.index && targetIndex != fbProfile.index) {
      scheduleManager.onLeaveSite(SiteFamily.FACEBOOK)
    }
    if (targetIndex == WorkspaceConfig.HOME_INDEX) {
      webViewPool.selectHome()
      syncScheduleAndEnforce()
      return
    }
    val profile = WorkspaceConfig.PROFILES.getOrNull(targetIndex) ?: return
    val status =
      when (profile.family) {
        SiteFamily.TELEGRAM -> scheduleManager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = true)
        SiteFamily.FACEBOOK -> scheduleManager.evaluateAndTick(SiteFamily.FACEBOOK, isCurrentlyViewing = true)
        else -> ScheduleAccessStatus(isAllowed = true)
      }
    if (profile.family == SiteFamily.TELEGRAM) tgStatus = status
    if (profile.family == SiteFamily.FACEBOOK) fbStatus = status

    if (status.isAllowed) {
      webViewPool.selectProfile(targetIndex)
    } else {
      webViewPool.closeProfile(targetIndex)
      webViewPool.selectIndexWithoutLoading(targetIndex)
    }
  }

  fun closeTab(targetIndex: Int) {
    val profile = WorkspaceConfig.PROFILES.getOrNull(targetIndex) ?: return
    if (profile.family == SiteFamily.FACEBOOK && activeIndex == targetIndex) {
      scheduleManager.onLeaveSite(SiteFamily.FACEBOOK)
    }
    webViewPool.closeProfile(targetIndex)
    if (activeIndex == targetIndex) {
      webViewPool.selectHome()
    }
    syncScheduleAndEnforce()
  }

  LaunchedEffect(isUnlocked, activeIndex) {
    while (true) {
      syncScheduleAndEnforce()
      delay(1000L)
    }
  }

  LaunchedEffect(blockedUrlEvent) {
    if (blockedUrlEvent != null) {
      delay(2600L)
      onClearBlockedUrl()
    }
  }

  LaunchedEffect(downloadStatusEvent) {
    if (downloadStatusEvent != null) {
      delay(2600L)
      onClearDownloadStatus()
    }
  }

  LaunchedEffect(showExitHint) {
    if (showExitHint) {
      delay(2000L)
      showExitHint = false
    }
  }

  if (isUnlocked) {
    BackHandler {
      if (webViewPool.goBackActive()) {
        return@BackHandler
      }
      if (activeIndex == WorkspaceConfig.HOME_INDEX && showDownloads) {
        showDownloads = false
        return@BackHandler
      }
      if (activeIndex == WorkspaceConfig.HOME_INDEX && showSettings) {
        showSettings = false
        return@BackHandler
      }
      if (activeIndex != WorkspaceConfig.HOME_INDEX) {
        selectTab(WorkspaceConfig.HOME_INDEX)
        return@BackHandler
      }
      val now = System.currentTimeMillis()
      if (now - lastBackPressMs <= 2000L) {
        onExitRequested()
      } else {
        lastBackPressMs = now
        showExitHint = true
      }
    }
  }

  val activeProfile = WorkspaceConfig.PROFILES.getOrNull(activeIndex)
  val activeTabState =
    if (activeProfile != null) tabStates[activeProfile.index] ?: ProfileTabState() else null
  val activeScheduleStatus =
    when (activeProfile?.family) {
      SiteFamily.TELEGRAM -> tgStatus
      SiteFamily.FACEBOOK -> fbStatus
      else -> null
    }
  val isActiveSiteLocked = activeScheduleStatus != null && !activeScheduleStatus.isAllowed

  Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
      containerColor = ObsidianBg,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
      WorkspaceImeLayout(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        content = {
          Box(
            modifier = Modifier.fillMaxWidth().statusBarsPadding(),
          ) {
            // Persistent WebView host stays mounted even on Home or LockScreen so opened sites stay live
            AndroidView(
              factory = { webViewPool.containerView },
              modifier = Modifier.fillMaxSize(),
            )

            if (activeIndex == WorkspaceConfig.HOME_INDEX) {
              if (showDownloads) {
                LaunchedEffect(Unit) { downloadManager.refreshAndPruneMissing() }
                DownloadsScreen(
                  downloads = downloads,
                  onBack = { showDownloads = false },
                  onDeleteItem = { item -> downloadManager.deleteItem(item) },
                )
              } else if (showSettings) {
                LaunchedEffect(Unit) { onRefreshBiometricAvailability() }
                SettingsScreen(
                  isFingerprintEnabled = isFingerprintEnabled,
                  biometricAvailability = biometricAvailability,
                  onFingerprintEnabledChanged = onFingerprintEnabledChanged,
                  onRefreshAvailability = onRefreshBiometricAvailability,
                  onBack = { showSettings = false },
                )
              } else {
                HomeDashboard(
                  tabStates = tabStates,
                  tgStatus = tgStatus,
                  fbStatus = fbStatus,
                  downloadsCount = downloads.size,
                  isFingerprintEnabled = isFingerprintEnabled,
                  onSelectProfile = { index -> selectTab(index) },
                  onCloseProfile = { index -> closeTab(index) },
                  onOpenDownloads = { showDownloads = true },
                  onOpenSettings = { showSettings = true },
                )
              }
            } else if (activeProfile != null) {
              if (isActiveSiteLocked && activeScheduleStatus != null) {
                SiteScheduleLockedOverlay(
                  profile = activeProfile,
                  status = activeScheduleStatus,
                )
              } else {
                if (activeTabState?.isLoading == true && !isPopupOpen) {
                  LinearProgressIndicator(
                    progress = { (activeTabState.progress.coerceIn(5, 100)) / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
                    color = EmeraldPrimary,
                    trackColor = Color.Transparent,
                  )
                }

                if (!isPopupOpen && activeTabState?.hasLoadError == true) {
                  LoadErrorOverlay(
                    profile = activeProfile,
                    errorDescription = activeTabState.loadErrorDescription,
                    onRetry = { webViewPool.reloadActive() },
                  )
                }

                // Telegram keeps its compact floating pill; Facebook shows only a plain timer number.
                if (!isPopupOpen && activeProfile.family == SiteFamily.TELEGRAM) {
                  SiteControlsFloatingPill(
                    remainingSeconds = activeScheduleStatus?.remainingSeconds ?: 0L,
                    isDesktopMode = activeTabState?.isDesktopMode ?: activeProfile.defaultDesktopMode,
                    onToggleDesktop = { webViewPool.toggleDesktopModeActive() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                  )
                } else if (!isPopupOpen && activeProfile.family == SiteFamily.FACEBOOK) {
                  FacebookPlainTimer(
                    remainingSeconds = activeScheduleStatus?.remainingSeconds ?: 0L,
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                  )
                }
              }
            }

            androidx.compose.animation.AnimatedVisibility(
              visible = isPopupOpen,
              enter = fadeIn(),
              exit = fadeOut(),
              modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
            ) {
              Surface(
                color = TerminalSurface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, TerminalBorder),
              ) {
                Row(
                  modifier =
                    Modifier.clickable { webViewPool.closePopup() }
                      .padding(horizontal = 10.dp, vertical = 6.dp)
                      .testTag("btn_close_popup"),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_close_popup),
                    tint = SlateTextPrimary,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(
                    text = stringResource(R.string.action_close_popup),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SlateTextPrimary,
                  )
                }
              }
            }

            androidx.compose.animation.AnimatedVisibility(
              visible = blockedUrlEvent != null,
              enter = fadeIn() + expandVertically(),
              exit = fadeOut() + shrinkVertically(),
              modifier =
                Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
              BlockedDomainBanner(blockedUrl = blockedUrlEvent.orEmpty())
            }

            androidx.compose.animation.AnimatedVisibility(
              visible = blockedUrlEvent == null && downloadStatusEvent != null,
              enter = fadeIn() + expandVertically(),
              exit = fadeOut() + shrinkVertically(),
              modifier =
                Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
              Surface(
                color = TerminalSurfaceElevated.copy(alpha = 0.96f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.5f)),
                shadowElevation = 6.dp,
              ) {
                Text(
                  text = downloadStatusEvent.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = SlateTextPrimary,
                  modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                )
              }
            }

            androidx.compose.animation.AnimatedVisibility(
              visible = showExitHint,
              enter = fadeIn(),
              exit = fadeOut(),
              modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            ) {
              Surface(
                color = TerminalSurfaceElevated.copy(alpha = 0.95f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, TerminalBorder),
              ) {
                Text(
                  text = "Press back again to exit",
                  style = MaterialTheme.typography.bodyMedium,
                  color = SlateTextPrimary,
                  modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
              }
            }
          }
        },
        bottomBar = {
          val openedBottomProfiles =
            remember(openOrder) {
              openOrder
                .take(WorkspaceConfig.MAX_BOTTOM_BAR_TABS)
                .mapNotNull { index -> WorkspaceConfig.PROFILES.getOrNull(index) }
            }
          val canToggleDesktop =
            activeProfile != null && !isActiveSiteLocked && !isPopupOpen
          val isDesktopModeActive =
            if (canToggleDesktop) {
              activeTabState?.isDesktopMode ?: activeProfile.defaultDesktopMode
            } else {
              false
            }
          ScrollableWorkspaceBottomBar(
            openedProfiles = openedBottomProfiles,
            activeIndex = activeIndex,
            isDesktopModeActive = isDesktopModeActive,
            onSelectProfile = { index -> selectTab(index) },
            onToggleDesktop = {
              if (canToggleDesktop) {
                webViewPool.toggleDesktopModeActive()
              }
            },
            onReload = {
              if (activeIndex == WorkspaceConfig.HOME_INDEX || isActiveSiteLocked) {
                syncScheduleAndEnforce()
              } else {
                webViewPool.reloadActive()
              }
            },
          )
        },
      )
    }

    if (!isUnlocked) {
      LockScreen(
        isFingerprintEnabled = isFingerprintEnabled,
        biometricAvailability = biometricAvailability,
        onUnlocked = onUnlocked,
        onBackPressed = onMinimizeRequested,
      )
    }
  }
}

/**
 * Lays out [content] above [bottomBar] when the keyboard is hidden, and smoothly shrinks
 * [content] above the IME while keeping [bottomBar] hidden underneath when the IME opens.
 */
@Composable
internal fun WorkspaceImeLayout(
  modifier: Modifier = Modifier,
  imeInsets: WindowInsets = WindowInsets.ime,
  content: @Composable () -> Unit,
  bottomBar: @Composable () -> Unit,
) {
  Layout(
    modifier = modifier,
    content = {
      content()
      bottomBar()
    },
  ) { measurables, constraints ->
    val contentMeasurable = measurables[0]
    val bottomBarMeasurable = measurables[1]

    val bottomBarPlaceable =
      bottomBarMeasurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val bottomBarHeight = bottomBarPlaceable.height
    val imeBottomPx = imeInsets.getBottom(this)
    val effectiveBottomInset =
      maxOf(bottomBarHeight, imeBottomPx).coerceAtMost(constraints.maxHeight)
    val contentHeight = (constraints.maxHeight - effectiveBottomInset).coerceAtLeast(0)

    val contentPlaceable =
      contentMeasurable.measure(
        Constraints.fixed(width = constraints.maxWidth, height = contentHeight),
      )

    layout(constraints.maxWidth, constraints.maxHeight) {
      contentPlaceable.placeRelative(0, 0)
      if (imeBottomPx < bottomBarHeight) {
        bottomBarPlaceable.placeRelative(0, constraints.maxHeight - bottomBarHeight)
      }
    }
  }
}
