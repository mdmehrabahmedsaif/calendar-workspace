package com.example.security

import android.content.Context
import android.content.SharedPreferences
import com.example.model.SiteFamily
import java.util.Calendar
import java.util.Locale

data class ScheduleAccessStatus(
  val isAllowed: Boolean,
  val remainingSeconds: Long = 0L,
  val reasonTitle: String = "",
  val reasonSubtitle: String = "",
)

class SiteScheduleManager(context: Context? = null) {

  private val prefs: SharedPreferences? =
    context?.getSharedPreferences("site_schedule_prefs", Context.MODE_PRIVATE)

  private var memFbActiveStartMs: Long = 0L
  private var memFbActiveWindowKey: String = ""
  private val memFbWindowUsedMs = mutableMapOf<String, Long>()

  fun evaluateAndTick(
    family: SiteFamily,
    isCurrentlyViewing: Boolean,
    nowMs: Long = System.currentTimeMillis(),
  ): ScheduleAccessStatus {
    return when (family) {
      SiteFamily.TELEGRAM -> evaluateTelegram(nowMs)
      SiteFamily.FACEBOOK -> evaluateFacebook(isCurrentlyViewing, nowMs)
      else -> ScheduleAccessStatus(isAllowed = true)
    }
  }

  private fun evaluateTelegram(nowMs: Long): ScheduleAccessStatus {
    val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
    val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val secondOfMinute = cal.get(Calendar.SECOND)
    val millisecond = cal.get(Calendar.MILLISECOND)
    val offsetInHalfHourMs =
      (minuteOfDay % 30) * 60_000L + secondOfMinute * 1_000L + millisecond

    // Every :00 and :30 window is fixed to the clock, regardless of when Telegram is opened.
    // The 22:00 window is included and runs until 22:03; the night lock starts then.
    val isWithinDaySchedule = minuteOfDay in (5 * 60)..(22 * 60 + 2)
    if (isWithinDaySchedule && offsetInHalfHourMs < TG_SESSION_MS) {
      val remainingMs = TG_SESSION_MS - offsetInHalfHourMs
      return ScheduleAccessStatus(
        isAllowed = true,
        remainingSeconds = (remainingMs + 999L) / 1_000L,
      )
    }

    val isNightLocked = minuteOfDay < 5 * 60 || minuteOfDay >= 22 * 60 + 3
    val nextOpenCal = Calendar.getInstance().apply {
      timeInMillis = nowMs
      when {
        minuteOfDay < 5 * 60 -> {
          set(Calendar.HOUR_OF_DAY, 5)
          set(Calendar.MINUTE, 0)
        }
        minuteOfDay >= 22 * 60 + 3 -> {
          add(Calendar.DAY_OF_MONTH, 1)
          set(Calendar.HOUR_OF_DAY, 5)
          set(Calendar.MINUTE, 0)
        }
        else -> {
          val nextSlotMinute = (minuteOfDay / 30 + 1) * 30
          set(Calendar.HOUR_OF_DAY, nextSlotMinute / 60)
          set(Calendar.MINUTE, nextSlotMinute % 60)
        }
      }
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val nextOpenTime =
      String.format(
        Locale.US,
        "%02d:%02d",
        nextOpenCal.get(Calendar.HOUR_OF_DAY),
        nextOpenCal.get(Calendar.MINUTE),
      )
    val remainingSeconds = ((nextOpenCal.timeInMillis - nowMs) + 999L) / 1_000L

    return ScheduleAccessStatus(
      isAllowed = false,
      remainingSeconds = remainingSeconds,
      reasonTitle = if (isNightLocked) "Telegram Locked (Night)" else "Telegram Closed",
      reasonSubtitle =
        if (isNightLocked) "Available after 05:00 AM"
        else "Next window: $nextOpenTime",
    )
  }

  private fun evaluateFacebook(isViewing: Boolean, nowMs: Long): ScheduleAccessStatus {
    val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
    val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val dayKey =
      String.format(
        Locale.US,
        "%04d-%02d-%02d",
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH),
      )

    val window =
      when {
        minuteOfDay in (7 * 60 + 30) until (9 * 60) ->
          FbWindow("${dayKey}_morning", 15L * 60L * 1000L, "Morning (07:30–09:00)")
        minuteOfDay in (14 * 60 + 30) until (16 * 60) ->
          FbWindow("${dayKey}_noon", 10L * 60L * 1000L, "Afternoon (14:30–16:00)")
        minuteOfDay in (21 * 60) until (22 * 60 + 30) ->
          FbWindow("${dayKey}_night", 15L * 60L * 1000L, "Night (21:00–22:30)")
        else -> null
      }

    if (window == null) {
      commitFacebookActiveSlice(nowMs)
      val nextLabel =
        when {
          minuteOfDay < 7 * 60 + 30 -> "Next window: 07:30 AM (15 min)"
          minuteOfDay < 14 * 60 + 30 -> "Next window: 02:30 PM (10 min)"
          minuteOfDay < 21 * 60 -> "Next window: 09:00 PM (15 min)"
          else -> "Next window: 07:30 AM tomorrow (15 min)"
        }
      return ScheduleAccessStatus(
        isAllowed = false,
        reasonTitle = "Facebook Locked",
        reasonSubtitle = nextLabel,
      )
    }

    // If user switched out of Facebook or window changed, flush elapsed time first
    if (!isViewing || memFbActiveWindowKey != window.key) {
      commitFacebookActiveSlice(nowMs)
    }

    val usedMs = getFbWindowUsedMs(window.key)
    val runningDelta =
      if (isViewing && memFbActiveWindowKey == window.key && memFbActiveStartMs > 0L) {
        (nowMs - memFbActiveStartMs).coerceAtLeast(0L)
      } else {
        0L
      }
    val totalUsed = usedMs + runningDelta

    if (totalUsed >= window.limitMs) {
      commitFacebookActiveSlice(nowMs)
      return ScheduleAccessStatus(
        isAllowed = false,
        reasonTitle = "Facebook Limit Reached",
        reasonSubtitle = "${window.label} quota finished",
      )
    }

    if (isViewing && memFbActiveStartMs == 0L) {
      memFbActiveWindowKey = window.key
      memFbActiveStartMs = nowMs
    }

    val remSec = (((window.limitMs - totalUsed) + 999L) / 1000L).coerceAtLeast(0L)
    return ScheduleAccessStatus(isAllowed = true, remainingSeconds = remSec)
  }

