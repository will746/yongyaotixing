package com.imm.yongyaotixing.ui.settings

import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import java.io.File
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.imm.yongyaotixing.alarm.FloatingReminderService
import com.imm.yongyaotixing.data.model.HomeLayoutMode
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.repository.LocalStorage
import com.imm.yongyaotixing.ui.components.BorderedActionButton
import com.imm.yongyaotixing.ui.components.BouncyOverscrollContainer
import com.imm.yongyaotixing.ui.components.EdgeToEdgeDialogWindowSetup
import com.imm.yongyaotixing.ui.components.LightPageTopBar
import com.imm.yongyaotixing.ui.components.PAGE_ENTER_DURATION_MS
import com.imm.yongyaotixing.ui.components.PAGE_EXIT_DURATION_MS
import com.imm.yongyaotixing.ui.components.PageEnterEasing
import com.imm.yongyaotixing.ui.components.PageExitEasing
import com.imm.yongyaotixing.ui.components.SlotColorfulSvgIcon
import com.imm.yongyaotixing.ui.components.SmoothBasicTextField
import com.imm.yongyaotixing.ui.components.applyPredictiveBackTransform
import com.imm.yongyaotixing.ui.components.bouncyClickable
import com.imm.yongyaotixing.ui.components.rememberPredictiveBackController
import com.imm.yongyaotixing.ui.home.SlotReminderDialog
import com.imm.yongyaotixing.ui.medication.MedicationListScreen
import com.imm.yongyaotixing.ui.medication.MedicationViewModel
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DISABLE_REMINDER_CONFIRM_PHRASE = "我同意关闭"

enum class SettingsSubScreen {
    REMINDERS,
    MEDICATIONS
}

