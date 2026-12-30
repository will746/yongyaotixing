package com.imm.yongyaotixing

import com.imm.yongyaotixing.ui.settings.BackgroundAccess
import com.imm.yongyaotixing.ui.settings.ReminderAccess
import com.imm.yongyaotixing.ui.settings.ReminderAccessState
import com.imm.yongyaotixing.ui.settings.usesXiaomiSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderAccessTest {
    private val ready = ReminderAccessState(
        exactAlarm = true, notifications = true, fullScreen = true, overlay = true,
        background = BackgroundAccess.Android(batteryExempt = true)
    )

    @Test
    fun deviceFamily_selectsOneBatterySettingsRoute() {
        assertTrue(usesXiaomiSettings("Xiaomi", "Xiaomi"))
        assertTrue(usesXiaomiSettings("XIAOMI", "Other"))
        assertTrue(usesXiaomiSettings("Other", "Redmi"))
        assertFalse(usesXiaomiSettings("Other", "POCO"))
        assertFalse(usesXiaomiSettings("Xiaomi", "poco"))
        assertFalse(usesXiaomiSettings("OPPO", "OPPO"))
        assertFalse(usesXiaomiSettings("Google", "google"))
    }

    @Test
    fun nonXiaomi_needsOnlySystemChecks() {
        assertNull(ready.next)
        assertEquals(ReminderAccess.BATTERY, ready.copy(background = BackgroundAccess.Android(false)).next)
    }

    @Test
    fun missingPermissions_areGuidedInDisplayOrder() {
        var state = ReminderAccessState(
            exactAlarm = false, notifications = false, fullScreen = false, overlay = false,
            background = BackgroundAccess.Xiaomi(reviewed = false)
        )
        assertEquals(ReminderAccess.EXACT_ALARM, state.next)
        state = state.copy(exactAlarm = true)
        assertEquals(ReminderAccess.NOTIFICATIONS, state.next)
        state = state.copy(notifications = true)
        assertEquals(ReminderAccess.FULL_SCREEN, state.next)
        state = state.copy(fullScreen = true)
        assertEquals(ReminderAccess.OVERLAY, state.next)
        state = state.copy(overlay = true)
        assertEquals(ReminderAccess.AUTO_START, state.next)
        assertNull(state.copy(background = BackgroundAccess.Xiaomi(reviewed = true)).next)
    }

    @Test
    fun detectedAccess_leavesOnlyThePowerPolicyForManualReview() {
        val access = BackgroundAccess.Xiaomi(
            reviewed = false, autoStart = true, lockScreen = true, backgroundPopup = true
        )
        assertEquals(true, access.lockAndPopup)
        assertEquals(ReminderAccess.BATTERY, access.next)
        assertEquals("我已核对省电策略", access.reviewLabel)
        assertNull(access.copy(reviewed = true).next)
    }

    @Test
    fun unknownStatus_isNeverPromotedToGrantedByConfirmation() {
        val access = BackgroundAccess.Xiaomi(reviewed = false, autoStart = true, lockScreen = true)
        assertNull(access.lockAndPopup)
        assertEquals("我已核对剩余 2 项", access.reviewLabel)
        assertNull(access.copy(reviewed = true).lockAndPopup)
        assertNull(BackgroundAccess.Xiaomi(reviewed = true).autoStart)
    }

    @Test
    fun detectedDenial_relocksTheCorrectRowAfterManualReview() {
        val access = BackgroundAccess.Xiaomi(
            reviewed = true, autoStart = false, lockScreen = false, backgroundPopup = true
        )
        assertEquals(ReminderAccess.AUTO_START, ready.copy(background = access).next)
        val startAllowed = access.copy(autoStart = true)
        assertEquals(false, startAllowed.lockAndPopup)
        assertEquals(ReminderAccess.LOCK_AND_POPUP, ready.copy(background = startAllowed).next)
        assertEquals(ReminderAccess.LOCK_AND_POPUP, startAllowed.copy(lockScreen = true, backgroundPopup = false).next)
        assertNull(startAllowed.copy(lockScreen = true).next)
    }

    @Test
    fun xiaomiConfirmation_cannotOverrideRevokedSystemPermissions() {
        val reviewed = ready.copy(background = BackgroundAccess.Xiaomi(reviewed = true))
        assertEquals(ReminderAccess.NOTIFICATIONS, reviewed.copy(notifications = false).next)
        assertEquals(ReminderAccess.OVERLAY, reviewed.copy(overlay = false).next)
        assertEquals(ReminderAccess.EXACT_ALARM, reviewed.copy(exactAlarm = false).next)
        assertEquals(ReminderAccess.FULL_SCREEN, reviewed.copy(fullScreen = false).next)
    }
}
