package com.imm.yongyaotixing.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.imm.yongyaotixing.alarm.ReminderDelivery
import com.imm.yongyaotixing.data.model.DoseKey
import com.imm.yongyaotixing.data.model.DoseAnswer
import com.imm.yongyaotixing.data.model.TakingProgress
import com.imm.yongyaotixing.data.model.HomeLayoutMode
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.DailyChecklist
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.ui.components.BouncyOverscrollContainer
import com.imm.yongyaotixing.ui.components.FullScreenEmptyPanel
import com.imm.yongyaotixing.ui.components.LiquidGlassSlotTabBar
import com.imm.yongyaotixing.ui.components.MedicationActionConfirmation
import com.imm.yongyaotixing.ui.components.MedicationConfirmAction
import com.imm.yongyaotixing.ui.components.MedicationDetailDialog
import com.imm.yongyaotixing.ui.components.MedicationPackageIcon
import com.imm.yongyaotixing.ui.components.MedicationPackageVisual
import com.imm.yongyaotixing.ui.components.SettingsPictoIcon
import com.imm.yongyaotixing.ui.components.SkippedStampBadge
import com.imm.yongyaotixing.ui.components.StructuredRuleLines
import com.imm.yongyaotixing.ui.components.TakeMedicationCapsuleIcon
import com.imm.yongyaotixing.ui.components.TakenStampBadge
import com.imm.yongyaotixing.ui.components.bouncyClickable
import com.imm.yongyaotixing.ui.medication.MedicationViewModel
import com.imm.yongyaotixing.ui.medication.SlotSelectionPolicy
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val CoolGrayBg = AppColors.PageBg
private val PillTagGray = Color(0xFFE8E8EC)
private val CharcoalText = AppColors.InkDark
private val MutedSlate = AppColors.MutedSlate
private val PrimaryBlue = AppColors.PrimaryBlue
private val SoftBlueBg = AppColors.SoftBlueBg
private val CoralRed = AppColors.CoralRed
private val SoftRedBg = AppColors.SoftRedBg
private val SlotTabSlide = tween<Float>(320, easing = CubicBezierEasing(0.2f, 0.88f, 0.25f, 1f))

private data class SlotMedication(val slot: SlotConfig, val medication: Medication, val dose: DoseKey)

