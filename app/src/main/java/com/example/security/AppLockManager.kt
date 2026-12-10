package com.example.security

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar
import java.util.Locale

object AppLockManager {
  const val MAX_INTRUDER_DIGITS = 20
  const val MAX_WRONG_ATTEMPTS = 4
  const val WRONG_ATTEMPT_LOCKOUT_MS = 5L * 60L * 1000L
  const val BACKGROUND_RELOCK_MS = 2L * 60L * 1000L

  /**
   * Computes dynamic passcode: ((currentHour24 + 5) % 24) in 2 digits + minute in 2 digits + "19".
   * Example: 00:00 -> 050019, 15:44 -> 204419, 19:05 -> 000519.
   */
  fun computeExpectedPasscode(timeMillis: Long = System.currentTimeMillis()): String {
    val cal = Calendar.getInstance().apply { timeInMillis = timeMillis }
    val hour24 = cal.get(Calendar.HOUR_OF_DAY)
    val minute = cal.get(Calendar.MINUTE)
    val shiftedHour = (hour24 + 5) % 24
    return String.format(Locale.US, "%02d%02d19", shiftedHour, minute)
  }

  fun shouldUnlock(input: String, timeMillis: Long = System.currentTimeMillis()): Boolean {
    return input == computeExpectedPasscode(timeMillis)
  }

  fun shouldRelockAfterBackground(backgroundedAtElapsedMs: Long, resumedAtElapsedMs: Long): Boolean {
    if (backgroundedAtElapsedMs <= 0L) return false
    return (resumedAtElapsedMs - backgroundedAtElapsedMs) >= BACKGROUND_RELOCK_MS
  }
}

class LockAttemptController(context: Context? = null) {
  private val prefs: SharedPreferences? =
    context?.getSharedPreferences("app_lock_prefs", Context.MODE_PRIVATE)

  private var memFailedAttempts: Int = prefs?.getInt(KEY_FAILED_ATTEMPTS, 0) ?: 0
  private var memLockoutUntilMs: Long = prefs?.getLong(KEY_LOCKOUT_UNTIL_MS, 0L) ?: 0L

  fun getRemainingLockoutSeconds(nowMs: Long = System.currentTimeMillis()): Long {
    if (memLockoutUntilMs <= 0L) return 0L
    if (nowMs >= memLockoutUntilMs) {
      memLockoutUntilMs = 0L
      save()
      return 0L
    }
    return ((memLockoutUntilMs - nowMs) + 999L) / 1000L
  }

  fun recordWrongAttempt(nowMs: Long = System.currentTimeMillis()): Long {
    if (getRemainingLockoutSeconds(nowMs) > 0L) {
      return getRemainingLockoutSeconds(nowMs)
    }
    memFailedAttempts += 1
    if (memFailedAttempts >= AppLockManager.MAX_WRONG_ATTEMPTS) {
      memFailedAttempts = 0
      memLockoutUntilMs = nowMs + AppLockManager.WRONG_ATTEMPT_LOCKOUT_MS
    }
    save()
    return getRemainingLockoutSeconds(nowMs)
  }

  fun resetAttempts() {
    memFailedAttempts = 0
    memLockoutUntilMs = 0L
    save()
  }

  private fun save() {
    prefs
      ?.edit()
      ?.putInt(KEY_FAILED_ATTEMPTS, memFailedAttempts)
      ?.putLong(KEY_LOCKOUT_UNTIL_MS, memLockoutUntilMs)
      ?.apply()
  }

  companion object {
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
    private const val KEY_LOCKOUT_UNTIL_MS = "lockout_until_ms"
  }
}
