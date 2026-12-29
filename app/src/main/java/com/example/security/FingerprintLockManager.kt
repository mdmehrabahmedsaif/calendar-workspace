package com.example.security

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class BiometricAvailability {
  AVAILABLE,
  NONE_ENROLLED,
  NO_HARDWARE,
  HW_UNAVAILABLE,
  UNAVAILABLE,
}

class FingerprintLockManager(context: Context? = null) {
  private val appContext: Context? = context?.applicationContext
  private val prefs: SharedPreferences? =
    appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private var memEnabled: Boolean = prefs?.getBoolean(KEY_FINGERPRINT_ENABLED, false) ?: false

  fun isEnabled(): Boolean = memEnabled

  fun setEnabled(enabled: Boolean) {
    memEnabled = enabled
    prefs?.edit()?.putBoolean(KEY_FINGERPRINT_ENABLED, enabled)?.apply()
  }

  fun checkAvailability(): BiometricAvailability {
    val ctx = appContext ?: return BiometricAvailability.UNAVAILABLE
    val manager = BiometricManager.from(ctx)
    return mapCanAuthenticateResult(manager.canAuthenticate(ALLOWED_AUTHENTICATORS))
  }

  companion object {
    const val PREFS_NAME = "app_lock_prefs"
    const val KEY_FINGERPRINT_ENABLED = "fingerprint_enabled"
    const val ALLOWED_AUTHENTICATORS =
      Authenticators.BIOMETRIC_STRONG or Authenticators.BIOMETRIC_WEAK

    fun mapCanAuthenticateResult(code: Int): BiometricAvailability {
      return when (code) {
        BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAvailability.HW_UNAVAILABLE
        else -> BiometricAvailability.UNAVAILABLE
      }
    }

    fun isCancelError(errorCode: Int): Boolean {
      return errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
        errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
        errorCode == BiometricPrompt.ERROR_CANCELED
    }

    fun authenticate(
      activity: FragmentActivity,
      title: String,
      subtitle: String,
      negativeButtonText: String,
      onSuccess: () -> Unit,
      onCancelled: () -> Unit = {},
      onError: (String) -> Unit = {},
    ) {
      if (activity.isFinishing || activity.isDestroyed) {
        onCancelled()
        return
      }
      val executor = ContextCompat.getMainExecutor(activity)
      val callback =
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            super.onAuthenticationSucceeded(result)
            onSuccess()
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            super.onAuthenticationError(errorCode, errString)
            if (isCancelError(errorCode)) {
              onCancelled()
            } else {
              onError(errString.toString().ifBlank { "Fingerprint authentication failed" })
            }
          }
        }

      val promptInfo =
        BiometricPrompt.PromptInfo.Builder()
          .setTitle(title)
          .setSubtitle(subtitle)
          .setNegativeButtonText(negativeButtonText)
          .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
          .build()

      runCatching { BiometricPrompt(activity, executor, callback).authenticate(promptInfo) }
        .onFailure { err -> onError(err.message ?: "Unable to start fingerprint prompt") }
    }

    fun openBiometricEnrollSettings(context: Context) {
      val enrollIntent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
            putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, ALLOWED_AUTHENTICATORS)
          }
        } else {
          Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
      runCatching { context.startActivity(enrollIntent) }
        .onFailure {
          runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        }
    }
  }
}
