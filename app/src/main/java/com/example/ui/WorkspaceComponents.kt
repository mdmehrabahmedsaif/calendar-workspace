package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.browser.DomainPolicy
import com.example.model.ProfileTabState
import com.example.model.WorkspaceConfig
import com.example.model.WorkspaceProfile
import com.example.security.ScheduleAccessStatus
import com.example.security.SiteScheduleManager
import com.example.ui.theme.AlertRed
import com.example.ui.theme.CyanMail
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateTextPrimary
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.TerminalBorder
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TerminalSurfaceElevated

@Composable
internal fun FacebookPlainTimer(
  remainingSeconds: Long,
  modifier: Modifier = Modifier,
) {
  Text(
    text = SiteScheduleManager.formatCompactDuration(remainingSeconds),
    style =
      TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = if (remainingSeconds <= 30L) AlertRed else SlateTextPrimary,
        shadow =
          Shadow(
            color = Color.Black.copy(alpha = 0.75f),
            offset = Offset(0f, 1f),
            blurRadius = 3f,
          ),
      ),
    modifier = modifier.testTag("fb_timer_label"),
  )
}

@Composable
internal fun SiteControlsFloatingPill(
  remainingSeconds: Long,
  isDesktopMode: Boolean,
  onToggleDesktop: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = TerminalSurface.copy(alpha = 0.92f),
    shape = RoundedCornerShape(18.dp),
    border = BorderStroke(1.dp, TerminalBorder),
    shadowElevation = 4.dp,
    modifier = modifier,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Rounded.Schedule,
          contentDescription = null,
          tint = if (remainingSeconds <= 30L) AlertRed else EmeraldPrimary,
          modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = SiteScheduleManager.formatDuration(remainingSeconds),
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          color = if (remainingSeconds <= 30L) AlertRed else SlateTextPrimary,
          modifier = Modifier.testTag("site_timer_label"),
        )
      }

      Box(
        modifier = Modifier.width(1.dp).height(14.dp).background(TerminalBorder),
      )

      Row(
        modifier =
          Modifier.clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggleDesktop)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("btn_toggle_desktop"),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector =
            if (isDesktopMode) Icons.Rounded.DesktopWindows else Icons.Rounded.PhoneAndroid,
          contentDescription =
            if (isDesktopMode) stringResource(R.string.action_desktop_mode)
            else stringResource(R.string.action_mobile_mode),
          tint = if (isDesktopMode) CyanMail else SlateTextSecondary,
          modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text =
            if (isDesktopMode) stringResource(R.string.action_desktop_mode)
            else stringResource(R.string.action_mobile_mode),
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          color = if (isDesktopMode) CyanMail else SlateTextSecondary,
        )
      }
    }
  }
}

private data class BottomBarItem(
  val key: String,
  val label: String,
  val isSelected: Boolean,
  val isActionStyle: Boolean = false,
  val isDesktopActive: Boolean = false,
  val testTag: String,
  val onClick: () -> Unit,
)