@Composable
fun HomeScreen(
    viewModel: MedicationViewModel,
    isActive: Boolean = true,
    requestedSlotCode: String? = null,
    onConsumeRequestedSlot: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenMedications: () -> Unit = onOpenSettings
) {
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val progressByDose by viewModel.progressByDose.collectAsStateWithLifecycle()
    val selectedSlot by viewModel.selectedSlot.collectAsStateWithLifecycle()
    val completedSlots by viewModel.completedSlots.collectAsStateWithLifecycle()
    val activeSlots by viewModel.activeSlots.collectAsStateWithLifecycle()
    val reminderSettings by viewModel.reminderSettings.collectAsStateWithLifecycle()
    val homeLayoutMode by viewModel.homeLayoutMode.collectAsStateWithLifecycle()
    val requestedGuideDose by viewModel.requestedGuideDose.collectAsStateWithLifecycle()

    val recordVersion by viewModel.recordVersion.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    var showSyncProgress by remember { mutableStateOf(false) }
    LaunchedEffect(syncStatus.busy) {
        // 短暂的本地比对无需闪一下加载动画。
        if (syncStatus.busy) delay(160L)
        showSyncProgress = syncStatus.busy
    }

    var showChecklist by remember(recordVersion) { mutableStateOf(false) }
    var preview by remember(recordVersion) { mutableStateOf<SlotMedication?>(null) }
    var guide by remember(recordVersion) { mutableStateOf<DoseKey?>(null) }
    var pendingUnmark by remember(recordVersion) { mutableStateOf<SlotMedication?>(null) }
    var rippleBoostToken by remember { mutableIntStateOf(0) }

    val loadedDate by viewModel.loadedDateIso.collectAsStateWithLifecycle()
    val isDataLoaded = loadedDate != null
    val isHomeUnconfigured = activeSlots.isEmpty()
    val dialogOpen by remember(recordVersion) {
        derivedStateOf { showChecklist || guide != null || preview != null || pendingUnmark != null }
    }

    // 按分钟粒度去重，仅在首页活跃且分钟真正跳变时更新顶栏时间，彻底消除每 15 秒无意义的全页重组
    var minuteEpoch by remember { mutableLongStateOf(System.currentTimeMillis() / 60_000L) }
    LaunchedEffect(isActive, recordVersion) {
        if (!isActive) return@LaunchedEffect
        while (true) {
            val nowMs = System.currentTimeMillis()
            val curMin = nowMs / 60_000L
            if (curMin != minuteEpoch) {
                val previousDay = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(minuteEpoch * 60_000L))
                val currentDay = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
                minuteEpoch = curMin
                if (previousDay != currentDay) viewModel.loadData(autoAdvanceSlot = !dialogOpen)
            }
            val msUntilNextMinute = (60_000L - (nowMs % 60_000L)).coerceIn(1_000L, 60_000L)
            delay(msUntilNextMinute)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                minuteEpoch = System.currentTimeMillis() / 60_000L
                // 同步锁屏闹钟打卡状态与跨天刷新；切回首页时不强行跳走当前正在浏览的时段。
                viewModel.refreshLocalOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val dateStr = remember(minuteEpoch) {
        SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date(minuteEpoch * 60_000L))
    }
    val timeStr = remember(minuteEpoch) {
        SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(minuteEpoch * 60_000L))
    }
    val now = remember(minuteEpoch) {
        Instant.ofEpochMilli(minuteEpoch * 60_000L).atZone(ZoneId.systemDefault()).toLocalDateTime()
    }
    val todayIso = now.toLocalDate().toString()
    val target = remember(now, activeSlots, medications, completedSlots, reminderSettings) {
        viewModel.homeTarget(now)
    }
    val tomorrowPreview = target?.slot?.takeIf { target.tomorrowMeds.isNotEmpty() && reminderSettings.masterEnabled }
    val tomorrowIso = now.toLocalDate().plusDays(1).toString()
    fun doseFor(slot: SlotConfig) = DoseKey(if (slot == tomorrowPreview) tomorrowIso else todayIso, slot.code)
    val selectedDose = doseFor(selectedSlot)
    val displayedCompleted = remember(tomorrowPreview, tomorrowIso, completedSlots, progressByDose, medications, activeSlots) {
        if (tomorrowPreview == null) return@remember completedSlots
        val tomorrow = progressByDose[doseFor(tomorrowPreview)]
        if (tomorrow?.isComplete(viewModel.getTakingQueue(tomorrowPreview, tomorrowIso)) == true) {
            completedSlots + tomorrowPreview.code
        } else completedSlots - tomorrowPreview.code
    }

    val scope = rememberCoroutineScope()
    val titleBarHeightPx = remember { mutableIntStateOf(0) }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    if (!isDataLoaded) {
        // 首帧加载尚未落定前先保持纯净顶栏，避免先以下标 0 渲染再跳切时产生启动切换动画。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CoolGrayBg)
        ) {
            HomeTopHeaderBar(
                syncing = showSyncProgress,
                timeStr = timeStr,
                dateStr = dateStr,
                onOpenHistory = onOpenHistory,
                onOpenChecklist = { showChecklist = true },
                onOpenSettings = onOpenSettings,
                onHeaderSized = { titleBarHeightPx.intValue = it },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
        return
    }

    val startupSlotCode = requestedSlotCode?.takeIf { code -> activeSlots.any { it.code == code } }
        ?: selectedSlot.code
    val initialPage = activeSlots.indexOfFirst { it.code == startupSlotCode }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialPage) { activeSlots.size }

    // 仅外部修改 selectedSlot（且非当前正在执行的滚动目标）时同步 Pager，彻底消除点击 Tab 时的双重动画打断冲突
    LaunchedEffect(selectedSlot, activeSlots, requestedSlotCode) {
        if (requestedSlotCode != null &&
            activeSlots.any { it.code == requestedSlotCode } &&
            selectedSlot.code != requestedSlotCode
        ) {
            return@LaunchedEffect
        }
        val idx = activeSlots.indexOfFirst { it.code == selectedSlot.code }
        if (idx >= 0 && idx != pagerState.targetPage && idx != pagerState.currentPage && !pagerState.isScrollInProgress) {
            if (abs(idx - pagerState.currentPage) > 1) {
                // 跨过已完成或无药的时段，避免中间页在切换时闪过。
                pagerState.scrollToPage(idx)
            } else {
                pagerState.animateScrollToPage(
                    page = idx,
                    animationSpec = spring(dampingRatio = 0.90f, stiffness = 480f)
                )
            }
        }
    }

    // 忽略初次订阅的旧页码，避免加载配置时把自动定位覆盖回第一页。
    LaunchedEffect(pagerState, activeSlots) {
        snapshotFlow { pagerState.settledPage }.drop(1).collect { page ->
            val slot = activeSlots.getOrNull(page)
            if (slot != null && slot.code != viewModel.selectedSlot.value.code) {
                viewModel.selectSlot(slot)
            }
        }
    }

    val takingQueue = remember(medications, selectedSlot, activeSlots, selectedDose) {
        viewModel.getTakingQueue(selectedSlot, selectedDose.dateIso)
    }
    val progress = progressByDose[selectedDose] ?: TakingProgress()
    val nextUntakenMed = progress.nextIndex(takingQueue)?.let { takingQueue[it] }
    // 只延后首页标记的出现，等服药弹框和奖励页退场，打卡与时段定位仍即时生效。
    var visibleCompleted by remember(recordVersion, loadedDate, todayIso, tomorrowPreview?.code) {
        mutableStateOf(displayedCompleted)
    }
    LaunchedEffect(isActive, dialogOpen, displayedCompleted, loadedDate, todayIso, tomorrowPreview?.code) {
        if (!isActive || dialogOpen || loadedDate != todayIso) return@LaunchedEffect
        if (displayedCompleted.any { it !in visibleCompleted }) delay(160L)
        visibleCompleted = displayedCompleted
    }
    LaunchedEffect(isActive, requestedSlotCode, loadedDate, todayIso, selectedSlot, activeSlots) {
        if (!isActive || requestedSlotCode == null || loadedDate != todayIso) return@LaunchedEffect
        showChecklist = false
        val requested = activeSlots.find { it.code == requestedSlotCode }
        if (requested != null && selectedSlot.code != requested.code) {
            preview = null
            pendingUnmark = null
            guide = null
            viewModel.selectSlot(requested)
            return@LaunchedEffect
        }
        rippleBoostToken++
        onConsumeRequestedSlot()
    }
    LaunchedEffect(isActive, requestedGuideDose, loadedDate, todayIso, selectedSlot, activeSlots) {
        val targetDose = requestedGuideDose ?: return@LaunchedEffect
        if (!isActive || loadedDate != todayIso) return@LaunchedEffect
        showChecklist = false
        preview = null
        pendingUnmark = null
        val targetSlot = activeSlots.find { it.code == targetDose.slotCode }
        if (targetSlot == null) {
            viewModel.consumeRequestedGuideDose()
            return@LaunchedEffect
        }
        if (selectedSlot.code != targetSlot.code) {
            guide = null
            viewModel.selectSlot(targetSlot)
            return@LaunchedEffect
        }
        guide = targetDose
        viewModel.consumeRequestedGuideDose()
    }
    val slotFinished = progress.isComplete(takingQueue)
    val nextStage = remember(
        slotFinished, selectedSlot, activeSlots, medications, todayIso, tomorrowPreview, displayedCompleted
    ) {
        if (slotFinished && selectedSlot != tomorrowPreview) {
            SlotSelectionPolicy.nextStage(
                activeSlots, medications, selectedSlot, todayIso,
                tomorrowPreview?.takeUnless { it.code in displayedCompleted }, displayedCompleted
            )
        } else null
    }

    val effectiveDefaultType = if (reminderSettings.masterEnabled) {
        reminderSettings.resolvedDefaultType()
    } else {
        SlotReminderType.OFF
    }
    val selectedSlotWindowOpen = remember(selectedSlot, selectedDose, now, effectiveDefaultType) {
        selectedSlot.isTakingWindowOpen(
            doseDate = LocalDate.parse(selectedDose.dateIso),
            now = now,
            defaultType = effectiveDefaultType
        )
    }
    val showBottomBar = !isHomeUnconfigured && (
        slotFinished || (nextUntakenMed != null && (selectedSlotWindowOpen || progress.taken.isNotEmpty() || progress.skipped.isNotEmpty()))
    )

    // 以整个悬浮区的实际高度避让，包含太阳探出的空间和大字号下增加的高度。
    var headerAreaPx by remember { mutableIntStateOf(0) }
    val contentTopPadding = with(LocalDensity.current) {
        if (headerAreaPx > 0) headerAreaPx.toDp() + 12.dp else statusTop + 152.dp
    }
    var footerHeightPx by remember { mutableIntStateOf(0) }
    val contentBottomPadding = navBottom + if (showBottomBar) {
        with(LocalDensity.current) { (footerHeightPx.toDp() + 16.dp).coerceAtLeast(108.dp) }
    } else {
        24.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CoolGrayBg)
    ) {
        if (isHomeUnconfigured) {
            // 未配置态与各时间段共用同一整屏空布局
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = statusTop + 68.dp, bottom = navBottom + 24.dp),
                contentAlignment = Alignment.Center
            ) {
                FullScreenEmptyPanel(
                    title = "暂无用药方案",
                    subtitle = "添加用药方案并配置服药时间",
                    actionText = "添加用药方案",
                    onAction = onOpenMedications,
                    modifier = Modifier.padding(horizontal = 20.dp)
                ) {
                    TakeMedicationCapsuleIcon(size = 30.dp, tint = PrimaryBlue)
                }
            }
        } else {
            // ── 1. 真正 100% 全屏满高的可滑动 Pager 内容画布（上下拉动回弹贯穿全屏无截断）──
            @OptIn(ExperimentalFoundationApi::class)
            CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = pagerState,
                        snapPositionalThreshold = 0.25f,
                        snapAnimationSpec = spring(dampingRatio = 0.92f, stiffness = 500f)
                    ),
                    key = { index -> activeSlots.getOrNull(index)?.code ?: index },
                    modifier = Modifier.fillMaxSize()
                ) { pageIndex ->
                    val pageSlot = activeSlots.getOrNull(pageIndex) ?: selectedSlot
                    val pageDose = doseFor(pageSlot)
                    SlotContentPage(
                        slot = pageSlot,
                        todayIso = pageDose.dateIso,
                        firstSlotCode = activeSlots.firstOrNull()?.code ?: pageSlot.code,
                        medications = medications,
                        progress = progressByDose[pageDose] ?: TakingProgress(),
                        layoutMode = homeLayoutMode,
                        topPadding = contentTopPadding,
                        bottomPadding = contentBottomPadding,
                        emptyBottomPadding = navBottom + 24.dp,
                        onPreviewMed = { med -> preview = SlotMedication(pageSlot, med, pageDose) },
                        onAddMedication = onOpenMedications
                    )
                }
            }
        }

        // ── 2. 顶部悬浮层：柔雾渐变顶栏 + 白瓷时段胶囊 ──────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .onSizeChanged { headerAreaPx = it.height }
                .zIndex(2f)
        ) {
            HomeTopHeaderBar(
                syncing = showSyncProgress,
                timeStr = timeStr,
                dateStr = dateStr,
                onOpenHistory = onOpenHistory,
                onOpenChecklist = { showChecklist = true },
                onOpenSettings = onOpenSettings,
                onHeaderSized = { titleBarHeightPx.intValue = it }
            )

            if (!isHomeUnconfigured) {
                LiquidGlassSlotTabBar(
                    slots = activeSlots,
                    pagerState = pagerState,
                    completedSlots = visibleCompleted,
                    onSelectSlot = { idx, slot ->
                        viewModel.selectSlot(slot)
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = idx,
                                animationSpec = SlotTabSlide
                            )
                        }
                    },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }

        // 仅有按需药且未打卡时，不显示“已服用完毕”；未到服用时间节点且尚无打卡记录时隐藏底部按钮。
        if (showBottomBar) {
            val showActionRipple = isActive && !dialogOpen && selectedSlot != tomorrowPreview && selectedSlotWindowOpen
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .graphicsLayer { clip = false }
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                CoolGrayBg.copy(alpha = 0f),
                                CoolGrayBg.copy(alpha = 0.94f),
                                CoolGrayBg
                            )
                        )
                    )
                    .navigationBarsPadding()
                    .onSizeChanged { footerHeightPx = it.height }
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                if (nextUntakenMed != null) {
                    TakingActionBar(
                        text = when {
                            selectedSlot == tomorrowPreview -> "明天 ${selectedSlot.formattedTime()} · ${if (progress.taken.isEmpty()) "开始吃药" else "继续吃药"}"
                            nextUntakenMed.isConditional -> "还有 ${takingQueue.count { it.isConditional && progress.isPending(it) }} 种按需药待确认"
                            takingQueue.any { !it.isConditional && it.id in progress.taken } -> "继续吃药"
                            else -> "开始吃药"
                        },
                        showRipple = showActionRipple,
                        boostToken = rippleBoostToken,
                        onClick = { guide = selectedDose }
                    )
                } else {
                    CompletedSlotBar(
                        slot = selectedSlot,
                        nextStage = nextStage,
                        isTomorrow = tomorrowPreview != null && nextStage == tomorrowPreview,
                        onViewNext = viewModel::selectSlot
                    )
                }
            }
        }
    }

    AnimatedVisibility(
        visible = showChecklist && isActive,
        enter = slideInHorizontally(tween(240)) { it },
        exit = slideOutHorizontally(tween(190)) { it }
    ) {
        val checklist = remember(selectedDose.dateIso, activeSlots, medications, progressByDose) {
            DailyChecklist(selectedDose.dateIso, activeSlots, medications, progressByDose)
        }
        DoseChecklistScreen(
            checklist = checklist,
            initialSlotCode = selectedSlot.code,
            isTomorrow = selectedDose.dateIso == tomorrowIso,
            onBack = { showChecklist = false }
        )
    }

    LaunchedEffect(takingQueue.isEmpty(), selectedDose, selectedSlotWindowOpen, progress) {
        if (takingQueue.isEmpty() || guide != selectedDose || (!selectedSlotWindowOpen && progress.taken.isEmpty() && progress.skipped.isEmpty())) {
            guide = null
        }
    }
    if (guide == selectedDose && takingQueue.isNotEmpty()) {
        LifecycleStartEffect(selectedDose) {
            ReminderDelivery.guidedDose.value = selectedDose
            onStopOrDispose { ReminderDelivery.guidedDose.compareAndSet(selectedDose, null) }
        }
        GuidedTakingDialog(
            titleBarHeight = with(LocalDensity.current) { titleBarHeightPx.intValue.toDp() },
            slot = if (selectedSlot == tomorrowPreview) selectedSlot.copy(label = "明天 ${selectedSlot.formattedTime()}") else selectedSlot,
            queue = takingQueue,
            progress = progress,
            onAnswer = { med, answer -> viewModel.answerDose(selectedSlot, med, answer, selectedDose.dateIso) },
            onRequestUnmark = { med -> pendingUnmark = SlotMedication(selectedSlot, med, selectedDose) },
            onPreview = { med -> preview = SlotMedication(selectedSlot, med, selectedDose) },
            onPauseMed = if (selectedSlot == tomorrowPreview) null else { med -> viewModel.toggleEnabled(med.id) },
            onCheckSkipPrompt = { med -> viewModel.checkSkipStreakPrompt(med, selectedDose.dateIso) },
            onCompleteAll = { uncheckedIds ->
                if (viewModel.finishTaking(selectedSlot, uncheckedIds, selectedDose.dateIso)) guide = null
            },
            onDismiss = { guide = null }
        )
    }

    pendingUnmark?.let { request ->
        val medId = request.medication.id
        if (medId in progressByDose[request.dose]?.taken.orEmpty()) {
            MedicationActionConfirmation(
                medication = request.medication,
                slot = request.slot,
                action = MedicationConfirmAction.UNMARK_TAKEN,
                onCancel = { pendingUnmark = null },
                onConfirm = {
                    pendingUnmark = null
                    viewModel.answerDose(request.slot, request.medication, DoseAnswer.PENDING, request.dose.dateIso)
                }
            )
        } else {
            // 跨天或其他页面已更新这条记录，旧确认框失效。
            LaunchedEffect(request) { pendingUnmark = null }
        }
    }

    preview?.let { request ->
        val med = medications.find { it.id == request.medication.id } ?: request.medication
        val slot = request.slot
        val doseProgress = progressByDose[request.dose]
        val taken = med.id in doseProgress?.taken.orEmpty()
        val skipped = med.id in doseProgress?.skipped.orEmpty()
        val medDueOnDoseDate = med.isDueOn(request.dose.dateIso)
        val slotWindowOpen = slot.isTakingWindowOpen(
            doseDate = LocalDate.parse(request.dose.dateIso),
            now = now,
            defaultType = effectiveDefaultType
        )
        val canActOnMed = medDueOnDoseDate && slotWindowOpen
        LaunchedEffect(med.id, request.dose.dateIso, canActOnMed, taken, skipped) {
            if (canActOnMed && !taken && !skipped) {
                viewModel.checkSkipStreakPrompt(med, request.dose.dateIso)
            }
        }
        MedicationDetailDialog(
            medication = med,
            slotConfigs = activeSlots,
            currentSlot = slot,
            isTaken = taken,
            isSkipped = skipped,
            onToggleTaken = if (canActOnMed || taken) {
                {
                    viewModel.answerDose(slot, med, if (taken) DoseAnswer.PENDING else DoseAnswer.TAKEN, request.dose.dateIso)
                    // 从详情打卡最后一种必吃药时，继续确认按需药。
                    if (!taken && !med.isConditional && slot.code == selectedSlot.code) {
                        val updated = viewModel.progressByDose.value[request.dose]
                        val next = updated?.nextIndex(takingQueue)
                        if (next != null && takingQueue[next].isConditional) guide = selectedDose
                    }
                }
            } else null,
            onNotNeeded = if (canActOnMed) {
                { viewModel.answerDose(slot, med, DoseAnswer.NOT_NEEDED, request.dose.dateIso) }
            } else null,
            onRestorePending = if (canActOnMed || skipped) {
                { viewModel.answerDose(slot, med, DoseAnswer.PENDING, request.dose.dateIso) }
            } else null,
            onTogglePause = if (request.dose.dateIso == todayIso && (!med.enabled || canActOnMed)) {
                { viewModel.toggleEnabled(med.id) }
            } else null,
            onDismiss = { preview = null }
        )
    }
}