  fun onLeaveSite(family: SiteFamily, nowMs: Long = System.currentTimeMillis()) {
    if (family == SiteFamily.FACEBOOK) {
      commitFacebookActiveSlice(nowMs)
    }
  }

  private fun commitFacebookActiveSlice(nowMs: Long) {
    if (memFbActiveStartMs > 0L && memFbActiveWindowKey.isNotEmpty()) {
      val delta = (nowMs - memFbActiveStartMs).coerceAtLeast(0L)
      val prev = getFbWindowUsedMs(memFbActiveWindowKey)
      val updated = prev + delta
      memFbWindowUsedMs[memFbActiveWindowKey] = updated
      prefs?.edit()?.putLong("fb_used_$memFbActiveWindowKey", updated)?.apply()
    }
    memFbActiveStartMs = 0L
    memFbActiveWindowKey = ""
  }

  private fun getFbWindowUsedMs(key: String): Long {
    return memFbWindowUsedMs[key]
      ?: (prefs?.getLong("fb_used_$key", 0L) ?: 0L).also { memFbWindowUsedMs[key] = it }
  }

  private data class FbWindow(val key: String, val limitMs: Long, val label: String)

  companion object {
    const val TG_SESSION_MS = 3L * 60L * 1000L

    fun formatDuration(totalSeconds: Long): String {
      val clamped = totalSeconds.coerceAtLeast(0L)
      val mins = clamped / 60L
      val secs = clamped % 60L
      return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    fun formatCompactDuration(totalSeconds: Long): String {
      val clamped = totalSeconds.coerceAtLeast(0L)
      val mins = clamped / 60L
      val secs = clamped % 60L
      return String.format(Locale.US, "%d:%02d", mins, secs)
    }
  }
}
