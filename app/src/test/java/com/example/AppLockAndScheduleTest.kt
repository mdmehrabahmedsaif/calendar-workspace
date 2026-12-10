package com.example

import com.example.model.SiteFamily
import com.example.security.AppLockManager
import com.example.security.SiteScheduleManager
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockAndScheduleTest {

  private fun timeAt(hour: Int, minute: Int, second: Int = 0): Long {
    return Calendar.getInstance()
      .apply {
        set(Calendar.YEAR, 2026)
        set(Calendar.MONTH, Calendar.NOVEMBER)
        set(Calendar.DAY_OF_MONTH, 17)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, second)
        set(Calendar.MILLISECOND, 0)
      }
      .timeInMillis
  }

  @Test
  fun passcodeAddsFiveHoursWithWrapAroundAndAppendsMinutePlus19() {
    assertEquals("050019", AppLockManager.computeExpectedPasscode(timeAt(0, 0)))
    assertEquals("204419", AppLockManager.computeExpectedPasscode(timeAt(15, 44)))
    assertEquals("000519", AppLockManager.computeExpectedPasscode(timeAt(19, 5)))
    assertEquals("033019", AppLockManager.computeExpectedPasscode(timeAt(22, 30)))

    assertTrue(AppLockManager.shouldUnlock("050019", timeAt(0, 0)))
    assertTrue(AppLockManager.shouldUnlock("204419", timeAt(15, 44)))
    assertFalse(AppLockManager.shouldUnlock("164419", timeAt(15, 44)))
    assertEquals(20, AppLockManager.MAX_INTRUDER_DIGITS)
  }

  @Test
  fun fourWrongAttemptsLockOutForFiveMinutesRepeatedly() {
    val controller = com.example.security.LockAttemptController(context = null)
    val startMs = 1_000_000L

    assertEquals(0L, controller.recordWrongAttempt(startMs))
    assertEquals(0L, controller.recordWrongAttempt(startMs + 1000L))
    assertEquals(0L, controller.recordWrongAttempt(startMs + 2000L))
    val lockoutSec = controller.recordWrongAttempt(startMs + 3000L)
    assertEquals(300L, lockoutSec)
    assertTrue(controller.getRemainingLockoutSeconds(startMs + 120_000L) > 0L)

    // After 5 minutes expire, 4 more wrong attempts lock out for another 5 minutes
    val afterCooldownMs = startMs + 3000L + 300_000L
    assertEquals(0L, controller.getRemainingLockoutSeconds(afterCooldownMs))
    assertEquals(0L, controller.recordWrongAttempt(afterCooldownMs))
    assertEquals(0L, controller.recordWrongAttempt(afterCooldownMs + 1000L))
    assertEquals(0L, controller.recordWrongAttempt(afterCooldownMs + 2000L))
    assertEquals(300L, controller.recordWrongAttempt(afterCooldownMs + 3000L))
  }

  @Test
  fun backgroundRelockTriggersAtTwoMinutesOrMore() {
    assertFalse(AppLockManager.shouldRelockAfterBackground(0L, 200_000L))
    assertFalse(AppLockManager.shouldRelockAfterBackground(10_000L, 129_999L))
    assertTrue(AppLockManager.shouldRelockAfterBackground(10_000L, 130_000L))
  }

  @Test
  fun telegramOpensForThreeMinutesAtFixedHalfHourMarksFromFiveToTenPm() {
    val manager = SiteScheduleManager(context = null)

    // Night lock: before 05:00, and after the included 22:00-22:03 window.
    assertFalse(manager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = true, nowMs = timeAt(4, 59)).isAllowed)
    assertFalse(manager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = true, nowMs = timeAt(22, 3)).isAllowed)
    assertFalse(manager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = true, nowMs = timeAt(22, 30)).isAllowed)

    // The fixed 05:00 window lasts exactly until 05:03.
    val startStatus = manager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = true, nowMs = timeAt(5, 0, 0))
    assertTrue(startStatus.isAllowed)
    assertEquals(180L, startStatus.remainingSeconds)

    val midStatus = manager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = true, nowMs = timeAt(5, 2, 59))
    assertTrue(midStatus.isAllowed)
    assertEquals(1L, midStatus.remainingSeconds)

    val expiredStatus = manager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = true, nowMs = timeAt(5, 3, 0))
    assertFalse(expiredStatus.isAllowed)
    assertTrue(expiredStatus.reasonSubtitle.contains("05:30"))

    // The next fixed slot starts at 05:30, independent of when the previous slot was used.
    assertFalse(manager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = true, nowMs = timeAt(5, 29, 59)).isAllowed)
    val nextSlot = manager.evaluateAndTick(SiteFamily.TELEGRAM, isCurrentlyViewing = true, nowMs = timeAt(5, 30, 0))
    assertTrue(nextSlot.isAllowed)
    assertEquals(180L, nextSlot.remainingSeconds)

    // Every half-hour mark is used; the final 22:00 window is also included.
    assertTrue(manager.evaluateAndTick(SiteFamily.TELEGRAM, true, timeAt(21, 30)).isAllowed)
    assertFalse(manager.evaluateAndTick(SiteFamily.TELEGRAM, true, timeAt(21, 33)).isAllowed)
    assertTrue(manager.evaluateAndTick(SiteFamily.TELEGRAM, true, timeAt(22, 0)).isAllowed)
    assertEquals(180L, manager.evaluateAndTick(SiteFamily.TELEGRAM, true, timeAt(22, 0)).remainingSeconds)
    assertTrue(manager.evaluateAndTick(SiteFamily.TELEGRAM, true, timeAt(22, 2, 59)).isAllowed)
  }

  @Test
  fun facebookThreeDailyWindowsWith15m10m15mQuotas() {
    val manager = SiteScheduleManager(context = null)

    // Outside windows
    assertFalse(manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(7, 29)).isAllowed)
    assertFalse(manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(10, 0)).isAllowed)
    assertFalse(manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(16, 0)).isAllowed)

    // Morning 07:30-09:00 -> 15 min quota
    val morningStart = manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(7, 30, 0))
    assertTrue(morningStart.isAllowed)
    assertEquals(15L * 60L, morningStart.remainingSeconds)

    // Use 5 min, leave, return -> 10 min left
    manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(7, 35, 0))
    manager.onLeaveSite(SiteFamily.FACEBOOK, timeAt(7, 35, 0))
    val morningResume = manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(8, 0, 0))
    assertTrue(morningResume.isAllowed)
    assertEquals(10L * 60L, morningResume.remainingSeconds)

    // Exhaust remaining 10 min -> locked for morning window
    assertFalse(manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(8, 10, 0)).isAllowed)

    // Afternoon 14:30-16:00 -> fresh 10 min quota
    val noonStart = manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(14, 30, 0))
    assertTrue(noonStart.isAllowed)
    assertEquals(10L * 60L, noonStart.remainingSeconds)
    assertFalse(manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(14, 40, 0)).isAllowed)

    // Night 21:00-22:30 -> fresh 15 min quota
    val nightStart = manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(21, 0, 0))
    assertTrue(nightStart.isAllowed)
    assertEquals(15L * 60L, nightStart.remainingSeconds)
    assertFalse(manager.evaluateAndTick(SiteFamily.FACEBOOK, true, timeAt(21, 15, 0)).isAllowed)
  }

  @Test
  fun messengerIsAlwaysAllowedUnlimited() {
    val manager = SiteScheduleManager(context = null)
    assertTrue(manager.evaluateAndTick(SiteFamily.MESSENGER, true, timeAt(3, 0)).isAllowed)
    assertTrue(manager.evaluateAndTick(SiteFamily.MESSENGER, true, timeAt(15, 0)).isAllowed)
    assertTrue(manager.evaluateAndTick(SiteFamily.MESSENGER, true, timeAt(23, 30)).isAllowed)
  }
}