@Composable
private fun HomeTopHeaderBar(
    syncing: Boolean,
    timeStr: String,
    dateStr: String,
    onOpenHistory: () -> Unit,
    onOpenChecklist: () -> Unit,
    onOpenSettings: () -> Unit,
    onHeaderSized: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { onHeaderSized(it.height) }
            .background(
                Brush.verticalGradient(
                    0.0f to CoolGrayBg,
                    0.72f to CoolGrayBg.copy(alpha = 0.94f),
                    1.0f to CoolGrayBg.copy(alpha = 0f)
                )
            )
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .clip(RoundedCornerShape(8.dp))
                .bouncyClickable(pressedScale = 0.96f, onClick = onOpenHistory)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = timeStr,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = CharcoalText,
                lineHeight = 30.sp,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Spacer(Modifier.width(10.dp))
            if (syncing) {
                Column(
                    Modifier.align(Alignment.CenterVertically).widthIn(max = 104.dp)
                        .clip(RoundedCornerShape(14.dp)).background(SoftBlueBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "用药同步中", fontSize = 12.sp, lineHeight = 16.sp,
                        color = Color(0xFF155BBD), fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                        color = PrimaryBlue, trackColor = PrimaryBlue.copy(alpha = 0.14f)
                    )
                }
            } else {
                Text(
                    text = dateStr, fontSize = 12.5.sp, color = MutedSlate,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .height(42.dp)
                    .shadow(1.5.dp, RoundedCornerShape(13.dp), ambientColor = Color.Black.copy(alpha = 0.05f))
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.White)
                    .border(0.6.dp, Color(0xFFE3E7F0), RoundedCornerShape(13.dp))
                    .bouncyClickable(pressedScale = 0.94f, onClick = onOpenChecklist),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                ChecklistIcon()
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "清单",
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF4B5563)
                )
            }

            Column(
                modifier = Modifier
                    .width(48.dp)
                    .height(42.dp)
                    .shadow(1.5.dp, RoundedCornerShape(13.dp), ambientColor = Color.Black.copy(alpha = 0.05f))
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.White)
                    .border(0.6.dp, Color(0xFFE3E7F0), RoundedCornerShape(13.dp))
                    .bouncyClickable(pressedScale = 0.94f, onClick = onOpenSettings),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                SettingsPictoIcon(size = 17.dp)
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "设置",
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF4B5563)
                )
            }
        }
    }
}

