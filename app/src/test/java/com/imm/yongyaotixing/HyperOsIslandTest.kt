package com.imm.yongyaotixing

import com.google.gson.JsonParser
import com.imm.yongyaotixing.alarm.HyperOsIslandHelper
import com.imm.yongyaotixing.alarm.ReminderPlan
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.ReminderSettings
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HyperOsIslandTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val date = LocalDate.of(2026, 12, 15)

    private fun buildPlan(
        hour: Int = 8,
        minute: Int = 30,
        label: String = "私人时段",
        earlyMinutes: Int = 30
    ): ReminderPlan {
        val slot = SlotConfig(
            code = "morning",
            hour = hour,
            minute = minute,
            label = label,
            earlyReminderMinutes = earlyMinutes,
            reminderType = SlotReminderType.ALARM
        )
        val med = Medication(id = "med_1", name = "私人测试药名", slots = listOf(slot.code))
        return requireNotNull(
            ReminderPlan.resolve(
                slot = slot,
                date = date,
                firstCode = slot.code,
                medications = listOf(med),
                settings = ReminderSettings(),
                taken = emptySet(),
                zone = zone
            )
        )
    }

    @Test
    fun earlyCountdownJson_matchesHyperOsProtocolAndHasSingleAction() {
        val plan = buildPlan()
        val nowRegular = plan.dueAt - 15 * 60_000L
        val regularJson = HyperOsIslandHelper.buildFocusParamJson(
            plan = plan,
            early = true,
            nowMillis = nowRegular,
            upcoming = false,
            quiet = false
        )
        val regularRoot = JsonParser.parseString(regularJson).asJsonObject
        val v2 = regularRoot.getAsJsonObject("param_v2")

        assertEquals(3, v2.get("protocol").asInt)
        assertTrue(v2.get("updatable").asBoolean)
        assertFalse(v2.get("enableFloat").asBoolean)

        val hintInfo = v2.getAsJsonObject("hintInfo")
        assertFalse(hintInfo.has("actionInfo"))
        val hintTimer = hintInfo.getAsJsonObject("timerInfo")
        assertEquals(-1, hintTimer.get("timerType").asInt)
        assertEquals(plan.dueAt, hintTimer.get("timerWhen").asLong)

        val textButtons = v2.getAsJsonArray("textButton")
        assertEquals(1, textButtons.size())
        assertEquals(
            HyperOsIslandHelper.ACTION_TAKE_MED_LABEL,
            textButtons[0].asJsonObject.get("actionTitle").asString
        )

        val paramIsland = v2.getAsJsonObject("param_island")
        val bigArea = paramIsland.getAsJsonObject("bigIslandArea")
        val digitTimer = bigArea.getAsJsonObject("sameWidthDigitInfo").getAsJsonObject("timerInfo")
        assertEquals(-1, digitTimer.get("timerType").asInt)
        assertEquals(plan.dueAt, digitTimer.get("timerWhen").asLong)

        val smallArea = paramIsland.getAsJsonObject("smallIslandArea")
        assertEquals(
            HyperOsIslandHelper.PIC_SMALL_KEY,
            smallArea.getAsJsonObject("picInfo").get("pic").asString
        )

        // 最后 10 秒临近预告态允许主动浮出上岛
        val nowUpcoming = plan.dueAt - 5_000L
        val upcomingJson = HyperOsIslandHelper.buildFocusParamJson(
            plan = plan,
            early = true,
            nowMillis = nowUpcoming,
            upcoming = true,
            quiet = false
        )
        val upcomingV2 = JsonParser.parseString(upcomingJson).asJsonObject.getAsJsonObject("param_v2")
        assertTrue(upcomingV2.get("enableFloat").asBoolean)
    }

    @Test
    fun dueAlarmJson_omitsHintInfoAndTogglesEnableFloatByQuietState() {
        val plan = buildPlan()
        val nowDue = plan.dueAt

        val ringingJson = HyperOsIslandHelper.buildFocusParamJson(
            plan = plan,
            early = false,
            nowMillis = nowDue,
            upcoming = false,
            quiet = false
        )
        val ringingV2 = JsonParser.parseString(ringingJson).asJsonObject.getAsJsonObject("param_v2")
        assertFalse(ringingV2.has("hintInfo"))
        assertNull(ringingV2.get("hintInfo"))
        assertTrue(ringingV2.get("enableFloat").asBoolean)
        assertEquals("该吃药啦", ringingV2.getAsJsonObject("baseInfo").get("title").asString)

        val textButtons = ringingV2.getAsJsonArray("textButton")
        assertEquals(1, textButtons.size())
        assertEquals("去吃药", textButtons[0].asJsonObject.get("actionTitle").asString)

        val rightInfo = ringingV2.getAsJsonObject("param_island")
            .getAsJsonObject("bigIslandArea")
            .getAsJsonObject("imageTextInfoRight")
            .getAsJsonObject("textInfo")
        assertEquals("去吃药", rightInfo.get("title").asString)

        val quietJson = HyperOsIslandHelper.buildFocusParamJson(
            plan = plan,
            early = false,
            nowMillis = nowDue,
            upcoming = false,
            quiet = true
        )
        val quietV2 = JsonParser.parseString(quietJson).asJsonObject.getAsJsonObject("param_v2")
        assertFalse(quietV2.get("enableFloat").asBoolean)
    }

    @Test
    fun payloadSize_isWithinHyperOs3KbLimitAndRespectsPrivacy() {
        val plan = buildPlan(hour = 8, minute = 30, label = "私人时段")
        val payloads = listOf(
            HyperOsIslandHelper.buildFocusParamJson(plan, early = true, nowMillis = plan.dueAt - 120_000L, upcoming = false, quiet = false),
            HyperOsIslandHelper.buildFocusParamJson(plan, early = true, nowMillis = plan.dueAt - 5_000L, upcoming = true, quiet = false),
            HyperOsIslandHelper.buildFocusParamJson(plan, early = false, nowMillis = plan.dueAt, upcoming = false, quiet = false),
            HyperOsIslandHelper.buildFocusParamJson(plan, early = false, nowMillis = plan.dueAt + 30_000L, upcoming = false, quiet = true)
        )
        for (json in payloads) {
            val bytes = json.toByteArray(Charsets.UTF_8).size
            assertTrue("Payload exceeds 3072 bytes: $bytes", bytes <= HyperOsIslandHelper.MAX_PAYLOAD_BYTES)
            assertFalse("Slot label leaked into payload", json.contains("私人时段"))
            assertFalse("Medication name leaked into payload", json.contains("私人测试药名"))
            assertTrue("Planned time 8:30 missing from payload", json.contains("8:30"))
        }
    }
}
