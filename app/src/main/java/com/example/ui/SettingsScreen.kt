package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.security.BiometricAvailability
import com.example.security.FingerprintLockManager
import com.example.ui.theme.AlertRed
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
fun SettingsScreen(
  isFingerprintEnabled: Boolean,
  biometricAvailability: BiometricAvailability,
  onFingerprintEnabledChanged: (Boolean) -> Unit,
  onRefreshAvailability: () -> BiometricAvailability,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val enableTitle = stringResource(R.string.biometric_prompt_enable_title)
  val enableSubtitle = stringResource(R.string.biometric_prompt_enable_subtitle)
  val cancelText = stringResource(R.string.biometric_prompt_cancel)

  var feedbackMessage by remember { mutableStateOf<String?>(null) }
  var isFeedbackError by remember { mutableStateOf(false) }

  BackHandler { onBack() }

  fun handleToggle(wantEnabled: Boolean) {
    feedbackMessage = null
    isFeedbackError = false

    if (!wantEnabled) {
      onFingerprintEnabledChanged(false)
      feedbackMessage = "Fingerprint lock turned off. Passcode is still active."
      return
    }

    val latestAvailability = onRefreshAvailability()
    when (latestAvailability) {
      BiometricAvailability.AVAILABLE -> {
        val activity = context as? FragmentActivity
        if (activity == null) {
          onFingerprintEnabledChanged(true)
          feedbackMessage = "Fingerprint lock enabled."
          return
        }
        FingerprintLockManager.authenticate(
          activity = activity,
          title = enableTitle,
          subtitle = enableSubtitle,
          negativeButtonText = cancelText,
          onSuccess = {
            onFingerprintEnabledChanged(true)
            isFeedbackError = false
            feedbackMessage = "Fingerprint lock enabled."
          },
          onCancelled = {
            isFeedbackError = false
            feedbackMessage = "Fingerprint verification cancelled."
          },
          onError = { err ->
            isFeedbackError = true
            feedbackMessage = err
          },
        )
      }
      BiometricAvailability.NONE_ENROLLED -> {
        isFeedbackError = true
        feedbackMessage = "No fingerprint added on this phone. Add one in phone settings first."
      }
      BiometricAvailability.NO_HARDWARE -> {
        isFeedbackError = true
        feedbackMessage = "Fingerprint sensor is not available on this device."
      }
      BiometricAvailability.HW_UNAVAILABLE -> {
        isFeedbackError = true
        feedbackMessage = "Fingerprint sensor is temporarily unavailable. Try again later."
      }
      BiometricAvailability.UNAVAILABLE -> {
        isFeedbackError = true
        feedbackMessage = "Biometric authentication is unavailable on this device."
      }
    }
  }

  Column(
    modifier =
      Modifier.fillMaxSize()
        .background(ObsidianBg)
        .padding(horizontal = 16.dp)
        .verticalScroll(rememberScrollState()),
  ) {
    Spacer(modifier = Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.testTag("btn_settings_back"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = "Back",
          tint = SlateTextPrimary,
        )
      }
      Spacer(modifier = Modifier.width(4.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.settings_title),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = SlateTextPrimary,
        )
        Text(
          text = stringResource(R.string.settings_subtitle),
          style = MaterialTheme.typography.bodySmall,
          color = SlateTextSecondary,
        )
      }
    }

    Spacer(modifier = Modifier.height(18.dp))

    Text(
      text = "SECURITY",
      fontSize = 11.sp,
      fontWeight = FontWeight.Bold,
      color = SlateTextMuted,
      letterSpacing = 1.sp,
      modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )

    Surface(
      color = TerminalSurface,
      shape = RoundedCornerShape(16.dp),
      border =
        BorderStroke(
          1.dp,
          if (isFingerprintEnabled) EmeraldPrimary.copy(alpha = 0.45f) else TerminalBorder,
        ),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .clickable { handleToggle(!isFingerprintEnabled) }
              .padding(vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            color =
              if (isFingerprintEnabled) EmeraldPrimary.copy(alpha = 0.18f)
              else TerminalSurfaceElevated,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.size(42.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.Fingerprint,
                contentDescription = null,
                tint = if (isFingerprintEnabled) EmeraldPrimary else SlateTextSecondary,
                modifier = Modifier.size(24.dp),
              )
            }
          }

          Spacer(modifier = Modifier.width(12.dp))

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.settings_fingerprint_title),
              fontSize = 15.sp,
              fontWeight = FontWeight.SemiBold,
              color = SlateTextPrimary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = stringResource(R.string.settings_fingerprint_desc),
              fontSize = 12.sp,
              color = SlateTextSecondary,
              lineHeight = 16.sp,
            )
          }

          Spacer(modifier = Modifier.width(10.dp))

          Switch(
            checked = isFingerprintEnabled,
            onCheckedChange = { wantEnabled -> handleToggle(wantEnabled) },
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = ObsidianBg,
                checkedTrackColor = EmeraldPrimary,
                uncheckedThumbColor = SlateTextSecondary,
                uncheckedTrackColor = TerminalSurfaceElevated,
                uncheckedBorderColor = TerminalBorder,
              ),
            modifier = Modifier.testTag("switch_fingerprint_lock"),
          )
        }

        Spacer(modifier = Modifier.height(12.dp))

        val statusLabel: String
        val statusColor =
          when {
            isFingerprintEnabled && biometricAvailability == BiometricAvailability.AVAILABLE -> {
              statusLabel = "Active • Tap fingerprint or use passcode to unlock"
              EmeraldPrimary
            }
            isFingerprintEnabled && biometricAvailability != BiometricAvailability.AVAILABLE -> {
              statusLabel = "On, but no ready fingerprint found • Passcode works as fallback"
              AlertRed
            }
            biometricAvailability == BiometricAvailability.AVAILABLE -> {
              statusLabel = "Off • Fingerprint sensor is ready"
              SlateTextMuted
            }
            biometricAvailability == BiometricAvailability.NONE_ENROLLED -> {
              statusLabel = "No fingerprint enrolled in device settings"
              AlertRed
            }
            biometricAvailability == BiometricAvailability.NO_HARDWARE -> {
              statusLabel = "No fingerprint sensor on this device"
              SlateTextMuted
            }
            else -> {
              statusLabel = "Fingerprint sensor currently unavailable"
              SlateTextMuted
            }
          }

        Surface(
          color = TerminalSurfaceElevated,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, TerminalBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Lock,
              contentDescription = null,
              tint = statusColor,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = statusLabel,
              fontSize = 11.5.sp,
              color = statusColor,
              fontWeight = FontWeight.Medium,
            )
          }
        }

        if (biometricAvailability == BiometricAvailability.NONE_ENROLLED) {
          Spacer(modifier = Modifier.height(12.dp))
          Button(
            onClick = { FingerprintLockManager.openBiometricEnrollSettings(context) },
            colors =
              ButtonDefaults.buttonColors(
                containerColor = EmeraldContainer,
                contentColor = EmeraldPrimary,
              ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().testTag("btn_open_biometric_settings"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Settings,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Open Device Security Settings",
              fontSize = 13.sp,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }

        feedbackMessage?.let { msg ->
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = msg,
            fontSize = 12.sp,
            color = if (isFeedbackError) AlertRed else EmeraldPrimary,
            fontWeight = FontWeight.Medium,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))

    Surface(
      color = TerminalSurface,
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.dp, TerminalBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Rounded.Lock,
          contentDescription = null,
          tint = SlateTextSecondary,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text = "Your passcode lock always stays active as a backup even when fingerprint lock is turned on.",
          fontSize = 11.5.sp,
          color = SlateTextSecondary,
          lineHeight = 16.sp,
        )
      }
    }

    Spacer(modifier = Modifier.height(20.dp))
  }
}