private val ActionShape = RoundedCornerShape(20.dp)
private val NextStageSurface = Brush.horizontalGradient(listOf(Color.White, Color(0xFFE6EFFF)))

@Composable
private fun TakingActionBar(
    text: String,
    showRipple: Boolean,
    boostToken: Int,
    onClick: () -> Unit
) {
    val staticZero = remember { mutableFloatStateOf(0f) }
    val ripplePhaseState: State<Float> = if (showRipple) {
        val infinite = rememberInfiniteTransition(label = "takingBtnRipple")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "takingRipplePhase"
        )
    } else {
        staticZero
    }
    val boostPulse = remember { Animatable(1f) }
    LaunchedEffect(boostToken) {
        if (boostToken > 0) {
            boostPulse.snapTo(0f)
            boostPulse.animateTo(1f, tween(durationMillis = 580, easing = LinearOutSlowInEasing))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { clip = false }
            .drawBehind {
                val baseCorner = 20.dp.toPx()
                if (showRipple) {
                    val phase = ripplePhaseState.value
                    for (i in 0..1) {
                        val p = (phase + i * 0.5f) % 1f
                        val eased = 1f - (1f - p) * (1f - p)
                        val spread = 12.dp.toPx() * eased
                        val alpha = ((1f - p) * (1f - p) * 0.42f).coerceIn(0f, 1f)
                        val strokeW = (2.2.dp.toPx() * (1f - 0.45f * p)).coerceAtLeast(1.dp.toPx())
                        drawRoundRect(
                            color = AppColors.PrimaryAction.copy(alpha = alpha),
                            topLeft = Offset(-spread, -spread),
                            size = Size(size.width + spread * 2f, size.height + spread * 2f),
                            cornerRadius = CornerRadius(baseCorner + spread, baseCorner + spread),
                            style = Stroke(width = strokeW)
                        )
                    }
                }
                val bp = boostPulse.value
                if (bp in 0.001f..0.999f) {
                    val spread = 16.dp.toPx() * bp
                    val alpha = (1f - bp) * 0.65f
                    drawRoundRect(
                        color = Color(0xFF4E9EFF).copy(alpha = alpha),
                        topLeft = Offset(-spread, -spread),
                        size = Size(size.width + spread * 2f, size.height + spread * 2f),
                        cornerRadius = CornerRadius(baseCorner + spread, baseCorner + spread),
                        style = Stroke(width = (2.8.dp.toPx() * (1f - 0.5f * bp)).coerceAtLeast(1.dp.toPx()))
                    )
                }
            }
            .bouncyClickable(pressedScale = 0.98f, onClick = onClick)
            .shadow(6.dp, ActionShape, ambientColor = Color(0x302459CF), spotColor = Color(0x402459CF))
            .background(AppColors.PrimaryAction, ActionShape)
            .heightIn(min = 58.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        TakeMedicationCapsuleIcon(size = 22.dp, tint = Color.White)
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun CompletedSlotBar(
    slot: SlotConfig,
    nextStage: SlotConfig?,
    isTomorrow: Boolean,
    onViewNext: (SlotConfig) -> Unit
) {
    val completedLabel = "${slot.formattedTime().removePrefix("0")} ${slot.displayLabel()}用药已完成"
    if (nextStage == null) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .shadow(9.dp, ActionShape, ambientColor = Color(0x7831544C), spotColor = Color(0xAD305D53))
                .background(Color(0xFFE3F3ED), ActionShape)
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompletionCheck()
            Spacer(Modifier.width(8.dp))
            Text(completedLabel, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF115D48))
        }
        return
    }

    val time = if (isTomorrow) "明天 ${nextStage.formattedTime()}" else nextStage.formattedTime()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClickable(pressedScale = 0.98f) { onViewNext(nextStage) }
            .shadow(12.dp, ActionShape, ambientColor = Color(0x8C263D66), spotColor = Color(0xD12B4B82))
            .background(NextStageSurface, ActionShape)
            .border(0.75.dp, Color(0xFFD4E2FA), ActionShape)
            .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val title = "查看 $time ${nextStage.displayLabel()}用药"
                val style = LocalTextStyle.current.copy(
                    fontSize = 18.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    lineBreak = LineBreak.Heading
                )
                val width = rememberTextMeasurer().measure(title, style, softWrap = false).size.width
                Text(
                    text = if (width <= constraints.maxWidth) title else "查看 $time 用药",
                    color = Color(0xFF142E55),
                    style = style
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompletionCheck()
                Spacer(Modifier.width(6.dp))
                Text(completedLabel, color = Color(0xFF50637A), fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(42.dp).background(AppColors.PrimaryAction, CircleShape).padding(10.dp)
        )
    }
}