@Composable
internal fun ScrollableWorkspaceBottomBar(
  openedProfiles: List<WorkspaceProfile>,
  activeIndex: Int,
  isDesktopModeActive: Boolean,
  onSelectProfile: (Int) -> Unit,
  onToggleDesktop: () -> Unit,
  onReload: () -> Unit,
) {
  val homeLabel = stringResource(R.string.tab_home)
  val desktopLabel = stringResource(R.string.action_desktop_mode)
  val reloadLabel = stringResource(R.string.tab_reload)
  val cappedProfiles = openedProfiles.take(WorkspaceConfig.MAX_BOTTOM_BAR_TABS)

  val items = buildList {
    add(
      BottomBarItem(
        key = "home",
        label = homeLabel,
        isSelected = activeIndex == WorkspaceConfig.HOME_INDEX,
        testTag = "tab_home",
        onClick = { onSelectProfile(WorkspaceConfig.HOME_INDEX) },
      )
    )
    cappedProfiles.forEach { profile ->
      add(
        BottomBarItem(
          key = profile.id,
          label = profile.shortLabel,
          isSelected = profile.index == activeIndex,
          testTag = "tab_${profile.id}",
          onClick = { onSelectProfile(profile.index) },
        )
      )
    }
    add(
      BottomBarItem(
        key = "desktop",
        label = desktopLabel,
        isSelected = isDesktopModeActive,
        isActionStyle = true,
        isDesktopActive = isDesktopModeActive,
        testTag = "btn_desktop_mode",
        onClick = onToggleDesktop,
      )
    )
    add(
      BottomBarItem(
        key = "reload",
        label = reloadLabel,
        isSelected = false,
        isActionStyle = true,
        testTag = "btn_reload_tab",
        onClick = onReload,
      )
    )
  }

  val rows: List<List<BottomBarItem>> =
    if (items.size <= 6) {
      listOf(items)
    } else {
      val firstRowCount = (items.size + 1) / 2
      listOf(items.take(firstRowCount), items.drop(firstRowCount))
    }

  val rowHeight: Dp = if (rows.size == 1) 44.dp else 36.dp
  val maxItemsInRow = rows.maxOf { it.size }
  val labelFontSize: TextUnit =
    when {
      maxItemsInRow <= 2 -> 13.sp
      maxItemsInRow == 3 -> 12.5.sp
      maxItemsInRow == 4 -> 12.sp
      maxItemsInRow == 5 -> 11.sp
      maxItemsInRow == 6 -> 10.sp
      else -> 9.sp
    }
  val pillHorizontalPadding: Dp = if (maxItemsInRow >= 7) 2.dp else 4.dp

  Surface(color = Color(0xFF0B0C0E), tonalElevation = 2.dp) {
    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
      HorizontalDivider(thickness = 1.dp, color = TerminalBorder)
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        rows.forEach { rowItems ->
          Row(
            modifier = Modifier.fillMaxWidth().height(rowHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            rowItems.forEach { item ->
              BottomTabPill(
                label = item.label,
                fontSize = labelFontSize,
                horizontalPadding = pillHorizontalPadding,
                isSelected = item.isSelected,
                isActionStyle = item.isActionStyle,
                isDesktopActive = item.isDesktopActive,
                testTag = item.testTag,
                onClick = item.onClick,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun BottomTabPill(
  label: String,
  fontSize: TextUnit,
  horizontalPadding: Dp,
  isSelected: Boolean,
  isActionStyle: Boolean,
  isDesktopActive: Boolean,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bgColor =
    when {
      isDesktopActive -> Color(0xFF0D2433)
      isActionStyle -> Color(0xFF191B1F)
      isSelected -> Color(0xFF1A1D24)
      else -> Color(0xFF131519)
    }
  val borderColor =
    when {
      isDesktopActive -> CyanMail
      isSelected -> SlateTextPrimary
      else -> TerminalBorder
    }
  val textColor =
    when {
      isDesktopActive -> CyanMail
      isSelected || isActionStyle -> SlateTextPrimary
      else -> SlateTextSecondary
    }

  Box(
    modifier =
      modifier.fillMaxHeight()
        .clip(RoundedCornerShape(8.dp))
        .background(bgColor)
        .border(
          width = if (isSelected || isDesktopActive) 1.5.dp else 1.dp,
          color = borderColor,
          shape = RoundedCornerShape(8.dp),
        )
        .clickable(onClick = onClick)
        .padding(horizontal = horizontalPadding)
        .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      fontSize = fontSize,
      fontWeight = if (isSelected || isDesktopActive) FontWeight.Bold else FontWeight.Medium,
      color = textColor,
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
internal fun SiteScheduleLockedOverlay(
  profile: WorkspaceProfile,
  status: ScheduleAccessStatus,
) {
  Box(
    modifier = Modifier.fillMaxSize().background(ObsidianBg),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      color = TerminalSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      border = BorderStroke(1.dp, AlertRed.copy(alpha = 0.4f)),
      modifier = Modifier.padding(24.dp),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = Icons.Rounded.LockClock,
          contentDescription = null,
          tint = AlertRed,
          modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
          text = status.reasonTitle.ifBlank { "${profile.fullName} Locked" },
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = SlateTextPrimary,
        )
        if (status.reasonSubtitle.isNotBlank()) {
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = status.reasonSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = SlateTextSecondary,
          )
        }
      }
    }
  }
}

@Composable
internal fun BlockedDomainBanner(blockedUrl: String) {
  val host = DomainPolicy.extractDisplayHost(blockedUrl)
  Surface(
    color = MaterialTheme.colorScheme.errorContainer,
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
    shadowElevation = 6.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Rounded.Shield,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Column {
        Text(
          text = stringResource(R.string.blocked_domain_notice),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
        )
        if (host.isNotBlank()) {
          Text(
            text = host,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
internal fun LoadErrorOverlay(
  profile: WorkspaceProfile,
  errorDescription: String?,
  onRetry: () -> Unit,
) {
  Box(
    modifier = Modifier.fillMaxSize().background(ObsidianBg.copy(alpha = 0.94f)),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      color = TerminalSurfaceElevated,
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(1.dp, TerminalBorder),
      modifier = Modifier.padding(24.dp),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = Icons.Rounded.WifiOff,
          contentDescription = null,
          tint = SlateTextSecondary,
          modifier = Modifier.size(40.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = "${profile.fullName} could not load",
          style = MaterialTheme.typography.titleSmall,
          color = SlateTextPrimary,
        )
        if (!errorDescription.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = errorDescription,
            style = MaterialTheme.typography.bodyMedium,
            color = SlateTextSecondary,
          )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onRetry, modifier = Modifier.testTag("btn_retry")) {
          Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(text = stringResource(R.string.tab_reload))
        }
      }
    }
  }
}
