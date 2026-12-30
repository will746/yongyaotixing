package com.imm.yongyaotixing.ui.alarm

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.imm.yongyaotixing.alarm.ReminderDelivery
import com.imm.yongyaotixing.alarm.ReminderPlan
import com.imm.yongyaotixing.alarm.openTakeMedicationIntent
import com.imm.yongyaotixing.data.repository.LocalStorage
import com.imm.yongyaotixing.ui.theme.YongyaotixingTheme

/** 锁屏显示计划时间，进入 App 后才展示药名与服用操作。 */
class AlarmActivity : ComponentActivity() {
    private var reminder by mutableStateOf<ReminderPlan?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        hideSystemBars()
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        setContent {
            YongyaotixingTheme(darkTheme = false) {
                reminder?.let { plan ->
                    key(plan.key) {
                        LaunchedEffect(plan.key) {
                            ReminderDelivery.dismissedSlots.collect { code ->
                                if (code == plan.slot.code && !isFinishing) finish()
                            }
                        }
                        BackHandler { collapse(plan) }
                        ReminderScreen(
                            plan = plan, fullScreen = true, seconds = null,
                            onAction = {
                                startActivity(openTakeMedicationIntent(plan))
                                ReminderDelivery.dismiss(this@AlarmActivity, plan, early = false)
                                finish()
                            },
                            onCollapse = { collapse(plan) }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 从通知栏选择稍后提醒时，原锁屏页也应随之退出。
        if (hasFocus && !isFinishing) {
            hideSystemBars()
            refresh()
        }
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onStop() {
        reminder?.let { ReminderDelivery.fullScreenKey.compareAndSet(it.key, null) }
        super.onStop()
    }

    private fun refresh() {
        val plan = ReminderDelivery.resolve(LocalStorage(this), intent)
        if (plan == null || ReminderDelivery.isMinimized(this) || !ReminderDelivery.isActive(this, plan.slot.code, plan.dueAt, false)) {
            finish()
        } else {
            reminder = plan
            ReminderDelivery.fullScreenKey.value = plan.key
        }
    }

    private fun collapse(plan: ReminderPlan) {
        ReminderDelivery.collapseToPill(this, plan)
        finish()
    }
}
