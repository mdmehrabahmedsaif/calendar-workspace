package com.example

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.test.core.app.ApplicationProvider
import com.example.security.BiometricAvailability
import com.example.security.FingerprintLockManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FingerprintLockTest {

  @Test
  fun defaultIsDisabledAndCanToggleOnAndOffWithPersistence() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = FingerprintLockManager(context)

    assertFalse(manager.isEnabled())

    manager.setEnabled(true)
    assertTrue(manager.isEnabled())
    // Re-create manager to verify SharedPreferences persistence
    assertTrue(FingerprintLockManager(context).isEnabled())

    manager.setEnabled(false)
    assertFalse(manager.isEnabled())
    assertFalse(FingerprintLockManager(context).isEnabled())
  }

  @Test
  fun nullContextWorksInMemory() {
    val manager = FingerprintLockManager(context = null)
    assertFalse(manager.isEnabled())
    assertEquals(BiometricAvailability.UNAVAILABLE, manager.checkAvailability())

    manager.setEnabled(true)
    assertTrue(manager.isEnabled())

    manager.setEnabled(false)
    assertFalse(manager.isEnabled())
  }

  @Test
  fun biometricManagerResultCodesMapProperly() {
    assertEquals(
      BiometricAvailability.AVAILABLE,
      FingerprintLockManager.mapCanAuthenticateResult(BiometricManager.BIOMETRIC_SUCCESS),
    )
    assertEquals(
      BiometricAvailability.NONE_ENROLLED,
      FingerprintLockManager.mapCanAuthenticateResult(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED),
    )
    assertEquals(
      BiometricAvailability.NO_HARDWARE,
      FingerprintLockManager.mapCanAuthenticateResult(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE),
    )
    assertEquals(
      BiometricAvailability.HW_UNAVAILABLE,
      FingerprintLockManager.mapCanAuthenticateResult(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE),
    )
    assertEquals(
      BiometricAvailability.UNAVAILABLE,
      FingerprintLockManager.mapCanAuthenticateResult(BiometricManager.BIOMETRIC_STATUS_UNKNOWN),
    )
  }

  @Test
  fun cancelErrorCodesAreRecognized() {
    assertTrue(FingerprintLockManager.isCancelError(BiometricPrompt.ERROR_NEGATIVE_BUTTON))
    assertTrue(FingerprintLockManager.isCancelError(BiometricPrompt.ERROR_USER_CANCELED))
    assertTrue(FingerprintLockManager.isCancelError(BiometricPrompt.ERROR_CANCELED))
    assertFalse(FingerprintLockManager.isCancelError(BiometricPrompt.ERROR_LOCKOUT))
    assertFalse(FingerprintLockManager.isCancelError(BiometricPrompt.ERROR_HW_UNAVAILABLE))
  }
}
