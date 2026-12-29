package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.R
import com.example.security.AppLockManager
import com.example.security.BiometricAvailability
import com.example.security.FingerprintLockManager
import com.example.security.LockAttemptController
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateTextPrimary
import com.example.ui.theme.SlateTextSecondary
import com.example.ui.theme.TerminalBorder
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TerminalSurfaceElevated

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LockScreen(
  isFingerprintEnabled: Boolean = false,
  biometricAvailability: BiometricAvailability = BiometricAvailability.UNAVAILABLE,
  onUnlocked: () -> Unit,
  onBackPressed: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val lockController = remember { LockAttemptController(context.applicationContext) }
  val promptTitle = stringResource(R.string.biometric_prompt_unlock_title)
  val promptSubtitle = stringResource(R.string.biometric_prompt_unlock_subtitle)
  val usePasscodeText = stringResource(R.string.biometric_prompt_use_passcode)

  var enteredDigits by remember { mutableStateOf("") }
  var attemptCountedForInput by remember { mutableStateOf(false) }
  var autoPromptShown by remember { mutableStateOf(false) }

  val showFingerprintButton =
    isFingerprintEnabled && biometricAvailability == BiometricAvailability.AVAILABLE

  fun triggerFingerprintPrompt() {
    val activity = context as? FragmentActivity ?: return
    if (!showFingerprintButton) return
    FingerprintLockManager.authenticate(
      activity = activity,
      title = promptTitle,
      subtitle = promptSubtitle,
      negativeButtonText = usePasscodeText,
      onSuccess = {
        lockController.resetAttempts()
        enteredDigits = ""
        attemptCountedForInput = false
        onUnlocked()
      },
    )
  }

  LaunchedEffect(showFingerprintButton, lifecycleOwner) {
    if (showFingerprintButton && !autoPromptShown) {
      lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        if (!autoPromptShown) {
          autoPromptShown = true
          triggerFingerprintPrompt()
        }
      }
    }
  }

  BackHandler { onBackPressed() }

  fun appendDigit(digit: String) {
    if (enteredDigits.length >= AppLockManager.MAX_INTRUDER_DIGITS) {
      return
    }
    val next = enteredDigits + digit
    enteredDigits = next

    val isInSilentLockout = lockController.getRemainingLockoutSeconds() > 0L
    if (!isInSilentLockout && AppLockManager.shouldUnlock(next)) {
      lockController.resetAttempts()
      enteredDigits = ""
      attemptCountedForInput = false
      onUnlocked()
      return
    }

    if (next.length >= AppLockManager.MAX_INTRUDER_DIGITS && !attemptCountedForInput) {
      attemptCountedForInput = true
      if (!isInSilentLockout) {
        lockController.recordWrongAttempt()
      }
    }
  }

  fun clearDigits() {
    val isInSilentLockout = lockController.getRemainingLockoutSeconds() > 0L
    if (!isInSilentLockout && !attemptCountedForInput && enteredDigits.length >= 6) {
      lockController.recordWrongAttempt()
    }
    enteredDigits = ""
    attemptCountedForInput = false
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(ObsidianBg)
        .statusBarsPadding()
        .navigationBarsPadding()
        .padding(horizontal = 24.dp, vertical = 20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      val keypadRows =
        listOf(
          listOf("1", "2", "3"),
          listOf("4", "5", "6"),
          listOf("7", "8", "9"),
        )

      Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        keypadRows.forEach { rowDigits ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
          ) {
            rowDigits.forEach { digit ->
              KeypadDigitButton(
                label = digit,
                testTag = "lock_key_$digit",
                onClick = { appendDigit(digit) },
              )
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          KeypadActionButton(
            testTag = "lock_key_clear",
            onClick = { clearDigits() },
          ) {
            Text(
              text = "C",
              fontSize = 18.sp,
              fontWeight = FontWeight.SemiBold,
              color = SlateTextSecondary,
            )
          }

          KeypadDigitButton(
            label = "0",
            testTag = "lock_key_0",
            onClick = { appendDigit("0") },
          )

          if (showFingerprintButton) {
            KeypadActionButton(
              testTag = "lock_key_fingerprint",
              onClick = { triggerFingerprintPrompt() },
            ) {
              Icon(
                imageVector = Icons.Rounded.Fingerprint,
                contentDescription = "Unlock with fingerprint",
                tint = EmeraldPrimary,
                modifier = Modifier.size(30.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun KeypadDigitButton(
  label: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Surface(
    color = TerminalSurfaceElevated,
    shape = CircleShape,
    border = BorderStroke(1.dp, TerminalBorder),
    modifier =
      Modifier.size(72.dp)
        .minimumInteractiveComponentSize()
        .clip(CircleShape)
        .clickable(onClick = onClick)
        .testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = label,
        fontSize = 24.sp,
        fontWeight = FontWeight.Medium,
        color = SlateTextPrimary,
      )
    }
  }
}

@Composable
private fun KeypadActionButton(
  testTag: String,
  onClick: () -> Unit,
  content: @Composable () -> Unit,
) {
  Surface(
    color = TerminalSurface,
    shape = CircleShape,
    border = BorderStroke(1.dp, TerminalBorder),
    modifier =
      Modifier.size(72.dp)
        .minimumInteractiveComponentSize()
        .clip(CircleShape)
        .clickable(onClick = onClick)
        .testTag(testTag),
  ) {
    Box(contentAlignment = Alignment.Center) {
      content()
    }
  }
}
