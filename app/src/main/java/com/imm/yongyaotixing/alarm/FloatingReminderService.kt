package com.imm.yongyaotixing.alarm

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.imm.yongyaotixing.data.model.DoseKey
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.repository.LocalStorage
import com.imm.yongyaotixing.ui.alarm.AlarmActivity
import com.imm.yongyaotixing.ui.alarm.CountdownPill
import com.imm.yongyaotixing.ui.alarm.FloatingReminderPanel
import com.imm.yongyaotixing.ui.alarm.ReminderScreen
import com.imm.yongyaotixing.ui.theme.YongyaotixingTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

class FloatingReminderService : Service() {
    companion object {
        const val ACTION_PREVIEW_ISLAND = "com.imm.yongyaotixing.PREVIEW_ISLAND"

        @Volatile internal var runningKey: String? = null
            private set
    }

    private val wm by lazy { getSystemService(Context.WINDOW_SERVICE) as WindowManager }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var countdownTicker: Runnable? = null
    private var screenWakeReceiver: BroadcastReceiver? = null
    private val owner = OverlayComposeLifecycleOwner()
    private var overlay: ComposeView? = null
    private var expanded by mutableStateOf(false)
    private var panel: ComposeView? = null
    private var drag: PillDrag? = null
    private var pillAlpha by mutableFloatStateOf(1f)
    private var remaining by mutableIntStateOf(0)
    private var countdown by mutableStateOf(false)
    private var isPreview by mutableStateOf(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        owner.onCreateAndResume()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                countdownTicker?.let { ticker ->
                    mainHandler.removeCallbacks(ticker)
                    mainHandler.post(ticker)
                }
            }
        }
        screenWakeReceiver = receiver
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PREVIEW_ISLAND) {
            if (!LocalStorage(this).getReminderSettings().masterEnabled) {
                Toast.makeText(this, "已关闭全部提醒，开启总开关后可预览", Toast.LENGTH_SHORT).show()
                if (overlay == null) stopSelf(startId)
                return START_NOT_STICKY
            }
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "请先开启悬浮窗权限", Toast.LENGTH_SHORT).show()
                if (overlay == null) stopSelf(startId)
                return START_NOT_STICKY
            }
            if (!isPreview && runningKey != null && overlay != null) {
                Toast.makeText(this, "当前有正在进行的用药提醒", Toast.LENGTH_SHORT).show()
                return START_NOT_STICKY
            }
            val now = System.currentTimeMillis()
            val dueAt = now + 60_000L
            val targetTime = Instant.ofEpochMilli(dueAt).atZone(ZoneId.systemDefault()).toLocalDateTime()
            val previewSlot = SlotConfig(
                code = "__preview__",
                hour = targetTime.hour,
                minute = targetTime.minute,
                label = "预览",
                earlyReminderEnabled = true,
                earlyReminderMinutes = 1,
                reminderType = SlotReminderType.ALARM
            )
            val previewPlan = ReminderPlan(
                slot = previewSlot,
                date = targetTime.toLocalDate(),
                dueAt = dueAt,
                type = SlotReminderType.ALARM,
                count = 1
            )
            isPreview = true
            runningKey = previewPlan.key
            show(previewPlan, early = true, full = false, minimized = false)
            return START_NOT_STICKY
        }

        if (isPreview) {
            isPreview = false
            removeView()
        }

        val plan = intent?.let { ReminderDelivery.resolve(LocalStorage(this), it) }
        val early = intent?.getBooleanExtra("early", false) == true
        if (plan == null || !ReminderDelivery.isActive(this, plan.slot.code, plan.dueAt, early)) {
            if (overlay == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        val minimized = !early && ReminderDelivery.isMinimized(this)
        val full = intent.getBooleanExtra("full", false) && !minimized
        val result = runCatching {
            if (minimized && overlay != null) stopForeground(STOP_FOREGROUND_REMOVE)
            val notification = ReminderDelivery.notification(this, plan, early)
            startForeground(ReminderDelivery.notificationId(plan), notification)
            check(Settings.canDrawOverlays(this))
            if (minimized && runningKey == plan.key && !countdown && overlay != null) {
                expanded = false
                overlay?.alpha = 1f
                overlay?.visibility = View.VISIBLE
            } else {
                runningKey = plan.key
                show(plan, early, full, minimized)
            }
            ReminderTrace.record(this, "overlay early=$early full=$full")
        }
        if (result.isFailure) {
            ReminderTrace.record(this, "overlay failed ${result.exceptionOrNull()?.javaClass?.simpleName}")
            stopForeground(STOP_FOREGROUND_DETACH)
            ReminderDelivery.post(this, plan, early, full)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return START_REDELIVER_INTENT
    }

    private fun composeWindow() = ComposeView(this).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        setViewTreeViewModelStoreOwner(owner)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun show(plan: ReminderPlan, early: Boolean, full: Boolean, minimized: Boolean) {
        removeView()
        countdown = early
        remaining = plan.remainingSeconds(System.currentTimeMillis())
        val view = composeWindow()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.LEFT }
        val expand = { openPanel(plan, early, full = false) }
        val touch = PillDrag(wm, view, params, expand)
        drag = touch
        view.setContent {
            YongyaotixingTheme(darkTheme = false) {
                LaunchedEffect(plan.key, early, isPreview) {
                    if (isPreview) return@LaunchedEffect
                    if (early) {
                        val currentDose = DoseKey(plan.date.toString(), plan.slot.code)
                        ReminderDelivery.guidedDose.collect { dose ->
                            val hidden = dose == currentDose
                            if (hidden) removePanel()
                            view.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
                        }
                    } else if (full) {
                        // 优先交给可隐藏系统栏的 Activity。部分设备会静默拦截后台启动。
                        runCatching {
                            startActivity(
                                Intent(this@FloatingReminderService, AlarmActivity::class.java)
                                    .forDose(plan)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            )
                        }
                        var activityShown = false
                        ReminderDelivery.fullScreenKey.collectLatest { key ->
                            if (key == plan.key) {
                                activityShown = true
                                removePanel()
                                view.visibility = View.INVISIBLE
                            } else {
                                if (!activityShown && !ReminderDelivery.isMinimized(this@FloatingReminderService)) delay(350)
                                if (overlay !== view) return@collectLatest
                                val isMin = ReminderDelivery.isMinimized(this@FloatingReminderService)
                                if (isMin) {
                                    view.alpha = 1f
                                    view.visibility = View.VISIBLE
                                }
                                if (!activityShown && !isMin &&
                                    ReminderDelivery.isActive(this@FloatingReminderService, plan.slot.code, plan.dueAt, false)
                                ) {
                                    openPanel(plan, early = false, full = true)
                                }
                            }
                        }
                    }
                }
                CountdownPill(
                    plan = plan,
                    seconds = if (countdown) remaining else null,
                    modifier = Modifier
                        .graphicsLayer { alpha = pillAlpha }
                        .semantics {
                            contentDescription = if (countdown) {
                                "${plan.slot.displayLabel()}用药倒计时，剩余${remaining / 60}分${remaining % 60}秒"
                            } else {
                                "该吃药啦"
                            }
                            onClick("展开提醒") { expand(); true }
                        }
                        .pointerInteropFilter { touch.touch(it) }
                )
            }
        }
        overlay = view
        view.alpha = 0f
        view.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l == oldR - oldL && b - t == oldB - oldT) return@addOnLayoutChangeListener
            touch.place()
            if (oldR == oldL) view.postOnAnimation {
                if (view === overlay) {
                    if (minimized || !full) view.alpha = 1f
                    if (!isPreview && !early && !full && !minimized) expand()
                }
            }
        }
        wm.addView(view, params)
        if (early) startCountdownTicker(plan, isPreview) else stopCountdownTicker()
    }

    private fun stopCountdownTicker() {
        countdownTicker?.let(mainHandler::removeCallbacks)
        countdownTicker = null
    }

    /** 以真实时钟为基准并限制单次延时上限为 250ms，避免前台/息屏帧调度导致倒计时漂移或到点延迟。 */
    private fun startCountdownTicker(plan: ReminderPlan, preview: Boolean) {
        stopCountdownTicker()
        var finalNoticeTriggered = false
        val ticker = object : Runnable {
            override fun run() {
                if (countdownTicker !== this || !countdown) return
                val now = System.currentTimeMillis()
                val sec = plan.remainingSeconds(now)
                remaining = sec
                if (sec <= 0) {
                    stopCountdownTicker()
                    if (preview) {
                        countdown = false
                    } else {
                        serviceScope.launch {
                            val latest = ReminderDelivery.resolve(
                                LocalStorage(this@FloatingReminderService),
                                Intent().forDose(plan)
                            )
                            if (latest == null) {
                                ReminderDelivery.clear(this@FloatingReminderService, plan.slot.code, plan.dueAt)
                            } else if (System.currentTimeMillis() >= latest.dueAt) {
                                ReminderDelivery.deliver(this@FloatingReminderService, latest)
                            }
                        }
                    }
                    return
                }
                if (!preview && !finalNoticeTriggered && plan.inFinalNoticeWindow(now)) {
                    finalNoticeTriggered = true
                    serviceScope.launch {
                        ReminderDelivery.refreshNotice(this@FloatingReminderService, plan)
                    }
                }
                val freshNow = System.currentTimeMillis()
                val msToNext = (plan.dueAt - freshNow - (sec - 1) * 1000L).coerceIn(16L, 250L)
                mainHandler.postDelayed(this, msToNext)
            }
        }
        countdownTicker = ticker
        mainHandler.post(ticker)
    }

    private fun openPanel(plan: ReminderPlan, early: Boolean, full: Boolean) {
        val pill = overlay ?: return
        if (panel != null || (!isPreview && !ReminderDelivery.isActive(this, plan.slot.code, plan.dueAt, early))) {
            return
        }
        val view = composeWindow()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        fun collapse() {
            if (panel !== view || !expanded) return
            expanded = false
            if (!isPreview && !early) ReminderDelivery.collapseToPill(this, plan)
            if (full) view.post { if (panel === view) removePanel() }
        }
        fun openApp() {
            if (panel !== view || !expanded) return
            if (isPreview) {
                isPreview = false
                removeView()
                stopSelf()
                Toast.makeText(this, "预览结束：实际提醒将直达对应服药时段", Toast.LENGTH_SHORT).show()
            } else {
                runCatching { startActivity(openTakeMedicationIntent(plan)) }.onFailure {
                    Toast.makeText(this, "请从用药通知进入", Toast.LENGTH_SHORT).show()
                }
            }
        }
        view.isFocusableInTouchMode = true
        view.setOnKeyListener { _, code, event ->
            if (code != KeyEvent.KEYCODE_BACK) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_UP) collapse()
            true
        }
        expanded = true
        view.setContent {
            YongyaotixingTheme(darkTheme = false) {
                if (early && !isPreview) {
                    LaunchedEffect(plan.key) {
                        ReminderDelivery.countdownCollapses.collect { dueAt ->
                            if (dueAt == plan.dueAt) collapse()
                        }
                    }
                }
                if (full) {
                    ReminderScreen(
                        plan = plan,
                        fullScreen = true,
                        seconds = null,
                        onAction = ::openApp,
                        onCollapse = ::collapse
                    )
                } else {
                    FloatingReminderPanel(
                        plan = plan,
                        seconds = if (countdown) remaining else null,
                        expanded = expanded,
                        pillBounds = {
                            val location = IntArray(2)
                            pill.getLocationOnScreen(location)
                            Rect(
                                location[0].toFloat(),
                                location[1].toFloat(),
                                (location[0] + pill.width).toFloat(),
                                (location[1] + pill.height).toFloat()
                            )
                        },
                        onPillAlpha = { pillAlpha = it },
                        onAction = ::openApp,
                        onCollapse = ::collapse,
                        onClose = if (countdown || isPreview) {
                            {
                                if (panel === view && expanded) {
                                    if (isPreview) {
                                        isPreview = false
                                        removeView()
                                        stopSelf()
                                    } else {
                                        ReminderDelivery.dismiss(this@FloatingReminderService, plan, early)
                                    }
                                }
                            }
                        } else {
                            null
                        },
                        onHidden = { view.post { if (panel === view && !expanded) removePanel() } }
                    )
                }
            }
        }
        panel = view
        runCatching { wm.addView(view, params) }.onFailure {
            removePanel()
            ReminderTrace.record(this, "panel failed ${it.javaClass.simpleName}")
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.post { drag?.place() }
    }

    private fun removePanel() {
        panel?.let { runCatching { wm.removeViewImmediate(it) } }
        panel = null
        expanded = false
        pillAlpha = 1f
    }

    private fun removeView() {
        stopCountdownTicker()
        drag?.cancel()
        drag = null
        removePanel()
        overlay?.let { runCatching { wm.removeViewImmediate(it) } }
        overlay = null
    }

    override fun onDestroy() {
        stopCountdownTicker()
        runCatching { screenWakeReceiver?.let(::unregisterReceiver) }
        screenWakeReceiver = null
        serviceScope.cancel()
        runningKey = null
        isPreview = false
        removeView()
        owner.onDestroy()
        super.onDestroy()
    }

    private class OverlayComposeLifecycleOwner :
        LifecycleOwner,
        SavedStateRegistryOwner,
        ViewModelStoreOwner {

        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        override val viewModelStore: ViewModelStore = ViewModelStore()

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

        fun onCreateAndResume() {
            savedStateController.performRestore(null)
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
            lifecycleRegistry.currentState = Lifecycle.State.STARTED
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }

        fun onDestroy() {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
            viewModelStore.clear()
        }
    }
}