@Composable
fun SettingsScreen(
    medicationViewModel: MedicationViewModel,
    isActive: Boolean,
    initialSubScreen: SettingsSubScreen? = null,
    resetTrigger: Int = 0,
    onClose: (() -> Unit)? = null,
    onSubScreenChanged: (Boolean) -> Unit = {}
) {
    // 必须使用单一常驻 MutableState，禁止用 remember(key) 重建 State 实例，
    // 否则 remember {} 缓存的点击回调会持有旧 State 导致「提醒与闹钟 / 用药方案」点击无响应！
    var subScreen by remember { mutableStateOf(initialSubScreen) }
    LaunchedEffect(initialSubScreen, resetTrigger) {
        subScreen = initialSubScreen
    }
    val context = LocalContext.current

    LaunchedEffect(subScreen) {
        onSubScreenChanged(subScreen != null)
    }

    // 常驻预热时不访问网络。仅在设置主页真正可见时查询绑定，不触发药单同步。
    if (isActive && subScreen == null && initialSubScreen == null) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            medicationViewModel.refreshBinding()
        }
    }

    val isDirectFromHome = initialSubScreen != null && subScreen == initialSubScreen && onClose != null

    // 错峰预热提醒与闹钟、用药方案两个子页。
    var remindersPrewarmed by remember { mutableStateOf(false) }
    var remindersGpuReady by remember { mutableStateOf(false) }
    var medsPrewarmed by remember { mutableStateOf(false) }
    var medsGpuReady by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(200L)
        remindersPrewarmed = true
        withFrameNanos { }
        withFrameNanos { }
        remindersGpuReady = true

        delay(160L)
        medsPrewarmed = true
        withFrameNanos { }
        withFrameNanos { }
        medsGpuReady = true
    }

    val backController = rememberPredictiveBackController()
    var activeVisibleSub by remember { mutableStateOf(subScreen) }
    var keepSubAbove by remember { mutableStateOf(subScreen != null) }

    LaunchedEffect(subScreen) {
        if (subScreen != null) {
            activeVisibleSub = subScreen
            keepSubAbove = true
            backController.resetInstant()
        } else if (keepSubAbove) {
            delay(PAGE_EXIT_DURATION_MS.toLong() + 32L)
            keepSubAbove = false
            activeVisibleSub = null
            backController.resetInstant()
        }
    }

    // 仅当从设置主页进入子页时拦截预测性返回；从首页直达子页时由 MainActivity 直接接管透出首页
    PredictiveBackHandler(enabled = subScreen != null && !isDirectFromHome) { progressFlow ->
        backController.handleBackFlow(progressFlow) {
            subScreen = null
        }
    }

    val subSlideProgressState = animateFloatAsState(
        targetValue = if (subScreen != null) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isDirectFromHome) 0 else if (subScreen != null) PAGE_ENTER_DURATION_MS else PAGE_EXIT_DURATION_MS,
            easing = if (subScreen != null) PageEnterEasing else PageExitEasing
        ),
        label = "settingsSubSlide"
    )

    val onOpenRemindersStable = remember { { subScreen = SettingsSubScreen.REMINDERS } }
    val onOpenMedicationsStable = remember { { subScreen = SettingsSubScreen.MEDICATIONS } }
    val latestIsDirect by rememberUpdatedState(isDirectFromHome)
    val latestOnClose by rememberUpdatedState(onClose)
    val closeOrBackToDashboard: () -> Unit = remember {
        {
            if (latestIsDirect && latestOnClose != null) {
                latestOnClose?.invoke()
            } else {
                subScreen = null
            }
            Unit
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(AppColors.PageBg)) {
        // 1. 底层常驻保活设置主页（从首页直达子页时跳过位移，切页时 100% Skip 零重组）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(1f)
                .graphicsLayer {
                    val effective = if (isDirectFromHome) 1f else {
                        (subSlideProgressState.value * (1f - backController.progress * 0.72f)).coerceIn(0f, 1f)
                    }
                    translationX = -size.width * 0.22f * effective
                }
                .background(AppColors.PageBg)
        ) {
            SettingsDashboard(
                resetTrigger = resetTrigger,
                context = context,
                medicationViewModel = medicationViewModel,
                onOpenReminders = onOpenRemindersStable,
                onOpenMedications = onOpenMedicationsStable,
                onClose = onClose
            )
        }

        // 2. 底层柔和压暗遮罩
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2f)
                .drawBehind {
                    val effective = if (isDirectFromHome) 0f else {
                        (subSlideProgressState.value * (1f - backController.progress * 0.72f)).coerceIn(0f, 1f)
                    }
                    if (effective > 0.001f) {
                        drawRect(Color.Black.copy(alpha = 0.09f * effective))
                    }
                }
        )

        // 3A. 保活预热的「提醒与闹钟」子页
        val isRemOnTop = (subScreen == SettingsSubScreen.REMINDERS) || (keepSubAbove && activeVisibleSub == SettingsSubScreen.REMINDERS)
        if (remindersPrewarmed || isRemOnTop) {
            val silentWarm = !isRemOnTop && !remindersGpuReady
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (isRemOnTop) 3f else 0f)
                    .graphicsLayer {
                        if (silentWarm) {
                            translationX = 0f
                            scaleX = 1f
                            scaleY = 1f
                            clip = false
                            shadowElevation = 0f
                        } else if (!isRemOnTop) {
                            translationX = size.width
                            scaleX = 1f
                            scaleY = 1f
                            clip = false
                            shadowElevation = 0f
                        } else {
                            val slideX = if (isDirectFromHome) 0f else size.width * (1f - subSlideProgressState.value)
                            applyPredictiveBackTransform(
                                progress = if (isDirectFromHome) 0f else backController.progress,
                                swipeEdge = backController.swipeEdge,
                                baseTranslationX = slideX
                            )
                        }
                    }
                    .background(AppColors.PageBg)
            ) {
                ReminderSettingsScreen(
                    visible = isRemOnTop,
                    context = context,
                    medicationViewModel = medicationViewModel,
                    onBack = closeOrBackToDashboard
                )
            }
        }

        // 3B. 保活预热的「配药方案」子页
        val isMedsOnTop = (subScreen == SettingsSubScreen.MEDICATIONS) || (keepSubAbove && activeVisibleSub == SettingsSubScreen.MEDICATIONS)
        if (medsPrewarmed || isMedsOnTop) {
            val silentWarm = !isMedsOnTop && !medsGpuReady
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (isMedsOnTop) 3f else 0f)
                    .graphicsLayer {
                        if (silentWarm) {
                            translationX = 0f
                            scaleX = 1f
                            scaleY = 1f
                            clip = false
                            shadowElevation = 0f
                        } else if (!isMedsOnTop) {
                            translationX = size.width
                            scaleX = 1f
                            scaleY = 1f
                            clip = false
                            shadowElevation = 0f
                        } else {
                            val slideX = if (isDirectFromHome) 0f else size.width * (1f - subSlideProgressState.value)
                            applyPredictiveBackTransform(
                                progress = if (isDirectFromHome) 0f else backController.progress,
                                swipeEdge = backController.swipeEdge,
                                baseTranslationX = slideX
                            )
                        }
                    }
                    .background(AppColors.PageBg)
            ) {
                MedicationListScreen(
                    viewModel = medicationViewModel,
                    onBack = closeOrBackToDashboard
                )
            }
        }
    }
}