@Composable
private fun CompletionCheck() {
    Icon(
        Icons.Default.Check,
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(17.dp).background(Color(0xFF168060), CircleShape).padding(2.dp)
    )
}

@Composable
private fun MedicationGroupHeader(
    title: String,
    dotColor: Color,
    total: Int,
    taken: Int? = null
) {
    val complete = taken == total
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).background(dotColor, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = CharcoalText
        )
        Text(
            text = if (taken == null) "$total 种" else "$taken / $total",
            modifier = Modifier
                .background(if (complete) SoftBlueBg else PillTagGray, RoundedCornerShape(10.dp))
                .padding(horizontal = 9.dp, vertical = 3.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (complete) PrimaryBlue else MutedSlate,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun SlotContentPage(
    slot: SlotConfig,
    todayIso: String,
    firstSlotCode: String,
    medications: List<Medication>,
    progress: TakingProgress,
    layoutMode: HomeLayoutMode,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    emptyBottomPadding: androidx.compose.ui.unit.Dp,
    onPreviewMed: (Medication) -> Unit,
    onAddMedication: () -> Unit
) {
    val slotTakenIds = progress.taken
    val hasLinkedMedication = remember(medications, slot, firstSlotCode) {
        medications.any { med ->
            med.slots.contains(slot.code) || (med.slots.isEmpty() && slot.code == firstSlotCode)
        }
    }
    val slotMeds = remember(medications, slot, firstSlotCode, todayIso) {
        medications
            .filter {
                it.isScheduledOn(todayIso) &&
                    (it.slots.contains(slot.code) || (it.slots.isEmpty() && slot.code == firstSlotCode))
            }
            .sortedBy { it.sortOrder }
    }
    val offCycleMeds = remember(medications, slot, firstSlotCode, todayIso) {
        medications
            .filter {
                it.isEnabledOn(todayIso) && (it.weekdays?.any { day -> day in 1..7 } == true) &&
                    !it.isScheduledOn(todayIso) &&
                    (it.slots.contains(slot.code) || (it.slots.isEmpty() && slot.code == firstSlotCode))
            }
            .sortedBy { it.sortOrder }
    }
    val regularMeds = remember(slotMeds, todayIso) { slotMeds.filter { it.isEnabledOn(todayIso) && !it.isConditional } }
    val conditionalMeds = remember(slotMeds, todayIso) { slotMeds.filter { it.isEnabledOn(todayIso) && it.isConditional } }
    val pausedMeds = remember(slotMeds, todayIso) { slotMeds.filter { !it.isEnabledOn(todayIso) } }
    val isPageEmpty = regularMeds.isEmpty() && conditionalMeds.isEmpty() && pausedMeds.isEmpty() && offCycleMeds.isEmpty()
    val pageBottomPadding = if (regularMeds.isEmpty() && conditionalMeds.isEmpty()) emptyBottomPadding else bottomPadding
    val takenCount = regularMeds.count { slotTakenIds.contains(it.id) }

    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    var pageViewportPx by remember { mutableIntStateOf(0) }
    val minPageHeight = with(density) { (pageViewportPx + 2).toDp() }
    val emptyCardHeight = (minPageHeight - topPadding - pageBottomPadding).coerceAtLeast(340.dp)

    BouncyOverscrollContainer(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { pageViewportPx = it.height }
    ) {
        // 全屏满高滚动画布（零 BoxWithConstraints 子组合）：即使内容少于一屏也能整屏跟手拉动回弹
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .heightIn(min = minPageHeight)
                .padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = pageBottomPadding),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
                // 板块 A：长期服用
                if (regularMeds.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MedicationGroupHeader("长期服用", PrimaryBlue, regularMeds.size, takenCount)

                        if (layoutMode == HomeLayoutMode.LIST) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                regularMeds.forEach { med ->
                                    key(med.id) {
                                        val isMedDone = slotTakenIds.contains(med.id)
                                        val isMedSkipped = med.id in progress.skipped
                                        CleanSingleTile(
                                            med = med,
                                            isDone = isMedDone,
                                            isSkipped = isMedSkipped,
                                            onClick = { onPreviewMed(med) }
                                        )
                                    }
                                }
                            }
                        } else {
                            // 保留 46dp 药品图与两行名称，随系统字号增加卡片高度。
                            val tileHeight = with(LocalDensity.current) { (78.dp + 40.sp.toDp()).coerceAtLeast(118.dp) }
                            val rows = remember(regularMeds) { regularMeds.chunked(2) }
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                rows.forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        pair.forEach { med ->
                                            key(med.id) {
                                                val isMedDone = slotTakenIds.contains(med.id)
                                                val isMedSkipped = med.id in progress.skipped
                                                CleanGridTile(
                                                    med = med,
                                                    isDone = isMedDone,
                                                    isSkipped = isMedSkipped,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(tileHeight),
                                                    onClick = { onPreviewMed(med) }
                                                )
                                            }
                                        }
                                        if (pair.size == 1) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 板块 B：按情况服用
                if (conditionalMeds.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MedicationGroupHeader("按情况服用", CoralRed, conditionalMeds.size)

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            conditionalMeds.forEach { prnMed ->
                                key(prnMed.id) {
                                    val isTaken = slotTakenIds.contains(prnMed.id)
                                    ScheduleMedicationTile(
                                        med = prnMed,
                                        isTaken = isTaken,
                                        isSkipped = prnMed.id in progress.skipped,
                                        onClick = { onPreviewMed(prnMed) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 板块 C：本时段关联、但今天不是服药日的周期用药
                if (offCycleMeds.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MedicationGroupHeader("未到服用周期", Color(0xFF9AA5B5), offCycleMeds.size)

                        offCycleMeds.forEach { med ->
                            key(med.id) {
                                val days = med.weekdays.orEmpty().filter { it in 1..7 }.distinct().sorted()
                                val schedule = days.joinToString("、", prefix = "每周", postfix = "服用") {
                                    "一二三四五六日"[it - 1].toString()
                                }
                                ScheduleMedicationTile(
                                    med = med, schedule = schedule, onClick = { onPreviewMed(med) }
                                )
                            }
                        }
                    }
                }

                // 板块 D：今日暂停或长期停用
                if (pausedMeds.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (pausedMeds.any { it.pausedOnDateIso != null }) "暂停使用" else "已停用",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MutedSlate,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            pausedMeds.forEach { med ->
                                key(med.id) {
                                    val pauseDesc = med.pauseReason.ifBlank {
                                        if (med.purpose.isNotBlank()) "原用于${med.purpose}，本阶段已暂停服用（点详情可恢复）"
                                        else "当前阶段已暂停使用（点击详情可随时恢复）"
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .alpha(0.84f)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(Color.White)
                                            .clickable { onPreviewMed(med) }
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(PillTagGray),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                MedicationPackageVisual(
                                                    name = "",
                                                    packageType = med.packageType.ifEmpty { med.pillType },
                                                    themeColor = MutedSlate,
                                                    size = 28.dp,
                                                    showPackageShape = true
                                                )
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = med.name,
                                                        fontSize = 16.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = CharcoalText,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(Color(0xFFECEEF2))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            text = if (med.pausedOnDateIso != null) "暂停使用" else "已停用",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = Color(0xFF6B7280)
                                                        )
                                                    }
                                                }
                                                if (med.purpose.isNotBlank()) {
                                                    Text(
                                                        text = med.purpose,
                                                        fontSize = 11.5.sp,
                                                        color = MutedSlate,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = med.formattedDosage(),
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MutedSlate
                                            )
                                        }

                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(Color(0xFFF3F4F7))
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "停用说明：",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF5D6573)
                                            )
                                            StructuredRuleLines(
                                                rawText = pauseDesc,
                                                textColor = Color(0xFF525866),
                                                dotColor = Color(0xFF94A3B8),
                                                fontSize = 12.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isPageEmpty) {
                    FullScreenEmptyPanel(
                        title = if (hasLinkedMedication) "今天这个时段无需服药" else "这个时段还没有用药方案",
                        subtitle = if (hasLinkedMedication) "当前用药方案今天无需服用" else "为药品选中这个服药时间段后会显示在这里",
                        actionText = if (hasLinkedMedication) null else "添加用药方案",
                        onAction = if (hasLinkedMedication) null else onAddMedication,
                        modifier = Modifier.fillMaxWidth().height(emptyCardHeight)
                    ) {
                        TakeMedicationCapsuleIcon(size = 30.dp, tint = PrimaryBlue)
                    }
                }
        }
    }
}

/**
 * 方案 A · 清透留白 2 列卡片：左上方干净浅蓝圆角图标块 + 右上剂量 + 左下清晰药名（零遮挡高可读）
 */
@Composable
private fun CleanGridTile(
    med: Medication,
    isDone: Boolean,
    isSkipped: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val contentAlphaState = animateFloatAsState(
        targetValue = when {
            isDone -> 0.28f
            isSkipped -> 0.55f
            else -> 1f
        },
        animationSpec = tween(240),
        label = "gridContentAlpha"
    )
    val surfaceAlphaState = animateFloatAsState(
        targetValue = if (isDone || isSkipped) 0.78f else 1f,
        animationSpec = tween(240),
        label = "gridSurfaceAlpha"
    )

    // 外层 Box 不做 clip，确保“已服用”盖章在 1.55x->1.0x 物理弹跳缩放到任意尺寸都不被宽高截断
    Box(
        modifier = modifier.heightIn(min = 96.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .shadow(
                    elevation = if (isDone || isSkipped) 0.dp else 5.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = Color.Black.copy(alpha = 0.045f),
                    spotColor = Color.Black.copy(alpha = 0.045f)
                )
                .clip(RoundedCornerShape(20.dp))
                .drawBehind { drawRect(Color.White.copy(alpha = surfaceAlphaState.value)) }
                .bouncyClickable(pressedScale = 0.975f, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = contentAlphaState.value },
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MedicationPackageIcon(med)

                    Text(
                        text = med.formattedDosage(),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    text = med.name,
                    fontSize = if (med.name.length >= 9) 14.5.sp else 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = CharcoalText,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        TakenStampBadge(
            visible = isDone,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 10.dp)
        )
        SkippedStampBadge(
            visible = !isDone && isSkipped,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 10.dp)
        )
    }
}

/**
 * 方案 A · 清透留白全宽横排卡片（1~3 种药时）：药品内容独立 alpha 退暗 + 独立未裁切「已服用」盖章层
 */
@Composable
private fun CleanSingleTile(
    med: Medication,
    isDone: Boolean,
    isSkipped: Boolean = false,
    onClick: () -> Unit
) {
    val contentAlphaState = animateFloatAsState(
        targetValue = when {
            isDone -> 0.28f
            isSkipped -> 0.55f
            else -> 1f
        },
        animationSpec = tween(240),
        label = "singleContentAlpha"
    )
    val surfaceAlphaState = animateFloatAsState(
        targetValue = if (isDone || isSkipped) 0.78f else 1f,
        animationSpec = tween(240),
        label = "singleSurfaceAlpha"
    )

    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (isDone || isSkipped) 0.dp else 5.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = Color.Black.copy(alpha = 0.045f),
                    spotColor = Color.Black.copy(alpha = 0.045f)
                )
                .clip(RoundedCornerShape(20.dp))
                .drawBehind { drawRect(Color.White.copy(alpha = surfaceAlphaState.value)) }
                .bouncyClickable(pressedScale = 0.98f, onClick = onClick)
                .padding(horizontal = 15.dp, vertical = 15.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = contentAlphaState.value },
                verticalAlignment = Alignment.Top
            ) {
                MedicationPackageIcon(med, size = 48.dp)

                Spacer(Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = med.name,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = CharcoalText,
                        lineHeight = 22.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (med.purpose.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = med.purpose,
                            fontSize = 12.5.sp,
                            color = MutedSlate,
                            lineHeight = 18.sp
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                Text(
                    text = med.formattedDosage(),
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryBlue
                )
            }
        }

        TakenStampBadge(
            visible = isDone,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
        )
        SkippedStampBadge(
            visible = !isDone && isSkipped,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
        )
    }
}

/**
 * 按需与未到周期共用横排卡片。周期信息替换条件说明，保留实际包装和剂量。
 */
@Composable
private fun ScheduleMedicationTile(
    med: Medication,
    isTaken: Boolean = false,
    isSkipped: Boolean = false,
    schedule: String? = null,
    onClick: () -> Unit
) {
    val contentAlphaState = animateFloatAsState(
        targetValue = when {
            isTaken -> 0.28f
            isSkipped -> 0.55f
            else -> 1f
        },
        animationSpec = tween(240),
        label = "prnContentAlpha"
    )
    val surfaceAlphaState = animateFloatAsState(
        targetValue = if (isTaken || isSkipped) 0.78f else 1f,
        animationSpec = tween(240),
        label = "prnSurfaceAlpha"
    )

    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (isTaken || isSkipped) 0.dp else 5.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = Color.Black.copy(alpha = 0.045f),
                    spotColor = Color.Black.copy(alpha = 0.045f)
                )
                .clip(RoundedCornerShape(20.dp))
                .drawBehind { drawRect(Color.White.copy(alpha = surfaceAlphaState.value)) }
                .bouncyClickable(pressedScale = 0.985f) { onClick() }
                .padding(15.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = contentAlphaState.value },
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    MedicationPackageIcon(med)

                    Spacer(Modifier.width(8.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = med.name,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = CharcoalText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (med.purpose.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = med.purpose,
                                fontSize = 12.5.sp,
                                color = MutedSlate,
                                lineHeight = 18.sp
                            )
                        }
                    }

                    Spacer(Modifier.width(10.dp))

                    Text(
                        text = med.formattedDosage(),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryBlue
                    )
                }

                val instructions = schedule ?: med.notes.trim()
                if (instructions.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFF4F6FA))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(11.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(PrimaryBlue)
                            )
                            Text(
                                text = if (schedule != null) "服用周期" else "服用说明",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryBlue
                            )
                        }
                        StructuredRuleLines(
                            rawText = instructions,
                            textColor = Color(0xFF475569),
                            dotColor = PrimaryBlue.copy(alpha = 0.65f),
                            fontSize = 12.5.sp,
                            lineHeight = 18.5.sp
                        )
                    }
                }
            }
        }

        TakenStampBadge(
            visible = isTaken,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 50.dp)
        )
        SkippedStampBadge(
            visible = !isTaken && isSkipped,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 50.dp)
        )
    }
}
