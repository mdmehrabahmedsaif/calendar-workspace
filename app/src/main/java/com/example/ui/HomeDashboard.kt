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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ProfileTabState
import com.example.model.SiteFamily
import com.example.model.WorkspaceConfig
import com.example.model.WorkspaceProfile
import com.example.security.ScheduleAccessStatus
import com.example.security.SiteScheduleManager
import com.example.ui.theme.AlertRed
import com.example.ui.theme.CyanMail
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateTextMuted
import com.example.ui.theme.SlateTextPrimary
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.TerminalBorder
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TerminalSurfaceElevated

@Composable
fun HomeDashboard(
  tabStates: Map<Int, ProfileTabState>,
  tgStatus: ScheduleAccessStatus,
  fbStatus: ScheduleAccessStatus,
  downloadsCount: Int = 0,
  isFingerprintEnabled: Boolean = false,
  onSelectProfile: (Int) -> Unit,
  onCloseProfile: (Int) -> Unit,
  onOpenDownloads: () -> Unit = {},
  onOpenSettings: () -> Unit = {},
) {
  Column(
    modifier = Modifier.fillMaxSize().background(ObsidianBg).padding(horizontal = 16.dp),
  ) {
    Spacer(modifier = Modifier.height(14.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column {
        Text(
          text = stringResource(R.string.home_header_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = SlateTextPrimary,
        )
        Text(
          text = stringResource(R.string.home_header_subtitle),
          style = MaterialTheme.typography.bodySmall,
          color = SlateTextSecondary,
        )
      }

      val openCount = tabStates.values.count { it.isInitialized }
      if (openCount > 0) {
        Surface(
          color = EmeraldContainer.copy(alpha = 0.6f),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier.size(7.dp).clip(CircleShape).background(EmeraldPrimary),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "$openCount Live",
              fontSize = 11.sp,
              fontWeight = FontWeight.SemiBold,
              color = EmeraldPrimary,
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    val sortedProfiles =
      remember(tabStates) {
        val (openProfiles, closedProfiles) =
          WorkspaceConfig.PROFILES.partition { tabStates[it.index]?.isInitialized == true }
        openProfiles + closedProfiles
      }

    LazyVerticalGrid(
      columns = GridCells.Adaptive(minSize = 108.dp),
      contentPadding = PaddingValues(bottom = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxSize().testTag("home_grid"),
    ) {
      items(sortedProfiles, key = { it.index }) { profile ->
        val isOpen = tabStates[profile.index]?.isInitialized == true
        val scheduleStatus =
          when (profile.family) {
            SiteFamily.TELEGRAM -> tgStatus
            SiteFamily.FACEBOOK -> fbStatus
            else -> null
          }

        HomeSiteCard(
          profile = profile,
          isOpen = isOpen,
          scheduleStatus = scheduleStatus,
          onClick = { onSelectProfile(profile.index) },
          onClose = { onCloseProfile(profile.index) },
        )
      }

      item(key = "downloads_card") {
        HomeDownloadsCard(
          downloadsCount = downloadsCount,
          onClick = onOpenDownloads,
        )
      }

      item(key = "settings_card") {
        HomeSettingsCard(
          isFingerprintEnabled = isFingerprintEnabled,
          onClick = onOpenSettings,
        )
      }
    }
  }
}

@Composable
private fun HomeSettingsCard(
  isFingerprintEnabled: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    color = TerminalSurface,
    shape = RoundedCornerShape(14.dp),
    border =
      BorderStroke(
        1.dp,
        if (isFingerprintEnabled) EmeraldPrimary.copy(alpha = 0.4f) else TerminalBorder,
      ),
    modifier =
      Modifier.fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .testTag("home_card_settings"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          color = CyanMail.copy(alpha = 0.16f),
          shape = RoundedCornerShape(8.dp),
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Settings,
              contentDescription = "Settings",
              tint = CyanMail,
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = "Settings",
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = SlateTextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      Spacer(modifier = Modifier.height(4.dp))

      Text(
        text = if (isFingerprintEnabled) "Fingerprint On" else "Fingerprint Off",
        fontSize = 11.sp,
        color = if (isFingerprintEnabled) EmeraldPrimary else SlateTextMuted,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun HomeDownloadsCard(
  downloadsCount: Int,
  onClick: () -> Unit,
) {
  Surface(
    color = TerminalSurface,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, TerminalBorder),
    modifier =
      Modifier.fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .testTag("home_card_downloads"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          color = EmeraldPrimary.copy(alpha = 0.16f),
          shape = RoundedCornerShape(8.dp),
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Download,
              contentDescription = "Downloads",
              tint = EmeraldPrimary,
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = "Downloads",
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = SlateTextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      Spacer(modifier = Modifier.height(4.dp))

      Text(
        text = if (downloadsCount > 0) "$downloadsCount saved" else "Gallery & Files",
        fontSize = 11.sp,
        color = if (downloadsCount > 0) EmeraldPrimary else SlateTextMuted,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun HomeSiteCard(
  profile: WorkspaceProfile,
  isOpen: Boolean,
  scheduleStatus: ScheduleAccessStatus?,
  onClick: () -> Unit,
  onClose: () -> Unit,
) {
  val isLocked = scheduleStatus != null && !scheduleStatus.isAllowed
  val borderColor =
    when {
      isOpen -> EmeraldPrimary.copy(alpha = 0.55f)
      isLocked -> AlertRed.copy(alpha = 0.35f)
      else -> TerminalBorder
    }

  Surface(
    color = if (isOpen) TerminalSurfaceElevated else TerminalSurface,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, borderColor),
    modifier =
      Modifier.fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .testTag("home_card_${profile.id}"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          color = familyAccent(profile.family).copy(alpha = 0.16f),
          shape = RoundedCornerShape(8.dp),
        ) {
          Text(
            text = profile.shortLabel,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = familyAccent(profile.family),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }

        // Green live dot + close cross icon on open cards so any active site can be closed
        if (isOpen) {
          Row(
            modifier =
              Modifier.clip(RoundedCornerShape(10.dp))
                .background(EmeraldContainer.copy(alpha = 0.55f))
                .border(1.dp, EmeraldPrimary.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                .clickable(onClick = onClose)
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .testTag("close_card_${profile.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Box(
              modifier = Modifier.size(6.dp).clip(CircleShape).background(EmeraldPrimary),
            )
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = "Close ${profile.fullName}",
              tint = SlateTextPrimary,
              modifier = Modifier.size(13.dp),
            )
          }
        } else if (isLocked) {
          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = "Locked",
            tint = AlertRed.copy(alpha = 0.85f),
            modifier = Modifier.size(14.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = profile.fullName,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = SlateTextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      if (scheduleStatus != null) {
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = if (isLocked) AlertRed else CyanMail,
            modifier = Modifier.size(11.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          val timeText =
            if (scheduleStatus.remainingSeconds > 0L) {
              SiteScheduleManager.formatDuration(scheduleStatus.remainingSeconds)
            } else if (isLocked) {
              "Closed"
            } else {
              "Ready"
            }
          Text(
            text = timeText,
            fontSize = 11.sp,
            color = if (isLocked) AlertRed else SlateTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      } else {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = if (isOpen) "Running" else "Ready",
          fontSize = 11.sp,
          color = if (isOpen) EmeraldPrimary else SlateTextMuted,
          maxLines = 1,
        )
      }
    }
  }
}

private fun familyAccent(family: SiteFamily): Color {
  return when (family) {
    SiteFamily.GROK,
    SiteFamily.DEEPSEEK -> CyanMail
    SiteFamily.CLAUDE,
    SiteFamily.KEEP_NOTE -> Color(0xFFF59E0B)
    SiteFamily.CHATGPT,
    SiteFamily.EXNESS -> EmeraldPrimary
    SiteFamily.YOUTUBE,
    SiteFamily.PINTEREST,
    SiteFamily.GMAIL -> Color(0xFFF87171)
    SiteFamily.TELEGRAM,
    SiteFamily.FACEBOOK,
    SiteFamily.GOOGLE_AI_MODE -> Color(0xFF60A5FA)
    SiteFamily.MESSENGER -> Color(0xFF38BDF8)
    SiteFamily.ARENA,
    SiteFamily.GEMINI,
    SiteFamily.NOTEBOOKLM -> Color(0xFFA78BFA)
    SiteFamily.FAMILY_LINK -> Color(0xFF34D399)
  }
}
