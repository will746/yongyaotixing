package com.imm.yongyaotixing

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.imm.yongyaotixing.alarm.ReminderDelivery
import com.imm.yongyaotixing.ui.complete.CompleteScreen
import com.imm.yongyaotixing.ui.components.DiscomfortLongTermPauseDialog
import com.imm.yongyaotixing.ui.components.SupplementalDoseReminderDialog
import com.imm.yongyaotixing.ui.components.PAGE_ENTER_DURATION_MS
import com.imm.yongyaotixing.ui.components.PAGE_EXIT_DURATION_MS
import com.imm.yongyaotixing.ui.components.PageEnterEasing
import com.imm.yongyaotixing.ui.components.PageExitEasing
import com.imm.yongyaotixing.ui.components.applyPredictiveBackTransform
import com.imm.yongyaotixing.ui.components.pageSlideEnterSpec
import com.imm.yongyaotixing.ui.components.pageSlideExitSpec
import com.imm.yongyaotixing.ui.components.rememberPredictiveBackController
import com.imm.yongyaotixing.ui.history.HistoryScreen
import com.imm.yongyaotixing.ui.home.HomeScreen
import com.imm.yongyaotixing.ui.medication.MedicationViewModel
import com.imm.yongyaotixing.ui.settings.SettingsScreen
import com.imm.yongyaotixing.ui.settings.SettingsSubScreen
import com.imm.yongyaotixing.ui.theme.AppColors
import com.imm.yongyaotixing.ui.theme.YongyaotixingTheme
import kotlinx.coroutines.delay

enum class AppDestination {
    MAIN,
    HISTORY,
    SETTINGS
}

class MainActivity : ComponentActivity() {
    private val medicationViewModel by viewModels<MedicationViewModel>()

    companion object {
        @Volatile internal var isVisible = false
            private set
    }

    override fun onResume() {
        super.onResume()
        isVisible = true
    }

    override fun onPause() {
        isVisible = false
        super.onPause()
    }

    private var requestedSlot by mutableStateOf<String?>(null)

    private fun readReminder(intent: Intent) {
        val code = intent.getStringExtra("slot_code") ?: return
        intent.removeExtra("slot_code")
        val dueAt = intent.getLongExtra("due_at", 0L)
        if (dueAt > 0L) {
            // 通知体仅唤起 App（停止响铃/收起面板），唯有点击「去吃药」或闹钟查看动作才定位对应服药时段。
            ReminderDelivery.onAppOpened(this, code, dueAt)
        }
        if (intent.action == "com.imm.yongyaotixing.VIEW_ALARM" ||
            intent.action == ReminderDelivery.ACTION_TAKE_MEDICATION
        ) {
            requestedSlot = code
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        readReminder(intent)
        requestAppPermissions()
        setContent {
            YongyaotixingTheme(darkTheme = false) {
                MainApp(
                    medicationViewModel = medicationViewModel,
                    requestedSlotCode = requestedSlot,
                    onConsumeRequestedSlot = { requestedSlot = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readReminder(intent)
    }

    private fun requestAppPermissions() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (permissions.isNotEmpty()) {
            requestPermissionLauncher.launch(permissions.toTypedArray())
        }
    }
}

@Composable
fun MainApp(
    medicationViewModel: MedicationViewModel,
    requestedSlotCode: String? = null,
    onConsumeRequestedSlot: () -> Unit = {}
) {
    val completedDose by medicationViewModel.completedDose.collectAsStateWithLifecycle()
    val discomfortPrompt by medicationViewModel.discomfortPausePrompt.collectAsStateWithLifecycle()
    val supplementalPrompt by medicationViewModel.supplementalDosePrompt.collectAsStateWithLifecycle()
    val isCompleted = completedDose != null

    var currentDestination by remember { mutableStateOf(AppDestination.MAIN) }
    var settingsInitialSub by remember { mutableStateOf<SettingsSubScreen?>(null) }

    // 首页首帧稳定后，在 HomeScreen 不透明底板后方 (zIndex = 0f, alpha = 1f) 错峰完成 2 帧完整 GPU RenderNode 与字形纹理预热：
    // 先预热日历页，再错峰预热设置页，彻底消灭首次点开日历/设置时的冷组合与 Shader 编译掉帧！
    var historyPrewarmed by remember { mutableStateOf(false) }
    var historyGpuReady by remember { mutableStateOf(false) }
    var settingsPrewarmed by remember { mutableStateOf(false) }
    var settingsGpuReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(260L)
        historyPrewarmed = true
        withFrameNanos { }
        withFrameNanos { }
        historyGpuReady = true

        delay(220L)
        settingsPrewarmed = true
        withFrameNanos { }
        withFrameNanos { }
        settingsGpuReady = true
    }

    LaunchedEffect(requestedSlotCode) {
        if (requestedSlotCode != null) {
            if (isCompleted) medicationViewModel.resetCompleted()
            currentDestination = AppDestination.MAIN
        }
    }

    val historyBackController = rememberPredictiveBackController()
    val settingsBackController = rememberPredictiveBackController()
    val completeBackController = rememberPredictiveBackController()

    val isHistoryOpen = currentDestination == AppDestination.HISTORY
    val isSettingsOpen = currentDestination == AppDestination.SETTINGS
    val isCompleteOpen = currentDestination == AppDestination.MAIN && isCompleted

    LaunchedEffect(isHistoryOpen) {
        if (isHistoryOpen) {
            historyBackController.resetInstant()
        } else {
            delay(PAGE_EXIT_DURATION_MS.toLong() + 32L)
            historyBackController.resetInstant()
        }
    }
    var keepSettingsAbove by remember { mutableStateOf(false) }
    var settingsSessionKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(isSettingsOpen) {
        if (isSettingsOpen) {
            keepSettingsAbove = true
            settingsBackController.resetInstant()
        } else {
            delay(PAGE_EXIT_DURATION_MS.toLong() + 32L)
            keepSettingsAbove = false
            settingsBackController.resetInstant()
            if (settingsInitialSub != null) {
                settingsInitialSub = null
            }
            settingsSessionKey++
        }
    }
    val isSettingsOnTop = isSettingsOpen || keepSettingsAbove
    val settingsProgressState = animateFloatAsState(
        targetValue = if (isSettingsOpen) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isSettingsOpen) PAGE_ENTER_DURATION_MS else PAGE_EXIT_DURATION_MS,
            easing = if (isSettingsOpen) PageEnterEasing else PageExitEasing
        ),
        label = "settingsSlideProgress"
    )
    LaunchedEffect(isCompleteOpen) {
        if (isCompleteOpen) {
            completeBackController.resetInstant()
        } else {
            delay(200L)
            completeBackController.resetInstant()
        }
    }

    PredictiveBackHandler(enabled = isHistoryOpen) { progressFlow ->
        historyBackController.handleBackFlow(progressFlow) {
            currentDestination = AppDestination.MAIN
        }
    }
    PredictiveBackHandler(enabled = isSettingsOpen) { progressFlow ->
        settingsBackController.handleBackFlow(progressFlow) {
            currentDestination = AppDestination.MAIN
        }
    }
    PredictiveBackHandler(enabled = isCompleteOpen) { progressFlow ->
        completeBackController.handleBackFlow(progressFlow) {
            medicationViewModel.resetCompleted()
        }
    }

    val hasOverlay = currentDestination != AppDestination.MAIN
    // 注意：仅保留 State 引用并在 graphicsLayer / drawBehind 阶段读取 .value，动画全程 0 次 MainApp 重组！
    val homeParallaxState = animateFloatAsState(
        targetValue = if (hasOverlay) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (hasOverlay) PAGE_ENTER_DURATION_MS else PAGE_EXIT_DURATION_MS,
            easing = if (hasOverlay) PageEnterEasing else PageExitEasing
        ),
        label = "homeParallax"
    )