/**
 * 设置主页，包含提醒与闹钟、用药方案、首页排版和离线备份。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDashboard(
    resetTrigger: Int,
    context: Context,
    medicationViewModel: MedicationViewModel,
    onOpenReminders: () -> Unit,
    onOpenMedications: () -> Unit,
    onClose: (() -> Unit)?
) {
    val medications by medicationViewModel.medications.collectAsStateWithLifecycle()
    val homeLayoutMode by medicationViewModel.homeLayoutMode.collectAsStateWithLifecycle()
    val reminderSettings by medicationViewModel.reminderSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val uri: Uri? = if (activityResult.resultCode == Activity.RESULT_OK) {
            activityResult.data?.data
        } else null
        if (uri != null) {
            scope.launch {
                val ok = runCatching {
                    val json = medicationViewModel.exportBackupJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("无法写入文件")
                        LocalStorage(context).saveLastBackupUri(uri.toString())
                    }
                }.isSuccess
                snackbarHostState.showSnackbar(
                    if (ok) "本地备份已保存，可离线存好或发给家人" else "导出备份失败，请重试"
                )
            }
        }
    }

    fun launchExport() {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        exportBackupLauncher.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "yongyaotixing_backup_$stamp.json")
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, resolveBackupInitialUri(context, createIfPossible = true))
        })
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val uri: Uri? = if (activityResult.resultCode == Activity.RESULT_OK) {
            activityResult.data?.data
        } else null
        if (uri != null) {
            scope.launch {
                val jsonText = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                            it.readText()
                        }
                    }
                }.getOrNull()
                if (jsonText.isNullOrBlank()) {
                    snackbarHostState.showSnackbar("读取备份文件失败")
                } else {
                    medicationViewModel.importBackupJson(jsonText) { result ->
                        scope.launch {
                            result.onSuccess { summary ->
                                snackbarHostState.showSnackbar(
                                    "已恢复 ${summary.medicationCount} 种药、${summary.slotCount} 个时段"
                                )
                            }.onFailure {
                                snackbarHostState.showSnackbar("备份文件格式无效，未改动当前数据")
                            }
                        }
                    }
                }
            }
        }
    }

    // 直接基于屏高一步锁定全屏滚动底高，同时移除重型 Scaffold (SubcomposeLayout)
    val minScrollHeight = LocalConfiguration.current.screenHeightDp.dp + 1.dp
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.PageBg)
    ) {
        BouncyOverscrollContainer(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minScrollHeight)
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = statusTop + 64.dp,
                        bottom = navBottom + 28.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                    // ── 1. 核心管理入口组（提醒与闹钟 + 用药方案）──
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                    ) {
                        SettingsRow(
                            icon = Icons.Default.Notifications,
                            iconColor = AppColors.PrimaryBlue,
                            title = "提醒与闹钟",
                            badge = if (!reminderSettings.masterEnabled) "已关闭" else null,
                            badgeActive = false,
                            onClick = onOpenReminders
                        )
                        HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = Color(0xFFEDF0F5))
                        SettingsRow(
                            icon = Icons.AutoMirrored.Filled.List,
                            iconColor = AppColors.PrimaryBlue,
                            title = "用药方案",
                            badge = "${medications.size}",
                            badgeActive = true,
                            onClick = onOpenMedications
                        )
                    }

                    // ── 2. 首页显示排版 ───────────────────────────
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "首页显示排版",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.MutedSlate,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HomeLayoutOptionCard(
                                title = "网格排版",
                                subtitle = "双列视图",
                                isGrid = true,
                                selected = homeLayoutMode == HomeLayoutMode.GRID,
                                modifier = Modifier.weight(1f),
                                onClick = { medicationViewModel.setHomeLayoutMode(HomeLayoutMode.GRID) }
                            )
                            HomeLayoutOptionCard(
                                title = "列表排版",
                                subtitle = "单列详情",
                                isGrid = false,
                                selected = homeLayoutMode == HomeLayoutMode.LIST,
                                modifier = Modifier.weight(1f),
                                onClick = { medicationViewModel.setHomeLayoutMode(HomeLayoutMode.LIST) }
                            )
                        }
                    }

                    FamilySyncSection(medicationViewModel)

                    // ── 4. 本地备份与记录管理 ──
                    var showRecords by remember(resetTrigger) { mutableStateOf(false) }
                    BackupSettingsCard {
                        BackupSettingsHeader(showRecords) { showRecords = !showRecords }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color(0xFFF4F6FA))
                                    .border(0.65.dp, Color(0xFFE2E6EF), RoundedCornerShape(11.dp))
                                    .bouncyClickable(pressedScale = 0.96f) {
                                        launchExport()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "导出备份",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.InkDark
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color(0xFFF4F6FA))
                                    .border(0.65.dp, Color(0xFFE2E6EF), RoundedCornerShape(11.dp))
                                    .bouncyClickable(pressedScale = 0.96f) {
                                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                            addCategory(Intent.CATEGORY_OPENABLE)
                                            type = "*/*"
                                            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "*/*"))
                                            putExtra(
                                                DocumentsContract.EXTRA_INITIAL_URI,
                                                resolveBackupInitialUri(context, createIfPossible = false)
                                            )
                                        }
                                        importBackupLauncher.launch(intent)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "导入恢复",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.InkDark
                                )
                            }
                        }
                        RecordManagementMenu(medicationViewModel, showRecords)
                    }
                }
        }

        LightPageTopBar(
            title = "设置",
            onBack = onClose,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) { data ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AppColors.InkDark,
                shadowElevation = 6.dp
            ) {
                Text(
                    text = data.visuals.message,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }
}

