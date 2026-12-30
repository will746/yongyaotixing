package com.imm.yongyaotixing.ui.settings

import android.app.AppOpsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager

private const val GUIDE_PREFS = "reminder_access_guide"
private const val REVIEWED = "xiaomi_reviewed"

private const val AUTO_START = 10008
private const val SHOW_WHEN_LOCKED = 10020
private const val BACKGROUND_POPUP = 10021

internal fun readBackgroundAccess(context: Context): BackgroundAccess {
    if (!usesXiaomiSettings(Build.MANUFACTURER, Build.BRAND)) {
        val power = context.getSystemService(PowerManager::class.java)
        return BackgroundAccess.Android(power.isIgnoringBatteryOptimizations(context.packageName))
    }
    val reviewed = context.getSharedPreferences(GUIDE_PREFS, Context.MODE_PRIVATE).getBoolean(REVIEWED, false)
    val ops = context.getSystemService(AppOpsManager::class.java)
    // 厂商的数字操作码接口并非所有系统都提供。只读本应用，不可用时保留手动检查。
    val check = runCatching {
        AppOpsManager::class.java.getMethod(
            "checkOpNoThrow", Integer.TYPE, Integer.TYPE, String::class.java
        )
    }.getOrNull() ?: return BackgroundAccess.Xiaomi(reviewed)
    fun allowed(op: Int): Boolean? {
        val mode = runCatching {
            check.invoke(ops, op, context.applicationInfo.uid, context.packageName) as? Int
        }.getOrNull()
        return when (mode) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_IGNORED -> false
            else -> null
        }
    }
    return BackgroundAccess.Xiaomi(
        reviewed = reviewed,
        autoStart = allowed(AUTO_START),
        lockScreen = allowed(SHOW_WHEN_LOCKED),
        backgroundPopup = allowed(BACKGROUND_POPUP)
    )
}

internal fun confirmBackgroundReview(context: Context) {
    context.getSharedPreferences(GUIDE_PREFS, Context.MODE_PRIVATE).edit().putBoolean(REVIEWED, true).apply()
}