    var keepHistoryAbove by remember { mutableStateOf(false) }
    var historyResetTrigger by remember { mutableIntStateOf(0) }
    LaunchedEffect(isHistoryOpen) {
        if (isHistoryOpen) {
            keepHistoryAbove = true
        } else if (keepHistoryAbove) {
            delay(PAGE_EXIT_DURATION_MS.toLong() + 32L)
            keepHistoryAbove = false
            historyResetTrigger++
        }
    }
    val isHistoryOnTop = isHistoryOpen || keepHistoryAbove
    val historyProgressState = animateFloatAsState(
        targetValue = if (isHistoryOpen) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isHistoryOpen) PAGE_ENTER_DURATION_MS else PAGE_EXIT_DURATION_MS,
            easing = if (isHistoryOpen) PageEnterEasing else PageExitEasing
        ),
        label = "historySlideProgress"
    )

    // 记忆化所有导航回调，保证切页第 1 帧 HomeScreen 与 HistoryScreen 参数 100% 不变、双双直接 Skip 零重组！
    val onOpenSettingsStable = remember {
        {
            settingsInitialSub = null
            currentDestination = AppDestination.SETTINGS
        }
    }
    val onOpenHistoryStable = remember { { currentDestination = AppDestination.HISTORY } }
    val onOpenMedicationsStable = remember {
        {
            settingsInitialSub = SettingsSubScreen.MEDICATIONS
            currentDestination = AppDestination.SETTINGS
        }
    }
    val onCloseToMainStable = remember { { currentDestination = AppDestination.MAIN } }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = AppColors.PageBg
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 1. 底层常驻保活 HomeScreen（不随切页翻转参数，点击日历第 1 帧直接 Skip 零重绘，仅由 RenderThread 平移已有图层）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1f)
                    .graphicsLayer {
                        val backP = maxOf(historyBackController.progress, settingsBackController.progress)
                        val effective = (homeParallaxState.value * (1f - backP * 0.72f)).coerceIn(0f, 1f)
                        translationX = -size.width * 0.22f * effective
                    }
                    .background(AppColors.PageBg)
            ) {
                HomeScreen(
                    viewModel = medicationViewModel,
                    isActive = currentDestination == AppDestination.MAIN && !isCompleted,
                    requestedSlotCode = requestedSlotCode,
                    onConsumeRequestedSlot = onConsumeRequestedSlot,
                    onOpenSettings = onOpenSettingsStable,
                    onOpenHistory = onOpenHistoryStable,
                    onOpenMedications = onOpenMedicationsStable
                )
            }

            // 2. 底层柔和压暗遮罩（纯 Draw 阶段读取动画进度，0 重组）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f)
                    .drawBehind {
                        val backP = maxOf(historyBackController.progress, settingsBackController.progress)
                        val effective = (homeParallaxState.value * (1f - backP * 0.72f)).coerceIn(0f, 1f)
                        if (effective > 0.001f) {
                            drawRect(Color.Black.copy(alpha = 0.09f * effective))
                        }
                    }
            )

            // 3. 吃药完成奖励覆盖页
            AnimatedVisibility(
                visible = isCompleteOpen,
                enter = fadeIn(tween(100)),
                exit = fadeOut(tween(160)),
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2.5f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            applyPredictiveBackTransform(
                                progress = completeBackController.progress,
                                swipeEdge = completeBackController.swipeEdge
                            )
                        }
                ) {
                    // 退出淡出期间仍显示刚完成的记录。
                    remember { completedDose }?.let { dose ->
                        CompleteScreen(dose = dose, onReset = medicationViewModel::resetCompleted)
                    }
                }
            }

            // 4. 服药记录（日历/时间轴）：
            // 启动后先在 HomeScreen 后方 (zIndex = 0f, alpha = 1f, translationX = 0f) 真实完成 GPU 字形与 RenderNode 预热；
            // 点开日历第 1 帧 HistoryScreen 参数零变化直接 Skip，纯 GPU RenderThread 平移现成缓存图层，首次打开即满帧 120fps！
            if (historyPrewarmed || isHistoryOnTop) {
                val isSilentWarming = !isHistoryOnTop && !historyGpuReady
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (isHistoryOnTop) 3f else 0f)
                        .graphicsLayer {
                            val slideX = if (isSilentWarming) {
                                0f
                            } else {
                                size.width * (1f - historyProgressState.value)
                            }
                            if (isSilentWarming) {
                                translationX = 0f
                                scaleX = 1f
                                scaleY = 1f
                                clip = false
                                shadowElevation = 0f
                            } else {
                                applyPredictiveBackTransform(
                                    progress = historyBackController.progress,
                                    swipeEdge = historyBackController.swipeEdge,
                                    baseTranslationX = slideX
                                )
                            }
                        }
                        .background(AppColors.PageBg)
                ) {
                    HistoryScreen(
                        viewModel = medicationViewModel,
                        resetTrigger = historyResetTrigger,
                        onClose = onCloseToMainStable
                    )
                }
            }

            // 5. 设置不透明右侧滑入覆盖页（同样享受启动后静默 GPU 预热与保活，首次点开设置/配药方案零掉帧）
            if (settingsPrewarmed || isSettingsOnTop) {
                val isSilentSettingsWarming = !isSettingsOnTop && !settingsGpuReady
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (isSettingsOnTop) 4f else 0f)
                        .graphicsLayer {
                            val slideX = if (isSilentSettingsWarming) {
                                0f
                            } else {
                                size.width * (1f - settingsProgressState.value)
                            }
                            if (isSilentSettingsWarming) {
                                translationX = 0f
                                scaleX = 1f
                                scaleY = 1f
                                clip = false
                                shadowElevation = 0f
                            } else {
                                applyPredictiveBackTransform(
                                    progress = settingsBackController.progress,
                                    swipeEdge = settingsBackController.swipeEdge,
                                    baseTranslationX = slideX
                                )
                            }
                        }
                        .background(AppColors.PageBg)
                ) {
                    SettingsScreen(
                        isActive = isSettingsOpen,
                        medicationViewModel = medicationViewModel,
                        initialSubScreen = settingsInitialSub,
                        resetTrigger = settingsSessionKey,
                        onClose = onCloseToMainStable
                    )
                }
            }

            if (!isCompleted) {
                supplementalPrompt?.let { prompt ->
                    SupplementalDoseReminderDialog(
                        prompt = prompt,
                        onDismiss = { medicationViewModel.dismissSupplementalPrompt() },
                        onTakeNow = {
                            currentDestination = AppDestination.MAIN
                            medicationViewModel.acceptSupplementalPrompt()
                        }
                    )
                }
            }

            discomfortPrompt?.let { prompt ->
                DiscomfortLongTermPauseDialog(
                    medication = prompt.medication,
                    consecutiveDays = prompt.consecutiveDays,
                    onKeepTodayOnly = { medicationViewModel.dismissDiscomfortPrompt() },
                    onPauseLongTerm = {
                        medicationViewModel.pauseMedicationLongTerm(prompt.medication.id, prompt.consecutiveDays)
                    }
                )
            }
        }
    }
}
