package com.imm.yongyaotixing

import com.imm.yongyaotixing.data.model.DiscomfortStreak
import com.imm.yongyaotixing.data.model.DiscomfortStreakPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscomfortStreakTest {

    @Test
    fun threeConsecutiveSkipDaysPromptOnFourthDayAndSameDayMultipleSkipsAreIdempotent() {
        val day1Slot1 = DiscomfortStreakPolicy.recordSkipDay(null, "2026-12-14")
        val day1Slot2 = DiscomfortStreakPolicy.recordSkipDay(day1Slot1, "2026-12-14")
        assertEquals(DiscomfortStreak(dates = listOf("2026-12-14")), day1Slot2)
        assertEquals(1, day1Slot2.consecutiveDays)
        assertFalse(DiscomfortStreakPolicy.shouldPromptOnTaking(day1Slot2, "2026-12-15"))

        val day2 = DiscomfortStreakPolicy.recordSkipDay(day1Slot2, "2026-12-15")
        assertEquals(2, day2.consecutiveDays)
        assertFalse(DiscomfortStreakPolicy.shouldPromptOnTaking(day2, "2026-12-16"))

        val day3 = DiscomfortStreakPolicy.recordSkipDay(day2, "2026-12-16")
        assertEquals(3, day3.consecutiveDays)
        // 第三天记录当天不立刻弹，等到第四天进入服药时再提示。
        assertFalse(DiscomfortStreakPolicy.shouldPromptOnTaking(day3, "2026-12-16"))
        assertTrue(DiscomfortStreakPolicy.shouldPromptOnTaking(day3, "2026-12-17"))

        val promptedDay4 = DiscomfortStreakPolicy.markPrompted(day3, "2026-12-17")
        assertFalse(DiscomfortStreakPolicy.shouldPromptOnTaking(promptedDay4, "2026-12-17"))

        // 第四天继续全部不需要服，累计到 4 天，第五天进入服药再次提示。
        val day4 = DiscomfortStreakPolicy.recordSkipDay(promptedDay4, "2026-12-17")
        assertEquals(4, day4.consecutiveDays)
        assertTrue(DiscomfortStreakPolicy.shouldPromptOnTaking(day4, "2026-12-18"))
    }

    @Test
    fun unrecordGapAndPruneBrokenClearOrResetStreaksCleanly() {
        val day1 = DiscomfortStreakPolicy.recordSkipDay(null, "2026-12-14")
        val day2 = DiscomfortStreakPolicy.recordSkipDay(day1, "2026-12-15")
        assertEquals(day1, DiscomfortStreakPolicy.unrecordSkipDay(day2, "2026-12-15"))
        assertNull(DiscomfortStreakPolicy.unrecordSkipDay(day1, "2026-12-14"))

        // 中间间隔一天未跳过，重新开始计 1 天。
        val broken = DiscomfortStreak(dates = listOf("2026-12-13", "2026-12-14"))
        val restarted = DiscomfortStreakPolicy.recordSkipDay(broken, "2026-12-16")
        assertEquals(DiscomfortStreak(dates = listOf("2026-12-16")), restarted)

        val yesterday = DiscomfortStreak(dates = listOf("2026-12-15"))
        val today = DiscomfortStreak(dates = listOf("2026-12-16"))
        val pruned = DiscomfortStreakPolicy.pruneBroken(
            streaks = mapOf(
                "med-active-yesterday" to yesterday,
                "med-broken" to broken,
                "med-today" to today,
                "med-deleted" to today
            ),
            todayIso = "2026-12-16",
            validMedIds = setOf("med-active-yesterday", "med-broken", "med-today")
        )
        assertEquals(
            mapOf(
                "med-active-yesterday" to yesterday,
                "med-today" to today
            ),
            pruned
        )
    }
}