private fun readReminderAccess(context: Context): ReminderAccessState {
    return ReminderAccessState(
        exactAlarm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        fullScreen = Build.VERSION.SDK_INT < 34 ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent(),
        overlay = Settings.canDrawOverlays(context),
        background = readBackgroundAccess(context)
    )
}

@Composable
private fun ReminderSettingsScreen(
    visible: Boolean,
    context: Context,
    medicationViewModel: MedicationViewModel,
    onBack: () -> Unit
) {
    val slotConfigs by medicationViewModel.slotConfigs.collectAsStateWithLifecycle()
    val medications by medicationViewModel.medications.collectAsStateWithLifecycle()
    val reminderSettings by medicationViewModel.reminderSettings.collectAsStateWithLifecycle()
    val defaultType = reminderSettings.resolvedDefaultType()

    var editingSlotConfig by remember { mutableStateOf<SlotConfig?>(null) }
    var showAddSlotDialog by remember { mutableStateOf(false) }
    var showDisableConfirmDialog by remember { mutableStateOf(false) }
    var disableConfirmInput by remember { mutableStateOf("") }

    val lifecycleOwner = LocalLifecycleOwner.current
    var access by remember { mutableStateOf<ReminderAccessState?>(null) }
    val scroll = rememberScrollState()
    val anchors = remember { mutableMapOf<ReminderAccess, LayoutCoordinates>() }
    var guideRequest by remember { mutableIntStateOf(0) }

    // 预热的页面也在组合树中，只有真正打开或从系统设置返回时才检查权限。
    LaunchedEffect(visible, lifecycleOwner, context) {
        if (!visible) {
            guideRequest = 0
            access = null
            showDisableConfirmDialog = false
            disableConfirmInput = ""
            scroll.scrollTo(0)
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val current = withContext(Dispatchers.IO) { readReminderAccess(context) }
            if (current.next != null) {
                editingSlotConfig = null
                showAddSlotDialog = false
            }
            access = current
        }
    }
    val state = access
    val next = state?.next
    val locked = state == null || next != null
    fun anchor(item: ReminderAccess) = Modifier.onGloballyPositioned { anchors[item] = it }

    val minReminderScrollHeight = LocalConfiguration.current.screenHeightDp.dp + 1.dp
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val targetTop = with(LocalDensity.current) { (statusTop + 98.dp).roundToPx() }
    LaunchedEffect(guideRequest, next, visible) {
        if (!visible || guideRequest == 0 || state == null) return@LaunchedEffect
        if (next == null) {
            scroll.animateScrollTo(0)
            guideRequest = 0
            return@LaunchedEffect
        }
        // 按实际行高定位，避免长时段列表、字体缩放或状态栏遮住待设置项。
        withFrameNanos { }
        val row = anchors[next]?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val offset = scroll.value + row.positionInRoot().y.toInt() - targetTop
        scroll.animateScrollTo(offset.coerceIn(0, scroll.maxValue))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.PageBg)
    ) {
        BouncyOverscrollContainer(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .heightIn(min = minReminderScrollHeight)
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = statusTop + 64.dp,
                        bottom = navBottom + 28.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val masterEnabled = reminderSettings.masterEnabled
                val toggleMaster: (Boolean) -> Unit = { enabled ->
                    if (enabled) {
                        medicationViewModel.setMasterReminderEnabled(true)
                        android.widget.Toast.makeText(
                            context,
                            "已开启用药提醒",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        disableConfirmInput = ""
                        showDisableConfirmDialog = true
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(AppColors.CardBg)
                        .bouncyClickable(pressedScale = 0.99f) { toggleMaster(!masterEnabled) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (masterEnabled) AppColors.SoftBlueBg else Color(0xFFF0F1F4)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = null,
                            tint = if (masterEnabled) AppColors.PrimaryBlue else AppColors.MutedSlate,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "用药提醒总开关",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.InkDark
                            )
                            if (!masterEnabled) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFFF0F1F4))
                                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                ) {
                                    Text(
                                        text = "已关闭",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AppColors.MutedSlate
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (masterEnabled) {
                                "关闭后将屏蔽各时段闹钟、通知与悬浮提醒"
                            } else {
                                "已屏蔽全部时段提醒与悬浮胶囊，不影响手动打卡"
                            },
                            fontSize = 12.sp,
                            color = AppColors.OnSecondaryAction
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = masterEnabled,
                        onCheckedChange = toggleMaster,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AppColors.PrimaryBlue,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFFD5DAE3),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PermissionSectionTitle(
                        if (masterEnabled) "服药时间段" else "服药时间段（已暂停提醒）"
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .background(AppColors.CardBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .graphicsLayer { alpha = if (masterEnabled) 1f else 0.58f }
                                .then(if (locked) Modifier.clearAndSetSemantics { } else Modifier)
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            if (slotConfigs.isEmpty()) {
                                Text(
                                    text = "暂无服药时间",
                                    fontSize = 13.sp,
                                    color = AppColors.SubtleText,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                HorizontalDivider(color = Color(0xFFF3F4F8))
                            }
                            slotConfigs.forEach { cfg ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .then(if (locked) Modifier else Modifier.bouncyClickable(0.985f) { editingSlotConfig = cfg })
                                        .padding(horizontal = 4.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SlotColorfulSvgIcon(slot = cfg, size = 20.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = cfg.formattedTime(),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AppColors.InkDark,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = cfg.displayLabel(),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = AppColors.MutedSlate,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        null,
                                        tint = Color(0xFFC8CDD6),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                HorizontalDivider(color = Color(0xFFF3F4F8))
                            }

                            // 板块底部直接内嵌「+ 添加服药时间」入口
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .then(if (locked) Modifier else Modifier.bouncyClickable(0.985f) { showAddSlotDialog = true })
                                    .padding(vertical = 13.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = AppColors.PrimaryBlue,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "添加服药时间",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.PrimaryBlue
                                )
                            }
                        }
                        if (locked) {
                            ReminderAccessMask(checking = state == null) { guideRequest++ }
                        }
                    }
                }

                if (state != null) {
                    val packageUri = Uri.parse("package:${context.packageName}")
                    PermissionSection("通知提醒") {
                        PermissionStatusRow(
                            title = "精准闹钟",
                            subtitle = "按计划时间唤醒提醒",
                            granted = state.exactAlarm,
                            modifier = anchor(ReminderAccess.EXACT_ALARM)
                        ) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                openReminderSettings(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri))
                            }
                        }
                        HorizontalDivider(color = AppColors.Hairline)
                        PermissionStatusRow(
                            title = "系统通知",
                            subtitle = "接收倒计时与闹钟通知",
                            granted = state.notifications,
                            modifier = anchor(ReminderAccess.NOTIFICATIONS)
                        ) {
                            openReminderSettings(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                        }
                        HorizontalDivider(color = AppColors.Hairline)
                        if (Build.VERSION.SDK_INT >= 34) {
                            PermissionStatusRow(
                                title = "全屏提醒权限",
                                subtitle = "锁屏时显示全屏提醒",
                                granted = state.fullScreen,
                                modifier = anchor(ReminderAccess.FULL_SCREEN)
                            ) {
                                openReminderSettings(context, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri))
                            }
                            HorizontalDivider(color = AppColors.Hairline)
                        }
                        PermissionStatusRow(
                            title = "悬浮窗权限",
                            subtitle = "显示倒计时胶囊和到点弹窗",
                            granted = state.overlay,
                            modifier = anchor(ReminderAccess.OVERLAY)
                        ) {
                            openReminderSettings(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri))
                        }
                        HorizontalDivider(color = AppColors.Hairline)
                        PermissionStatusRow(
                            title = "悬浮胶囊提醒",
                            subtitle = when {
                                !reminderSettings.masterEnabled -> "已关闭全部提醒，当前已屏蔽悬浮胶囊"
                                state.overlay -> "靠边悬浮展示倒计时，点击展开岛式提醒（点击预览）"
                                else -> "开启悬浮窗权限后自动显示蓝色悬浮胶囊"
                            },
                            granted = when {
                                !reminderSettings.masterEnabled -> null
                                state.overlay -> true
                                else -> null
                            }
                        ) {
                            if (!reminderSettings.masterEnabled) {
                                android.widget.Toast.makeText(
                                    context,
                                    "已关闭全部提醒，开启总开关后可预览",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } else if (state.overlay) {
                                context.startService(
                                    Intent(context, FloatingReminderService::class.java)
                                        .setAction(FloatingReminderService.ACTION_PREVIEW_ISLAND)
                                )
                            } else {
                                openReminderSettings(
                                    context,
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri)
                                )
                            }
                        }
                    }

                    when (val background = state.background) {
                        is BackgroundAccess.Android -> PermissionSection("保活设置") {
                            PermissionStatusRow(
                                title = "允许后台运行",
                                subtitle = "系统电池优化选「不优化」，可能增加耗电",
                                granted = background.batteryExempt,
                                modifier = anchor(ReminderAccess.BATTERY)
                            ) {
                                openReminderSettings(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                        is BackgroundAccess.Xiaomi -> PermissionSection("保活设置") {
                            PermissionStatusRow(
                                title = "后台自启动",
                                subtitle = "允许「用药提醒」自启动",
                                granted = background.autoStart,
                                modifier = anchor(ReminderAccess.AUTO_START)
                            ) {
                                openReminderSettings(context, xiaomiSettings(context, "miui.intent.action.OP_AUTO_START"))
                            }
                            HorizontalDivider(color = AppColors.Hairline)
                            PermissionStatusRow(
                                title = "省电策略",
                                subtitle = "将省电策略设为「无限制」",
                                granted = null,
                                modifier = anchor(ReminderAccess.BATTERY)
                            ) {
                                openReminderSettings(context, xiaomiSettings(context, "miui.intent.action.APP_MANAGER_APPLICATION_DETAIL"))
                            }
                            HorizontalDivider(color = AppColors.Hairline)
                            PermissionStatusRow(
                                title = "锁屏与后台弹窗",
                                subtitle = when {
                                    background.lockScreen == true && background.backgroundPopup != true -> "请允许后台弹出界面"
                                    background.backgroundPopup == true && background.lockScreen != true -> "请允许锁屏显示"
                                    else -> "允许锁屏显示和后台弹出界面"
                                },
                                granted = background.lockAndPopup,
                                modifier = anchor(ReminderAccess.LOCK_AND_POPUP)
                            ) {
                                openReminderSettings(context, xiaomiSettings(context, "miui.intent.action.APP_PERM_EDITOR"))
                            }
                            if (!background.reviewed && background.denied == null) {
                                HorizontalDivider(color = AppColors.Hairline)
                                Row(
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .bouncyClickable(0.985f) {
                                            confirmBackgroundReview(context)
                                            access = state.copy(background = background.copy(reviewed = true))
                                            guideRequest++
                                        },
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Check, null, tint = AppColors.PrimaryBlue, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        background.reviewLabel, fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold, color = AppColors.PrimaryBlue
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        LightPageTopBar(
            title = "提醒与闹钟",
            onBack = onBack,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }

    if (showDisableConfirmDialog) {
        val matched = disableConfirmInput.trim() == DISABLE_REMINDER_CONFIRM_PHRASE
        val confirmDisable: () -> Unit = {
            if (matched) {
                showDisableConfirmDialog = false
                disableConfirmInput = ""
                medicationViewModel.setMasterReminderEnabled(false)
                android.widget.Toast.makeText(
                    context,
                    "已关闭全部提醒与悬浮提醒",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
        AlertDialog(
            onDismissRequest = {
                showDisableConfirmDialog = false
                disableConfirmInput = ""
            },
            containerColor = Color.White,
            shape = RoundedCornerShape(22.dp),
            title = {
                EdgeToEdgeDialogWindowSetup(matchParentLayout = false)
                Text(
                    text = "确认关闭全部提醒？",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.InkDark
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "关闭后将屏蔽所有时段闹钟、系统通知与悬浮提醒。为防误操作，请输入「$DISABLE_REMINDER_CONFIRM_PHRASE」确认：",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = AppColors.OnSecondaryAction
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFF4F6FA))
                            .border(
                                width = 1.dp,
                                color = if (matched) AppColors.PrimaryBlue else Color(0xFFD8DEE9),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        SmoothBasicTextField(
                            value = disableConfirmInput,
                            onValueChange = { disableConfirmInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            maxLength = 12,
                            textStyle = TextStyle(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.InkDark
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            onKeyboardAction = { confirmDisable() },
                            placeholder = {
                                Text(
                                    text = "请输入：$DISABLE_REMINDER_CONFIRM_PHRASE",
                                    fontSize = 14.sp,
                                    color = Color(0xFFA0A8B8)
                                )
                            }
                        )
                    }
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BorderedActionButton(
                        text = "取消",
                        onClick = {
                            showDisableConfirmDialog = false
                            disableConfirmInput = ""
                        },
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                        cornerRadius = 12.dp
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (matched) Color(0xFFD9534F) else AppColors.DisabledAction)
                            .then(
                                if (matched) {
                                    Modifier.bouncyClickable(pressedScale = 0.97f) { confirmDisable() }
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "确认关闭",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }
        )
    }

    val editing = editingSlotConfig
    if (!locked && (editing != null || showAddSlotDialog)) {
        SlotReminderDialog(
            config = editing,
            existingSlots = slotConfigs,
            canDelete = editing != null,
            defaultReminderType = defaultType,
            onSave = { saved ->
                val isNewSlot = editing == null
                medicationViewModel.saveSlotConfig(saved)
                val typeTitle = saved.effectiveReminderType(defaultType).title
                val effectiveFirstCode = (slotConfigs.filterNot { it.code == saved.code } + saved)
                    .minByOrNull { it.totalMinutes() }?.code
                val hasBoundMeds = medications.any { med ->
                    (med.enabled || med.pausedOnDateIso != null) &&
                        (saved.code in med.slots || (med.slots.isEmpty() && effectiveFirstCode == saved.code))
                }
                val actionPrefix = if (isNewSlot) "已新建" else "已更新"
                val message = if (hasBoundMeds) {
                    "${actionPrefix}每日 ${saved.formattedTime()} $typeTitle"
                } else {
                    "${actionPrefix}每日 ${saved.formattedTime()} $typeTitle（关联用药后按日提醒）"
                }
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            },
            onDelete = {
                editing?.let { target ->
                    medicationViewModel.deleteSlotConfig(target.code)
                    android.widget.Toast.makeText(
                        context,
                        "已删除每日 ${target.formattedTime()} 提醒",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = {
                editingSlotConfig = null
                showAddSlotDialog = false
            }
        )
    }
}

@Composable
private fun BoxScope.ReminderAccessMask(checking: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.matchParentSize()
            .background(AppColors.CardBg.copy(alpha = 0.82f))
            .clickable(enabled = !checking, onClick = onClick),
        contentAlignment = Alignment.TopCenter
    ) {
        Row(
            // 很多时段时也让引导出现在首屏，整块遮罩都可以点。
            modifier = Modifier.heightIn(max = 240.dp).fillMaxHeight().wrapContentHeight()
                .clip(CircleShape).background(AppColors.PrimaryAction)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.Lock, null, tint = AppColors.OnPrimaryAction, modifier = Modifier.size(16.dp))
            Text(
                if (checking) "正在检查权限" else "先打开全部提醒配置",
                modifier = Modifier.weight(1f, fill = false),
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.OnPrimaryAction
            )
            if (!checking) {
                Icon(Icons.Default.KeyboardArrowDown, null, tint = AppColors.OnPrimaryAction, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun PermissionSectionTitle(title: String) {
    Text(
        title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
        color = AppColors.MutedSlate, modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun PermissionSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PermissionSectionTitle(title)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(AppColors.CardBg)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            content = content
        )
    }
}

private fun xiaomiSettings(context: Context, action: String) = Intent(action)
    .setPackage("com.miui.securitycenter")
    .putExtra("extra_pkgname", context.packageName)
    .putExtra("package_name", context.packageName)
    .putExtra("packageName", context.packageName)

private fun openReminderSettings(context: Context, target: Intent) {
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    for (intent in listOf(target, details, Intent(Settings.ACTION_SETTINGS))) {
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    android.widget.Toast.makeText(context, "请在系统设置中查看用药提醒的权限", android.widget.Toast.LENGTH_SHORT).show()
}

@Composable
private fun PermissionStatusRow(
    title: String,
    subtitle: String,
    granted: Boolean?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .bouncyClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.InkDark
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = AppColors.OnSecondaryAction
            )
        }

        Spacer(Modifier.width(10.dp))

        if (granted == true) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColors.SoftBlueBg)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(AppColors.PrimaryBlue),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                }
                Text(
                    text = "已开启",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.PrimaryBlue
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColors.SoftFieldBg)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "去检查",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.OnSecondaryAction
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = AppColors.MutedSlate,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun SettingsRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    badge: String? = null,
    badgeActive: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(AppColors.SoftBlueBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = iconColor, modifier = Modifier.size(18.dp))
        }

        Spacer(Modifier.width(12.dp))

        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.InkDark,
            modifier = Modifier.weight(1f)
        )

        if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (badgeActive) AppColors.SoftBlueBg else Color(0xFFF0F1F4))
                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
            ) {
                Text(
                    badge,
                    fontSize = 12.sp,
                    color = if (badgeActive) AppColors.PrimaryBlue else AppColors.MutedSlate,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
            Spacer(Modifier.width(6.dp))
        }

        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            null,
            tint = Color(0xFFD4D4D8),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun HomeLayoutOptionCard(
    title: String,
    subtitle: String,
    isGrid: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accentBlue = AppColors.PrimaryBlue
    val borderColor = if (selected) accentBlue.copy(alpha = 0.45f) else Color.Transparent
    val cardBg = if (selected) AppColors.SoftBlueBg else Color(0xFFF5F6F8)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .border(if (selected) 0.75.dp else 0.dp, borderColor, RoundedCornerShape(12.dp))
            .bouncyClickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFFE5E8EE))
                .padding(5.dp)
        ) {
            if (isGrid) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    repeat(2) {
                        Row(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            repeat(2) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.White)
                                        .padding(2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) accentBlue else Color(0xFF94A3B8))
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    repeat(3) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.White)
                                .padding(horizontal = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) accentBlue else Color(0xFF94A3B8))
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFCBD5E1))
                            )
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) accentBlue else AppColors.InkDark,
                maxLines = 1
            )
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                color = AppColors.MutedSlate,
                maxLines = 1
            )
        }
    }
}

/**
 * 解析备份导出 / 导入时的默认初始目录 Uri：
 * 1. 优先定位到 `Documents/<包名>` 目录（导出时尝试预先创建目录，方便用户直接点保存）；
 * 2. 若受分区存储限制暂不可直接探测目录，则回退到上次成功导出/导入的 Uri；
 * 3. 最后兜底定位到 `Documents` 根目录。
 */
private fun resolveBackupInitialUri(context: Context, createIfPossible: Boolean): Uri {
    val pkgName = context.packageName
    val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
    val pkgDir = File(docsDir, pkgName)
    if (createIfPossible && !pkgDir.exists()) {
        runCatching { pkgDir.mkdirs() }
    }
    if (pkgDir.exists() && pkgDir.isDirectory) {
        return DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            "primary:Documents/$pkgName"
        )
    }
    val lastSaved = LocalStorage(context).getLastBackupUri()
    if (!lastSaved.isNullOrBlank()) {
        return Uri.parse(lastSaved)
    }
    return DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents",
        "primary:Documents"
    )
}
