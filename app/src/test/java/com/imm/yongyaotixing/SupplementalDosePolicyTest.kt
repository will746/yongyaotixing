package com.imm.yongyaotixing

import com.imm.yongyaotixing.data.model.CompletedDose
import com.imm.yongyaotixing.data.model.DoseKey
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.model.SupplementalDosePolicy
import com.imm.yongyaotixing.data.model.TakingProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class SupplementalDosePolicyTest {

    private val morningSlot = SlotConfig(
        code = "morning",
        hour = 9,
        minute = 0,
        label = "早晨",
        earlyReminderEnabled = true,
        earlyReminderMinutes = 30
    )
    private val noonSlot = SlotConfig(
        code = "noon",
        hour = 13,
        minute = 30,
        label = "中午",
        earlyReminderEnabled = true,
        earlyReminderMinutes = 30
    )
    private val eveningSlot = SlotConfig(
        code = "evening",
        hour = 20,
        minute = 30,
        label = "晚上",
        earlyReminderEnabled = true,
        earlyReminderMinutes = 30
    )

    private val medA = Medication(id = "m1", name = "氨氯地平片", slots = listOf("morning"), sortOrder = 1)
    private val medB = Medication(id = "m2", name = "阿司匹林", slots = listOf("morning"), sortOrder = 2)

    @Test
    fun triggersOnceWhenCurrentStageAlreadyCompletedAndNewMedicationAddedBeforeNextStage() {
        val slots = listOf(morningSlot, noonSlot, eveningSlot)
        val meds = listOf(medA, medB)
        val todayIso = "2026-12-25"
        val progress = mapOf(
            DoseKey(todayIso, "morning") to TakingProgress(taken = setOf("m1"))
        )
        val completedSnapshot = mapOf("morning" to setOf("m1"))

        // 10:15 仍在早晨阶段（尚未进入 13:00 开启的中午阶段）
        val prompt = SupplementalDosePolicy.evaluate(
            slotConfigs = slots,
            medications = meds,
            progressByDose = progress,
            completedSnapshotBySlot = completedSnapshot,
            remindedSlots = emptySet(),
            now = LocalDateTime.of(2026, 12, 25, 10, 15),
            defaultReminderType = SlotReminderType.FULL_SCREEN
        )

        assertNotNull(prompt)
        assertEquals("morning", prompt?.slot?.code)
        assertEquals(listOf("m2"), prompt?.pendingMedications?.map { it.id })

        // 当前阶段已提醒过一次后，不再重复弹窗
        val secondAttempt = SupplementalDosePolicy.evaluate(
            slotConfigs = slots,
            medications = meds,
            progressByDose = progress,
            completedSnapshotBySlot = completedSnapshot,
            remindedSlots = setOf("morning"),
            now = LocalDateTime.of(2026, 12, 25, 10, 45),
            defaultReminderType = SlotReminderType.FULL_SCREEN
        )
        assertNull(secondAttempt)
    }

    @Test
    fun doesNotTriggerWhenNotCompletedYetOrAlreadyEnteredNextStage() {
        val slots = listOf(morningSlot, noonSlot, eveningSlot)
        val meds = listOf(medA, medB)
        val todayIso = "2026-12-25"
        val progress = mapOf(
            DoseKey(todayIso, "morning") to TakingProgress(taken = setOf("m1"))
        )

        // 1) 早晨尚未完成过第一轮服药（快照为空）-> 不弹补服框
        val notCompletedBefore = SupplementalDosePolicy.evaluate(
            slotConfigs = slots,
            medications = meds,
            progressByDose = progress,
            completedSnapshotBySlot = emptyMap(),
            remindedSlots = emptySet(),
            now = LocalDateTime.of(2026, 12, 25, 10, 0),
            defaultReminderType = SlotReminderType.FULL_SCREEN
        )
        assertNull(notCompletedBefore)

        // 2) 已进入中午阶段（13:05，提前 30 分钟窗口已开启）-> 不再弹早晨阶段提醒
        val enteredNextStage = SupplementalDosePolicy.evaluate(
            slotConfigs = slots,
            medications = meds,
            progressByDose = progress,
            completedSnapshotBySlot = mapOf("morning" to setOf("m1")),
            remindedSlots = emptySet(),
            now = LocalDateTime.of(2026, 12, 25, 13, 5),
            defaultReminderType = SlotReminderType.FULL_SCREEN
        )
        assertNull(enteredNextStage)
    }

    @Test
    fun completedDoseSeparatesNewlyTakenFromPreviouslyTakenOnSecondPass() {
        val firstPass = CompletedDose(
            slot = morningSlot,
            medications = listOf(medA),
            previouslyTakenIds = emptySet()
        )
        assertFalse(firstPass.hasSecondPassSplit)
        assertEquals(listOf("m1"), firstPass.newlyTakenMedications.map { it.id })

        val secondPass = CompletedDose(
            slot = morningSlot,
            medications = listOf(medA, medB),
            previouslyTakenIds = setOf("m1")
        )
        assertTrue(secondPass.hasSecondPassSplit)
        assertEquals(listOf("m2"), secondPass.newlyTakenMedications.map { it.id })
        assertEquals(listOf("m1"), secondPass.previouslyTakenMedications.map { it.id })
    }
}
