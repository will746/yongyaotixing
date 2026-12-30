package com.imm.yongyaotixing.ui.settings

/** 顺序与「提醒与闹钟」中的设置项一致。旧版系统不要求的权限按已满足处理。 */
internal enum class ReminderAccess {
    EXACT_ALARM, NOTIFICATIONS, FULL_SCREEN, OVERLAY, AUTO_START, BATTERY, LOCK_AND_POPUP
}

internal fun usesXiaomiSettings(manufacturer: String, brand: String): Boolean =
    !brand.equals("POCO", ignoreCase = true) &&
        listOf(manufacturer, brand).any { it.equals("Xiaomi", true) || it.equals("Redmi", true) }

/** 每台设备只走一种后台设置。小米的手动核对不代表系统授权。 */
internal sealed interface BackgroundAccess {
    data class Android(val batteryExempt: Boolean) : BackgroundAccess
    data class Xiaomi(
        val reviewed: Boolean,
        val autoStart: Boolean? = null,
        val lockScreen: Boolean? = null,
        val backgroundPopup: Boolean? = null
    ) : BackgroundAccess {
        val lockAndPopup: Boolean?
            get() = when {
                lockScreen == false || backgroundPopup == false -> false
                lockScreen == true && backgroundPopup == true -> true
                else -> null
            }

        // 系统明确拒绝的项需要重新开启，手动核对只适用于无法读取的项。
        val denied: ReminderAccess?
            get() = when {
                autoStart == false -> ReminderAccess.AUTO_START
                lockAndPopup == false -> ReminderAccess.LOCK_AND_POPUP
                else -> null
            }

        val next: ReminderAccess?
            get() = denied ?: when {
                reviewed -> null
                autoStart == null -> ReminderAccess.AUTO_START
                else -> ReminderAccess.BATTERY
            }

        val reviewLabel: String
            get() = when {
                autoStart == true && lockAndPopup == true -> "我已核对省电策略"
                autoStart == null && lockAndPopup == null -> "我已核对以上 3 项"
                else -> "我已核对剩余 2 项"
            }
    }
}

internal data class ReminderAccessState(
    val exactAlarm: Boolean,
    val notifications: Boolean,
    val fullScreen: Boolean,
    val overlay: Boolean,
    val background: BackgroundAccess
) {
    val next: ReminderAccess?
        get() = when {
            !exactAlarm -> ReminderAccess.EXACT_ALARM
            !notifications -> ReminderAccess.NOTIFICATIONS
            !fullScreen -> ReminderAccess.FULL_SCREEN
            !overlay -> ReminderAccess.OVERLAY
            background is BackgroundAccess.Android && !background.batteryExempt -> ReminderAccess.BATTERY
            background is BackgroundAccess.Xiaomi -> background.next
            else -> null
        }
}
