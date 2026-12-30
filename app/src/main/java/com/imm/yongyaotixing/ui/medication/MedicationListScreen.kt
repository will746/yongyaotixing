package com.imm.yongyaotixing.ui.medication

import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.MedicationNameSorter
import com.imm.yongyaotixing.data.model.RecommendedSlotPreset
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.model.TimeSlot
import com.imm.yongyaotixing.ui.components.SmoothBasicTextField
import com.imm.yongyaotixing.ui.components.BorderedActionButton
import com.imm.yongyaotixing.ui.components.BouncyOverscrollContainer
import com.imm.yongyaotixing.ui.components.DialogCardBorder
import com.imm.yongyaotixing.ui.components.DialogGrayBg
import com.imm.yongyaotixing.ui.components.EdgeToEdgeDialogWindowSetup
import com.imm.yongyaotixing.ui.components.LightPageTopBar
import com.imm.yongyaotixing.ui.components.MedicationPackageVisual
import com.imm.yongyaotixing.ui.components.PAGE_ENTER_DURATION_MS
import com.imm.yongyaotixing.ui.components.PAGE_EXIT_DURATION_MS
import com.imm.yongyaotixing.ui.components.PackageShape
import com.imm.yongyaotixing.ui.components.PageEnterEasing
import com.imm.yongyaotixing.ui.components.PageExitEasing
import com.imm.yongyaotixing.ui.components.PrewarmedSingleOverlayHost
import com.imm.yongyaotixing.ui.components.PrimaryActionButton
import com.imm.yongyaotixing.ui.components.SlotColorfulSvgIcon
import com.imm.yongyaotixing.ui.components.SpringSegmentedPillBar
import com.imm.yongyaotixing.ui.components.applyPredictiveBackTransform
import com.imm.yongyaotixing.ui.components.bouncyClickable
import com.imm.yongyaotixing.ui.components.rememberPredictiveBackController
import com.imm.yongyaotixing.ui.home.SlotReminderDialog
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class PackageTypeOption(
    val key: String,
    val label: String,
    val desc: String
)

val PRESET_PACKAGE_TYPES = listOf(
    PackageTypeOption(PackageShape.LONG_BOX.key, "长条药盒", "横向薄纸盒"),
    PackageTypeOption(PackageShape.SQUARE_BOX.key, "方形药盒", "方正纸盒"),
    PackageTypeOption(PackageShape.SMALL_BOTTLE.key, "小药瓶", "半透明药片瓶"),
    PackageTypeOption(PackageShape.FLIP_TOP_BOX.key, "硬塑翻盖盒", "圆角硬塑药盒"),
    PackageTypeOption(PackageShape.SACHET.key, "冲剂袋", "窄长冲剂袋"),
    PackageTypeOption(PackageShape.PILL.key, "单颗药丸", "一颗长圆药丸")
)

val PRESET_COLORS = listOf(
    "#1677FF", "#EF4444", "#0EA5E9",
    "#6366F1", "#10B981", "#F59E0B"
)

val DEFAULT_CATEGORIES = listOf(
    "高血压", "糖尿病", "心脏病", "心脑血管", "基础疾病", "胃肠消化", "骨骼关节", "呼吸系统", "维生素"
)

val PRESET_UNITS = listOf("片", "粒", "颗", "袋", "瓶", "支", "毫升", "包", "克")

private val PageBg = AppColors.PageBg
private val SoftFieldBg = AppColors.SoftFieldBg
private val HairlineColor = AppColors.Hairline
private val InkDark = AppColors.InkDark
private val MutedSlate = AppColors.MutedSlate
private val PrimaryBlue = AppColors.PrimaryBlue
private val SoftBlueBg = AppColors.SoftBlueBg
private val CoralRed = AppColors.CoralRed
private val SoftRedBg = AppColors.SoftRedBg

private sealed interface MedicationEditorTarget {
    data object Create : MedicationEditorTarget
    data class Edit(val medication: Medication) : MedicationEditorTarget
}

@Composable
fun MedicationListScreen(
    viewModel: MedicationViewModel,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val slotConfigs by viewModel.slotConfigs.collectAsStateWithLifecycle()
    val pinnedCategories by viewModel.pinnedCategories.collectAsStateWithLifecycle()
    val customCategories by viewModel.customCategories.collectAsStateWithLifecycle()

    var editorTarget by remember { mutableStateOf<MedicationEditorTarget?>(null) }
    var detailMedicationId by remember { mutableStateOf<String?>(null) }
    var cachedDetailMedication by remember { mutableStateOf<Medication?>(null) }
    val detailMedication = medications.firstOrNull { it.id == detailMedicationId }
    val isDetailOpen = detailMedicationId != null && detailMedication != null
    var keepDetailAbove by remember { mutableStateOf(false) }
    val detailBackController = rememberPredictiveBackController()
    var cachedEditorTarget by remember { mutableStateOf<MedicationEditorTarget?>(null) }
    var editorOpenToken by remember { mutableIntStateOf(0) }

    // 像日历页和设置页一样：进入配药方案 200ms 后在底层 (zIndex = 0f) 静默完成 2 帧 GPU 预热并保活 MedicationEditScreen；
    // 点击「编辑」或「添加」时只需 <0.3ms 热回填字段并由 GPU RenderThread 平移现成图层，彻底消灭首次/每次打开编辑页的冷组合掉帧！
    var editorPrewarmed by remember { mutableStateOf(false) }
    var editorGpuReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(200L)
        editorPrewarmed = true
        withFrameNanos { }
        withFrameNanos { }
        editorGpuReady = true
    }

    val isEditorOpen = editorTarget != null
    var keepEditorAbove by remember { mutableStateOf(false) }
    val editorBackController = rememberPredictiveBackController()

    LaunchedEffect(isDetailOpen) {
        if (isDetailOpen) {
            keepDetailAbove = true
            detailBackController.resetInstant()
        } else if (keepDetailAbove) {
            delay(PAGE_EXIT_DURATION_MS.toLong() + 32L)
            keepDetailAbove = false
            detailBackController.resetInstant()
        }
    }
    PredictiveBackHandler(enabled = isDetailOpen && !isEditorOpen && !keepEditorAbove) { progressFlow ->
        detailBackController.handleBackFlow(progressFlow) { detailMedicationId = null }
    }
    val detailProgressState = animateFloatAsState(
        targetValue = if (isDetailOpen) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isDetailOpen) PAGE_ENTER_DURATION_MS else PAGE_EXIT_DURATION_MS,
            easing = if (isDetailOpen) PageEnterEasing else PageExitEasing
        ),
        label = "medPlanDetailSlideProgress"
    )

    LaunchedEffect(isEditorOpen) {
        if (isEditorOpen) {
            keepEditorAbove = true
            editorBackController.resetInstant()
        } else if (keepEditorAbove) {
            delay(PAGE_EXIT_DURATION_MS.toLong() + 32L)
            keepEditorAbove = false
            editorBackController.resetInstant()
        }
    }
    val isEditorOnTop = isEditorOpen || keepEditorAbove

    PredictiveBackHandler(enabled = isEditorOpen) { progressFlow ->
        editorBackController.handleBackFlow(progressFlow) {
            editorTarget = null
        }
    }

    val editorProgressState = animateFloatAsState(
        targetValue = if (isEditorOpen) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isEditorOpen) PAGE_ENTER_DURATION_MS else PAGE_EXIT_DURATION_MS,
            easing = if (isEditorOpen) PageEnterEasing else PageExitEasing
        ),
        label = "medEditorSlideProgress"
    )

    // 记忆化回调，确保打开/关闭编辑页第 1 帧底层 MedicationListContent 100% Skip 零重组
    val onAddStable = remember {
        {
            cachedEditorTarget = MedicationEditorTarget.Create
            editorOpenToken++
            editorTarget = MedicationEditorTarget.Create
        }
    }
    val onEditStable = remember {
        { med: Medication ->
            val target = MedicationEditorTarget.Edit(med)
            cachedEditorTarget = target
            editorOpenToken++
            editorTarget = target
        }
    }
    val onDetailStable = remember {
        { med: Medication ->
            cachedDetailMedication = med
            detailMedicationId = med.id
        }
    }
    val onCloseEditorStable = remember { { editorTarget = null } }
    val onReorderPinnedStable = remember(viewModel) { { list: List<String> -> viewModel.updatePinnedCategories(list) } }
    val onPinCategoryStable = remember(viewModel) { { c: String -> viewModel.pinCategory(c) } }
    val onUnpinCategoryStable = remember(viewModel) { { c: String -> viewModel.unpinCategory(c) } }
    val onAddCustomCategoryStable = remember(viewModel) { { c: String -> viewModel.addCustomCategory(c) } }
    val reminderSettings by viewModel.reminderSettings.collectAsStateWithLifecycle()
    val defaultSlotReminderType = remember(reminderSettings) {
        reminderSettings.resolvedDefaultType()
            .takeUnless { it == SlotReminderType.OFF } ?: SlotReminderType.FULL_SCREEN
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. 底层常驻保活配药列表（切页期间仅由 RenderThread 平移已有图层）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(1f)
                .graphicsLayer {
                    val effective = (editorProgressState.value * (1f - editorBackController.progress * 0.72f))
                        .coerceIn(0f, 1f)
                    translationX = -size.width * 0.22f * effective
                }
                .background(PageBg)
        ) {
            MedicationListContent(
                viewModel = viewModel,
                onBack = onBack,
                onAdd = onAddStable,
                onEdit = onEditStable,
                onDetail = onDetailStable
            )
        }

        // 2. 底层柔和压暗遮罩（纯 Draw 阶段读取，0 重组）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2f)
                .drawBehind {
                    val effective = (editorProgressState.value * (1f - editorBackController.progress * 0.72f))
                        .coerceIn(0f, 1f)
                    if (effective > 0.001f) {
                        drawRect(Color.Black.copy(alpha = 0.09f * effective))
                    }
                }
        )

        // 3. 保活预热的「编辑服药方案 / 添加新药品」覆盖页（首次和每次打开均 120fps 秒开）
        if (editorPrewarmed || isEditorOnTop) {
            val isSilentWarming = !isEditorOnTop && !editorGpuReady
            val activeTarget = editorTarget ?: cachedEditorTarget
            val editingMed = (activeTarget as? MedicationEditorTarget.Edit)?.medication
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (isEditorOnTop) 5f else 0f)
                    .graphicsLayer {
                        val slideX = if (isSilentWarming) {
                            0f
                        } else {
                            size.width * (1f - editorProgressState.value)
                        }
                        if (isSilentWarming) {
                            translationX = 0f
                            scaleX = 1f
                            scaleY = 1f
                            clip = false
                            shadowElevation = 0f
                        } else {
                            applyPredictiveBackTransform(
                                progress = editorBackController.progress,
                                swipeEdge = editorBackController.swipeEdge,
                                baseTranslationX = slideX
                            )
                        }
                    }
                    .background(PageBg)
            ) {
                MedicationEditScreen(
                    medication = editingMed,
                    openToken = editorOpenToken,
                    slotConfigs = slotConfigs,
                    defaultReminderType = defaultSlotReminderType,
                    pinnedCategories = pinnedCategories,
                    customCategories = customCategories,
                    onReorderPinnedCategories = onReorderPinnedStable,
                    onPinCategory = onPinCategoryStable,
                    onUnpinCategory = onUnpinCategoryStable,
                    onAddCustomCategory = onAddCustomCategoryStable,
                    onBack = onCloseEditorStable,
                    onSave = { saved, newDraftSlots ->
                        val accepted = viewModel.saveMedication(
                            medication = saved,
                            isEdit = editingMed != null,
                            newDraftSlots = newDraftSlots
                        )
                        if (accepted) {
                            editorTarget = null
                        } else {
                            Toast.makeText(context, "提醒时间重叠，请调整所选时段", Toast.LENGTH_LONG).show()
                        }
                    }
                )
            }
        }

        if (isDetailOpen || keepDetailAbove) {
            val shownMedication = detailMedication ?: cachedDetailMedication
            if (shownMedication != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(4f)
                        .graphicsLayer {
                            applyPredictiveBackTransform(
                                progress = detailBackController.progress,
                                swipeEdge = detailBackController.swipeEdge,
                                baseTranslationX = size.width * (1f - detailProgressState.value)
                            )
                        }
                        .background(PageBg)
                ) {
                    key(shownMedication.id) {
                        MedicationPlanDetailScreen(
                            medication = shownMedication,
                            slotConfigs = slotConfigs,
                            onBack = { detailMedicationId = null }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MedicationListContent(
    viewModel: MedicationViewModel,
    onBack: (() -> Unit)?,
    onAdd: () -> Unit,
    onEdit: (Medication) -> Unit,
    onDetail: (Medication) -> Unit
) {
    val context = LocalContext.current
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val slotConfigs by viewModel.slotConfigs.collectAsStateWithLifecycle()
    val isCustomOrder by viewModel.isCustomMedicationOrder.collectAsStateWithLifecycle()
    var filterTab by remember { mutableStateOf("all") } // all, required, prn, paused
    var searchQuery by remember { mutableStateOf("") }
    var isSearchFocused by remember { mutableStateOf(false) }
    var deleteConfirmMed by remember { mutableStateOf<Medication?>(null) }
    var pauseConfirmMed by remember { mutableStateOf<Medication?>(null) }

    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()

    LaunchedEffect(lazyListState.isScrollInProgress) {
        if (lazyListState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    // 绝对锚点零跳动拖拽排序引擎（Zero-Jump Reorder）：
    // 1. 以卡片在视口坐标系中的绝对目标 Y（desiredItemTop）严格 1:1 跟随手指，
    //    渲染时实时计算 `desiredItemTop - currentItem.offset`，哪怕相邻卡片高度差异极大也 0 像素跳动；
    // 2. 首项换位时锁定 `firstVisibleItemIndex/ScrollOffset`，彻底杜绝 LazyColumn 视口跳滚；
    // 3. 手指停在顶部/底部热区时由 `withFrameMillis` 驱动 120fps 持续平滑自动滚动并联动换位；
    // 4. 松手后通过 `settlingOffsetAnim` 弹性吸附落位，告别生硬瞬移。
    var draggingId by remember { mutableStateOf<String?>(null) }
    var draggingExpectedIndex by remember { mutableIntStateOf(-1) }
    var desiredItemTop by remember { mutableFloatStateOf(0f) }
    var dragItemHeight by remember { mutableIntStateOf(0) }
    var settlingId by remember { mutableStateOf<String?>(null) }
    val settlingOffsetAnim = remember { Animatable(0f) }
    var localAllMeds by remember { mutableStateOf(medications) }

    LaunchedEffect(medications, draggingId) {
        if (draggingId == null) {
            localAllMeds = medications
        }
    }

    val displayedList = remember(localAllMeds, medications, filterTab, searchQuery) {
        val base = if (filterTab == "all") localAllMeds else medications
        val tabFiltered = when (filterTab) {
            "required" -> base.filter { it.enabled && !it.isConditional }
            "prn" -> base.filter { it.enabled && it.isConditional }
            "paused" -> base.filter { !it.enabled }
            else -> base
        }
        if (searchQuery.isBlank()) {
            tabFiltered
        } else {
            tabFiltered.filter { MedicationNameSorter.matchesQuery(it.name, searchQuery) }
        }
    }

    val latestAllMeds by rememberUpdatedState(localAllMeds)
    val canDragReorder = filterTab == "all" && searchQuery.isBlank() && displayedList.size > 1

    fun trySwapIfCrossed(directionHint: Float) {
        val activeId = draggingId ?: return
        val layoutInfo = lazyListState.layoutInfo
        val currentInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeId } ?: return
        // 等待上一帧换位结果在 layoutInfo 提交落定后再检测下一次换位，防止抖动
        if (currentInfo.index != draggingExpectedIndex) return

        val curIdx = currentInfo.index
        val currentList = latestAllMeds
        if (curIdx !in currentList.indices) return

        val itemH = dragItemHeight.takeIf { it > 0 } ?: currentInfo.size
        val draggedCenter = desiredItemTop + itemH * 0.5f

        val targetInfo = when {
            directionHint >= 0f -> {
                layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == curIdx + 1 }
                    ?.takeIf { draggedCenter > it.offset + it.size * 0.50f }
            }
            else -> {
                layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == curIdx - 1 }
                    ?.takeIf { draggedCenter < it.offset + it.size * 0.50f }
            }
        } ?: if (directionHint == 0f) {
            layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == curIdx - 1 }
                ?.takeIf { draggedCenter < it.offset + it.size * 0.50f }
        } else null

        if (targetInfo != null && targetInfo.index in currentList.indices) {
            val targetIdx = targetInfo.index
            val firstIdx = lazyListState.firstVisibleItemIndex
            val firstOff = lazyListState.firstVisibleItemScrollOffset

            val mutable = currentList.toMutableList()
            val moved = mutable.removeAt(curIdx)
            mutable.add(targetIdx, moved)
            localAllMeds = mutable
            draggingExpectedIndex = targetIdx

            // 涉及首项换位时锚定视口位置，避免 LazyColumn 跟随旧首项 key 突然滚动
            if (curIdx == 0 || targetIdx == 0) {
                lazyListState.requestScrollToItem(firstIdx, firstOff)
            }
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // 边缘热区 120fps 持续平滑自动滚动（手指停在视口上下边缘不动也会平稳滚动并持续换位）
    val edgeZonePx = with(density) { 86.dp.toPx() }
    val maxAutoScrollPxPerFrame = with(density) { 10.dp.toPx() }
    LaunchedEffect(draggingId) {
        if (draggingId == null) return@LaunchedEffect
        while (draggingId != null) {
            withFrameMillis { }
            val layoutInfo = lazyListState.layoutInfo
            val contentViewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.beforeContentPadding).toFloat()
            val itemH = dragItemHeight.coerceAtLeast(1).toFloat()
            val draggedTop = desiredItemTop
            val draggedBottom = desiredItemTop + itemH

            val topOvershoot = edgeZonePx - draggedTop
            val bottomOvershoot = draggedBottom - (contentViewportHeight - edgeZonePx)

            val delta = when {
                topOvershoot > 0f && lazyListState.canScrollBackward -> {
                    val ratio = (topOvershoot / edgeZonePx).coerceIn(0f, 1f)
                    -(maxAutoScrollPxPerFrame * (0.25f + 0.75f * ratio * ratio))
                }
                bottomOvershoot > 0f && lazyListState.canScrollForward -> {
                    val ratio = (bottomOvershoot / edgeZonePx).coerceIn(0f, 1f)
                    maxAutoScrollPxPerFrame * (0.25f + 0.75f * ratio * ratio)
                }
                else -> 0f
            }

            if (delta != 0f) {
                lazyListState.scrollBy(delta)
                trySwapIfCrossed(directionHint = delta)
            }
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topBarHeight = statusTop + 56.dp
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val headerTopPadding = with(density) { headerHeightPx.toDp() }
        .takeIf { headerHeightPx > 0 } ?: (topBarHeight + 106.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
    ) {

            if (displayedList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = headerTopPadding, bottom = navBottomPadding),
                    contentAlignment = Alignment.Center
                ) {
                    val trimmedSearch = searchQuery.trim()
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (trimmedSearch.isNotEmpty()) "未找到「$trimmedSearch」相关药品" else "暂无此类药品",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MutedSlate
                        )
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(SoftBlueBg)
                                .clickable {
                                    if (trimmedSearch.isNotEmpty()) {
                                        searchQuery = ""
                                    } else {
                                        focusManager.clearFocus()
                                        onAdd()
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (trimmedSearch.isNotEmpty()) "清空搜索" else "+ 添加一味药",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryBlue
                            )
                        }
                    }
                }
            } else {
                BouncyOverscrollContainer(
                    modifier = Modifier.fillMaxSize(),
                    enabled = draggingId == null
                ) {
                    LazyColumn(
                        state = lazyListState,
                        // 长按拖动排序期间锁定列表自由滚动，避免与拖动位移冲突导致抖动
                        userScrollEnabled = draggingId == null,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (canDragReorder) {
                                    Modifier.pointerInput(lazyListState) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { startOffset ->
                                                val layoutInfo = lazyListState.layoutInfo
                                                val contentY = startOffset.y.toInt() - layoutInfo.beforeContentPadding
                                                val hit = layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                                    contentY in item.offset..(item.offset + item.size)
                                                }
                                                val hitId = hit?.key as? String
                                                if (hitId != null) {
                                                    settlingId = null
                                                    draggingId = hitId
                                                    draggingExpectedIndex = hit.index
                                                    dragItemHeight = hit.size
                                                    desiredItemTop = hit.offset.toFloat()
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                }
                                            },
                                            onDrag = { change, dragAmount ->
                                                if (draggingId == null) return@detectDragGesturesAfterLongPress
                                                change.consume()
                                                val layoutInfo = lazyListState.layoutInfo
                                                val contentH = (layoutInfo.viewportEndOffset - layoutInfo.beforeContentPadding).toFloat()
                                                val minTop = -dragItemHeight * 0.35f
                                                val maxTop = (contentH - dragItemHeight * 0.45f).coerceAtLeast(minTop)
                                                desiredItemTop = (desiredItemTop + dragAmount.y).coerceIn(minTop, maxTop)
                                                if (dragAmount.y != 0f) {
                                                    trySwapIfCrossed(directionHint = dragAmount.y)
                                                }
                                            },
                                            onDragEnd = {
                                                val activeId = draggingId ?: return@detectDragGesturesAfterLongPress
                                                val curItem = lazyListState.layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.key == activeId }
                                                val startOffset = curItem?.let { desiredItemTop - it.offset } ?: 0f
                                                val finalIds = latestAllMeds.map { it.id }

                                                settlingId = activeId
                                                draggingId = null
                                                draggingExpectedIndex = -1
                                                viewModel.reorderMedications(finalIds)

                                                scope.launch {
                                                    settlingOffsetAnim.snapTo(startOffset)
                                                    settlingOffsetAnim.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(
                                                            dampingRatio = 0.78f,
                                                            stiffness = 460f
                                                        )
                                                    )
                                                    if (settlingId == activeId) {
                                                        settlingId = null
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                val activeId = draggingId
                                                draggingId = null
                                                draggingExpectedIndex = -1
                                                if (settlingId == activeId) settlingId = null
                                                localAllMeds = medications
                                            }
                                        )
                                    }
                                } else Modifier
                            ),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = headerTopPadding + 6.dp,
                            bottom = navBottomPadding + 28.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(displayedList, key = { _, med -> med.id }) { _, medication ->
                            val isDragging = draggingId == medication.id
                            val isSettling = settlingId == medication.id
                            val isElevated = isDragging || isSettling
                            // 保留 State<Float> 引用并在 graphicsLayer 阶段读取，拖拽全程零多余重组
                            val liftScaleState = animateFloatAsState(
                                targetValue = if (isDragging) 1.03f else 1f,
                                animationSpec = spring(dampingRatio = 0.76f, stiffness = 460f),
                                label = "dragLiftScale"
                            )
                            MedicationManageCard(
                                medication = medication,
                                slotConfigs = slotConfigs,
                                isDragging = isDragging,
                                modifier = Modifier
                                    .then(
                                        if (!isElevated) {
                                            Modifier.animateItem(
                                                placementSpec = spring(
                                                    dampingRatio = 0.82f,
                                                    stiffness = 440f
                                                )
                                            )
                                        } else Modifier
                                    )
                                    .zIndex(if (isElevated) 10f else 0f)
                                    .graphicsLayer {
                                        translationY = when {
                                            isDragging -> {
                                                val cur = lazyListState.layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.key == medication.id }
                                                if (cur != null) desiredItemTop - cur.offset else 0f
                                            }
                                            isSettling -> settlingOffsetAnim.value
                                            else -> 0f
                                        }
                                        val s = liftScaleState.value
                                        scaleX = s
                                        scaleY = s
                                    },
                                onToggle = {
                                    focusManager.clearFocus()
                                    if (medication.enabled) pauseConfirmMed = medication
                                    else viewModel.toggleEnabled(medication.id)
                                },
                                onEdit = {
                                    focusManager.clearFocus()
                                    onEdit(medication)
                                },
                                onOpen = {
                                    focusManager.clearFocus()
                                    onDetail(medication)
                                },
                                onDelete = {
                                    focusManager.clearFocus()
                                    deleteConfirmMed = medication
                                }
                            )
                        }
                    }
                }
            }

            // 顶部分类过滤 Tab：全局统一亮蓝滑块 + 白字（remember 缓存计数列表避免每次重组重复遍历）
            val filterKeys = remember { listOf("all", "required", "prn", "paused") }
            val filterOptions = remember(medications) {
                var req = 0
                var prn = 0
                var paused = 0
                for (m in medications) {
                    if (!m.enabled) paused++
                    else if (m.isConditional) prn++
                    else req++
                }
                listOf("全部 ${medications.size}", "必吃 $req", "按情况 $prn", "停用 $paused")
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .onSizeChanged { headerHeightPx = it.height }
                    .background(PageBg.copy(alpha = 0.95f))
            ) {
                LightPageTopBar(
                    title = "用药方案",
                    onBack = onBack?.let { cb ->
                        {
                            focusManager.clearFocus()
                            cb()
                        }
                    },
                    containerColor = Color.Transparent
                ) {
                    Row(
                        modifier = Modifier.padding(end = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isCustomOrder && medications.size > 1) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .border(0.8.dp, PrimaryBlue.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                    .bouncyClickable(pressedScale = 0.94f) {
                                        focusManager.clearFocus()
                                        viewModel.resetMedicationOrderToPinyin()
                                        Toast.makeText(context, "已恢复按拼音 A–Z 排序", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 11.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "按 A–Z",
                                    color = PrimaryBlue,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(PrimaryBlue)
                                .bouncyClickable(pressedScale = 0.94f) {
                                    focusManager.clearFocus()
                                    onAdd()
                                }
                                .padding(horizontal = 15.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("添加", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 4.dp)
                        .height(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .border(
                            width = if (isSearchFocused) 1.dp else 0.8.dp,
                            color = if (isSearchFocused) PrimaryBlue.copy(alpha = 0.55f) else AppColors.CardBorder,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = if (isSearchFocused || searchQuery.isNotEmpty()) PrimaryBlue else MutedSlate,
                        modifier = Modifier.size(18.dp)
                    )
                    SmoothBasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { isSearchFocused = it.isFocused },
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            color = InkDark,
                            fontWeight = FontWeight.Medium
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { focusManager.clearFocus() },
                        placeholder = {
                            Text(
                                text = "搜索药品名称或拼音",
                                fontSize = 13.5.sp,
                                color = MutedSlate.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                    if (searchQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE9EEF5))
                                .clickable { searchQuery = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "清空搜索",
                                tint = MutedSlate,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
                SpringSegmentedPillBar(
                    options = filterOptions,
                    selectedIndex = filterKeys.indexOf(filterTab).coerceAtLeast(0),
                    onSelect = { idx ->
                        focusManager.clearFocus()
                        draggingId = null
                        draggingExpectedIndex = -1
                        settlingId = null
                        filterTab = filterKeys[idx]
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    height = 40.dp,
                    fontSize = 12.sp
                )
            }
        }

    pauseConfirmMed?.let { med ->
        AlertDialog(
            onDismissRequest = { pauseConfirmMed = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EdgeToEdgeDialogWindowSetup(lightNavigationBars = false, matchParentLayout = false)
                    Text("停止服用「${med.name}」？", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Text("停用后将不再提醒，可随时重新开启。", fontSize = 14.sp, color = Color(0xFF535F72))
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BorderedActionButton(
                        text = "取消",
                        onClick = { pauseConfirmMed = null },
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                        cornerRadius = 12.dp
                    )
                    PrimaryActionButton(
                        text = "确认停用",
                        onClick = {
                            viewModel.toggleEnabled(med.id)
                            pauseConfirmMed = null
                        },
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                        cornerRadius = 12.dp
                    )
                }
            },
            shape = RoundedCornerShape(22.dp),
            containerColor = DialogGrayBg
        )
    }

    deleteConfirmMed?.let { med ->
        AlertDialog(
            onDismissRequest = { deleteConfirmMed = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EdgeToEdgeDialogWindowSetup(lightNavigationBars = false, matchParentLayout = false)
                    Text("移除药品？", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Text("「${med.name}」", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BorderedActionButton(
                        text = "取消",
                        onClick = { deleteConfirmMed = null },
                        modifier = Modifier.weight(0.75f),
                        height = 44.dp,
                        cornerRadius = 12.dp
                    )
                    PrimaryActionButton(
                        text = "确认移除",
                        onClick = {
                            viewModel.deleteMedication(med.id)
                            deleteConfirmMed = null
                        },
                        modifier = Modifier.weight(1.25f),
                        height = 44.dp,
                        cornerRadius = 12.dp,
                    )
                }
            },
            shape = RoundedCornerShape(22.dp),
            containerColor = DialogGrayBg
        )
    }
}

/**
 * 用药方案卡片：点击卡片查看清单，长按排序；「编辑」按钮直接进入编辑页。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedicationManageCard(
    medication: Medication,
    slotConfigs: List<SlotConfig>,
    isDragging: Boolean = false,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val isPrn = medication.isConditional
    val accentColor = when {
        !medication.enabled -> MutedSlate
        isPrn -> CoralRed
        else -> PrimaryBlue
    }
    val accentSoftBg = when {
        !medication.enabled -> Color(0xFFEAEDF1)
        isPrn -> SoftRedBg
        else -> SoftBlueBg
    }
    val pkgType = medication.packageType.ifEmpty { medication.pillType }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = when {
                    isDragging -> 14.dp
                    medication.enabled -> 4.dp
                    else -> 0.dp
                },
                shape = RoundedCornerShape(20.dp),
                ambientColor = if (isDragging) PrimaryBlue.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.04f),
                spotColor = if (isDragging) PrimaryBlue.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.04f)
            )
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .clickable(onClickLabel = "查看用药清单", onClick = onOpen)
            .then(
                if (isDragging) Modifier.border(1.4.dp, PrimaryBlue.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                else Modifier
            )
            .padding(horizontal = 15.dp, vertical = 13.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val medPkgColor = remember(medication.color, medication.enabled) {
                if (!medication.enabled) MutedSlate
                else runCatching { Color(android.graphics.Color.parseColor(medication.color)) }.getOrDefault(PrimaryBlue)
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(medPkgColor.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                MedicationPackageVisual(
                    name = "",
                    packageType = pkgType,
                    themeColor = medPkgColor,
                    size = 34.dp,
                    showPackageShape = true
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = medication.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = if (medication.enabled) InkDark else MutedSlate,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 25.sp,
                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                )
                if (medication.purpose.isNotBlank()) {
                    Text(
                        text = medication.purpose,
                        fontSize = 12.5.sp,
                        color = MutedSlate,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Switch(
                checked = medication.enabled,
                onCheckedChange = { onToggle() },
                modifier = Modifier.graphicsLayer {
                    scaleX = 0.70f
                    scaleY = 0.70f
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = PrimaryBlue,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Color(0xFFE2E6EC),
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }

        Spacer(Modifier.height(12.dp))
        val scheduledDays = medication.weekdays?.filter { it in 1..7 }?.distinct()?.sorted().orEmpty()
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (scheduledDays.isNotEmpty() && scheduledDays.size < 7) {
                Text(
                    text = "每周" + scheduledDays.joinToString("、") {
                        listOf("一", "二", "三", "四", "五", "六", "日")[it - 1]
                    } + "服用",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MutedSlate,
                    lineHeight = 18.sp
                )
            }
            if (!isPrn) {
                Text(
                    "每日 ${medication.slots.size.coerceAtLeast(1)} 次",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MutedSlate,
                    lineHeight = 18.sp
                )
            }
            Text(
                "每次 ${medication.formattedDosage()}",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = MutedSlate,
                lineHeight = 18.sp
            )
            if (!medication.enabled || isPrn) {
                Text(
                    text = if (medication.enabled) "按需服用" else if (medication.pausedOnDateIso != null) "暂停使用" else "已停用",
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(accentSoftBg)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    lineHeight = 14.sp
                )
            }
        }

        if (medication.slots.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                medication.slots.sortedBy { code ->
                    slotConfigs.find { it.code == code }?.totalMinutes()
                        ?: TimeSlot.entries.find { it.code == code }?.let { it.defaultHour * 60 + it.defaultMinute }
                        ?: Int.MAX_VALUE
                }.forEach { code ->
                    val configuredSlot = slotConfigs.find { it.code == code }
                    val time = configuredSlot?.formattedTime()
                        ?: TimeSlot.entries.find { it.code == code }?.timeDesc
                    Text(
                        text = listOfNotNull(time, SlotConfig.resolveLabel(code, slotConfigs)).joinToString("  "),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFF6F7F9))
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF69717F),
                        lineHeight = 17.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = HairlineColor, thickness = 0.8.dp)
        Spacer(Modifier.height(8.dp))

        // 底部清爽操作行：统一纯净白底轻描边 + 精致图标文案（「编辑」与「移除」同级协调）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .border(0.65.dp, DialogCardBorder, RoundedCornerShape(8.dp))
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "编辑",
                    tint = InkDark,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "编辑",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkDark
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .border(0.65.dp, DialogCardBorder, RoundedCornerShape(8.dp))
                    .clickable(onClick = onDelete)
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "移除",
                    tint = InkDark,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "移除",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkDark
                )
            }
        }
    }
}

/**
 * 独立全屏药品编辑页面：
 * - 顶部「实时联动预览卡」固定悬浮（包装外形、配色、药名、时段、用量、服用方式全实时联动），下方表单从其后穿插滑动
 * - 采用 LazyColumn 懒加载各表单卡，彻底解决打开编辑页的首帧卡顿
 * - 每次用量采用内外严格同心全胶囊圆角（外圆角 21dp / 内圆按钮 16dp）
 * - 移除令人迷惑的“当前阶段正常服用中”开关（仅已停用药品显示停用说明与恢复按钮）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedicationEditScreen(
    medication: Medication?,
    openToken: Int = 0,
    slotConfigs: List<SlotConfig>,
    defaultReminderType: SlotReminderType = SlotReminderType.FULL_SCREEN,
    pinnedCategories: List<String> = DEFAULT_CATEGORIES,
    customCategories: List<String> = emptyList(),
    onReorderPinnedCategories: (List<String>) -> Unit = {},
    onPinCategory: (String) -> Unit = {},
    onUnpinCategory: (String) -> Unit = {},
    onAddCustomCategory: (String) -> Boolean = { true },
    onBack: () -> Unit,
    onSave: (Medication, List<SlotConfig>) -> Unit
) {
    // 覆盖页保活时表单也常驻；每次打开创建新的滚动状态，避免沿用上一次停在「包装外形」的偏移。
    val editScrollState = remember(openToken) { ScrollState(0) }
    val editScope = rememberCoroutineScope()
    var name by remember { mutableStateOf(medication?.name ?: "") }
    var manufacturer by remember { mutableStateOf(medication?.manufacturer.orEmpty()) }
    var purpose by remember { mutableStateOf(medication?.purpose ?: "") }
    var selectedPackageType by remember {
        mutableStateOf(
            medication?.packageType?.ifBlank { medication.pillType }
                ?: PRESET_PACKAGE_TYPES.first().key
        )
    }
    var selectedCategories by remember {
        val fallback = pinnedCategories.firstOrNull() ?: "高血压"
        val initial = medication?.categoryList() ?: listOf(fallback)
        mutableStateOf(initial)
    }
    var selectedWeekdays by remember { mutableStateOf(medication?.weekdays?.toSet()) }
    var showCategoryManager by remember { mutableStateOf(false) }

    var dosageValue by remember {
        val initialDosage = medication?.dosageValue ?: 1f
        mutableStateOf(if (initialDosage % 1 == 0f) initialDosage.toInt().toString() else initialDosage.toString())
    }
    var dosageUnit by remember { mutableStateOf(medication?.dosageUnit ?: "片") }
    // 编辑期间新建的推荐/自定义时段仅暂存在本地草稿中，点击「保存方案」时才真正写入提醒与闹钟
    var draftExtraSlots by remember { mutableStateOf<List<SlotConfig>>(emptyList()) }
    val effectiveSlotConfigs = remember(slotConfigs, draftExtraSlots) {
        (slotConfigs + draftExtraSlots).distinctBy { it.code }.sortedBy { it.totalMinutes() }
    }
    var selectedSlots by remember {
        val validCodes = slotConfigs.map { it.code }.toSet()
        val initial = medication?.slots?.filter { validCodes.contains(it) }.orEmpty()
        mutableStateOf(initial)
    }
    var showAddSlotDialog by remember { mutableStateOf(false) }
    var isConditional by remember { mutableStateOf(medication?.isConditional ?: false) }
    var notes by remember { mutableStateOf(medication?.notes ?: "") }
    var colorHex by remember { mutableStateOf(medication?.color ?: "#1677FF") }
    var enabled by remember { mutableStateOf(medication?.enabled ?: true) }
    var pauseReason by remember { mutableStateOf(medication?.pauseReason ?: "") }

    val context = LocalContext.current

    // 本地草稿解析推荐时段（不直接写入全局闹钟配置；仅点击「保存方案」后才落盘）
    fun applyPresetsToDraft(presets: List<RecommendedSlotPreset>, baseSaved: List<SlotConfig> = slotConfigs) {
        val pool = (baseSaved + draftExtraSlots).distinctBy { it.code }.toMutableList()
        val newDrafts = draftExtraSlots.toMutableList()
        val picked = mutableSetOf<String>()
        val resultCodes = mutableListOf<String>()
        val baseTs = System.currentTimeMillis()
        presets.forEachIndexed { idx, preset ->
            val existing = preset.findOverlappingSlot(pool, picked)
            if (existing != null) {
                resultCodes.add(existing.code)
                picked.add(existing.code)
            } else {
                val created = SlotConfig(
                    code = "slot_${baseTs}_$idx",
                    hour = preset.defaultHour,
                    minute = preset.defaultMinute,
                    reminderEnabled = true,
                    earlyReminderEnabled = true,
                    label = preset.defaultLabel,
                    reminderType = defaultReminderType,
                    earlyReminderMinutes = SlotConfig.DEFAULT_EARLY_REMINDER_MINUTES
                )
                val conflict = created.findReminderConflict(pool, defaultReminderType)
                if (conflict != null) {
                    Toast.makeText(
                        context,
                        "推荐时间 ${created.formattedTime()} 与「${conflict.displayLabel()}」${conflict.formattedTime()} 的提醒重叠，请自定义时间段",
                        Toast.LENGTH_LONG
                    ).show()
                    return
                }
                pool.add(created)
                newDrafts.add(created)
                resultCodes.add(created.code)
                picked.add(created.code)
            }
        }
        draftExtraSlots = newDrafts
        selectedSlots = resultCodes
    }

    // 每次热打开（新建或回显编辑不同药品）时毫秒级原地回填表单并复位滚动，复用已预热的组合树与 GPU 图层
    LaunchedEffect(openToken) {
        if (openToken == 0) return@LaunchedEffect
        name = medication?.name ?: ""
        manufacturer = medication?.manufacturer.orEmpty()
        purpose = medication?.purpose ?: ""
        selectedPackageType = medication?.packageType?.ifBlank { medication.pillType }
            ?: PRESET_PACKAGE_TYPES.first().key
        val fallbackCat = pinnedCategories.firstOrNull() ?: "高血压"
        selectedCategories = medication?.categoryList() ?: listOf(fallbackCat)
        selectedWeekdays = medication?.weekdays?.toSet()
        val d = medication?.dosageValue ?: 1f
        dosageValue = if (d % 1 == 0f) d.toInt().toString() else d.toString()
        dosageUnit = medication?.dosageUnit ?: "片"
        draftExtraSlots = emptyList()
        val validCodes = slotConfigs.map { it.code }.toSet()
        val existingSlots = medication?.slots?.filter { validCodes.contains(it) }.orEmpty()
        if (existingSlots.isNotEmpty()) {
            selectedSlots = existingSlots
        } else {
            // 新建默认选中「一天一次」（仅写入本地草稿，不污染未保存的提醒设置）
            applyPresetsToDraft(listOf(RecommendedSlotPreset.MORNING), baseSaved = slotConfigs)
        }
        isConditional = medication?.isConditional ?: false
        notes = medication?.notes ?: ""
        colorHex = medication?.color ?: "#1677FF"
        enabled = medication?.enabled ?: true
        pauseReason = medication?.pauseReason ?: ""
        showCategoryManager = false
        showAddSlotDialog = false
        editScrollState.scrollTo(0)
    }

    // 展示全部已固定分类（若有已选中的非固定分类，临时补在首位保证可见）
    val flowCategories = remember(pinnedCategories, selectedCategories) {
        val extras = selectedCategories.filter { it.isNotBlank() && !pinnedCategories.contains(it) }
        if (extras.isNotEmpty()) extras + pinnedCategories else pinnedCategories
    }

    val canSave = name.isNotBlank() && selectedSlots.isNotEmpty() && selectedWeekdays?.isEmpty() != true
    val previewBoxColor = remember(colorHex) {
        runCatching { Color(android.graphics.Color.parseColor(colorHex)) }.getOrDefault(PrimaryBlue)
    }
    val parsedDosage = dosageValue.toFloatOrNull() ?: 1f
    val previewDose = remember(parsedDosage, dosageUnit) {
        (if (parsedDosage % 1 == 0f) parsedDosage.toInt().toString() else parsedDosage.toString()) + dosageUnit
    }
    // 顶部固定预览面板按时间排序并采用「名称(时间)」清晰格式，如：早晨(08:00) · 晚上(20:30)
    val previewSlotsLabel = remember(selectedSlots, effectiveSlotConfigs) {
        val byCode = effectiveSlotConfigs.associateBy { it.code }
        selectedSlots
            .mapNotNull { byCode[it] }
            .sortedBy { it.totalMinutes() }
            .joinToString(" · ") { "${it.displayLabel()}(${it.formattedTime()})" }
    }
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topBarHeight = 56.dp
    // 动态测量顶部固定标题栏 + 预览名片实际高度，绝不因时间段折两行而压住下方第一张卡片圆角
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val fixedPreviewTopPadding = if (headerHeightPx > 0) {
        with(density) { headerHeightPx.toDp() }
    } else {
        statusTop + topBarHeight + 112.dp
    }

    PrewarmedSingleOverlayHost(
        isOverlayOpen = showCategoryManager,
        onPredictiveBack = { showCategoryManager = false },
        prewarmDelayMs = 220L,
        baseContent = {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PageBg)
        ) {
            // ── 1. 秩序清晰的三分区处方卡片列表（基本信息 / 服药时间段 / 外观与补充）──
            BouncyOverscrollContainer(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(editScrollState)
                        .imePadding()
                        .padding(
                            start = 18.dp,
                            end = 18.dp,
                            top = fixedPreviewTopPadding + 4.dp,
                            bottom = navBottom + 104.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // ── 分组一：基本信息（药品名称 + 每次用量 + 紧凑单位流 + 服用方式分段条）──
                    formItem(key = "basic") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EditSectionHeader(title = "基本信息")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.White)
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                SoftInputField(
                                    label = "药品名称",
                                    value = name,
                                    placeholder = "如：苯磺酸氨氯地平片",
                                    onValueChange = { name = it }
                                )

                                SoftInputField(
                                    label = "药品厂家（选填）",
                                    value = manufacturer,
                                    placeholder = "如：某某制药有限公司",
                                    onValueChange = { manufacturer = it }
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "每次用量",
                                            fontSize = 13.sp,
                                            color = Color(0xFF475569),
                                            fontWeight = FontWeight.SemiBold
                                        )

                                        // 同心全胶囊步进器：外高 38dp (r=19dp)，内圆钮 30dp (r=15dp)
                                        Row(
                                            modifier = Modifier
                                                .height(38.dp)
                                                .clip(CircleShape)
                                                .background(SoftFieldBg)
                                                .padding(horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.White)
                                                    .clickable {
                                                        val cur = dosageValue.toFloatOrNull() ?: 1f
                                                        val next = if (cur > 1f) cur - 1f else 0.5f
                                                        dosageValue = if (next % 1f == 0f) next.toInt().toString() else next.toString()
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("-", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkDark)
                                            }

                                            SmoothBasicTextField(
                                                value = dosageValue,
                                                onValueChange = { input ->
                                                    val filtered = buildString {
                                                        var hasDot = false
                                                        for (c in input) {
                                                            if (c.isDigit()) append(c)
                                                            else if (c == '.' && !hasDot) {
                                                                append(c)
                                                                hasDot = true
                                                            }
                                                        }
                                                    }
                                                    dosageValue = filtered
                                                },
                                                singleLine = true,
                                                maxLength = 6,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                textStyle = TextStyle(
                                                    fontSize = 15.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = InkDark,
                                                    textAlign = TextAlign.Center,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                cursorBrush = SolidColor(PrimaryBlue),
                                                modifier = Modifier.width(52.dp)
                                            )

                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.White)
                                                    .clickable {
                                                        val cur = dosageValue.toFloatOrNull() ?: 1f
                                                        val next = if (cur < 1f) 1f else cur + 1f
                                                        dosageValue = if (next % 1f == 0f) next.toInt().toString() else next.toString()
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PrimaryBlue)
                                            }
                                        }
                                    }

                                    // 紧凑自适应流式单位胶囊（统一冰蓝细边选中语法，告别占屏 3×3 实心蓝九宫格）
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        PRESET_UNITS.forEach { u ->
                                            val isSelected = dosageUnit == u
                                            Box(
                                                modifier = Modifier
                                                    .height(34.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (isSelected) SoftBlueBg else SoftFieldBg)
                                                    .border(
                                                        width = if (isSelected) 1.dp else 0.dp,
                                                        color = if (isSelected) PrimaryBlue else Color.Transparent,
                                                        shape = RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable { dosageUnit = u }
                                                    .padding(horizontal = 13.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = u,
                                                    fontSize = 13.sp,
                                                    color = if (isSelected) PrimaryBlue else InkDark,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = Color(0xFFF0F2F7), thickness = 0.7.dp)

                                // 同卡内嵌「服药时间段」：与药品名称、每次用量共处基本信息板块
                                MedicationSlotScheduleSection(
                                    slotConfigs = effectiveSlotConfigs,
                                    selectedSlots = selectedSlots,
                                    onApplyPreset = { presets ->
                                        applyPresetsToDraft(presets)
                                    },
                                    onToggleSlot = { slotCode ->
                                        val isChecked = selectedSlots.contains(slotCode)
                                        selectedSlots = if (isChecked) {
                                            selectedSlots - slotCode
                                        } else {
                                            selectedSlots + slotCode
                                        }
                                    },
                                    onOpenCustomSlot = { showAddSlotDialog = true }
                                )
                                HorizontalDivider(color = Color(0xFFF0F2F7), thickness = 0.7.dp)
                                MedicationWeekdaySelector(
                                    selectedWeekdays = selectedWeekdays,
                                    onChange = { selectedWeekdays = it }
                                )
                            }
                        }
                    }

                    // ── 分组三：包装外形（外置标题 + 色标，卡片内仅保留外形网格）──
                    formItem(key = "package_shape") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "包装外形",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MutedSlate
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PRESET_COLORS.forEach { hex ->
                                        val c = remember(hex) { Color(android.graphics.Color.parseColor(hex)) }
                                        val selected = colorHex.equals(hex, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .then(
                                                    if (selected) Modifier.border(1.8.dp, c, CircleShape).padding(2.5.dp)
                                                    else Modifier.padding(1.dp)
                                                )
                                                .clip(CircleShape)
                                                .background(c)
                                                .clickable { colorHex = hex }
                                        )
                                    }
                                }
                            }
                            PackageStyleCard(
                                selectedPackageType = selectedPackageType,
                                previewBoxColor = previewBoxColor,
                                onSelectPackageType = { selectedPackageType = it }
                            )
                        }
                    }

                    // ── 分组四：所属分类（外置标题 +「+ 添加更多」，与服药时间段完全统一）──
                    formItem(key = "category") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EditSectionHeader(
                                title = "所属分类",
                                actionLabel = "+ 添加更多",
                                onAction = { showCategoryManager = true }
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.White)
                                    .padding(14.dp)
                            ) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    flowCategories.forEach { cat ->
                                        val isSelected = selectedCategories.contains(cat)
                                        Box(
                                            modifier = Modifier
                                                .height(35.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isSelected) SoftBlueBg else SoftFieldBg)
                                                .border(
                                                    width = if (isSelected) 1.dp else 0.dp,
                                                    color = if (isSelected) PrimaryBlue else Color.Transparent,
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .clickable {
                                                    selectedCategories = if (isSelected) {
                                                        selectedCategories - cat
                                                    } else {
                                                        (selectedCategories + cat).distinct()
                                                    }
                                                }
                                                .padding(horizontal = 13.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = cat,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) PrimaryBlue else InkDark,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ── 分组五：功效与备忘 ──
                    formItem(key = "detail_meta") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EditSectionHeader(title = "功效与备忘")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.White)
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                SoftInputField(
                                    label = "功效作用",
                                    value = purpose,
                                    placeholder = "如：降血压、保护心脑血管",
                                    singleLine = false,
                                    minHeight = 72.dp,
                                    onValueChange = { purpose = it }
                                )

                                SoftInputField(
                                    label = "服用备忘",
                                    value = notes,
                                    placeholder = "如：早饭后温水整片吞服；血压高于 148 时服用",
                                    singleLine = false,
                                    minHeight = 84.dp,
                                    onValueChange = { notes = it }
                                )

                                if (!enabled) {
                                    HorizontalDivider(color = Color(0xFFF0F2F7), thickness = 0.7.dp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (medication?.pausedOnDateIso != null) "今天暂停使用，明天自动恢复" else "该药品目前处于已停用状态",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MutedSlate
                                        )
                                        Text(
                                            text = "恢复服用",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryBlue,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(SoftBlueBg)
                                                .clickable {
                                                    enabled = true
                                                    pauseReason = ""
                                                }
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                    if (medication?.pausedOnDateIso == null) {
                                        SoftInputField(
                                            label = "停用说明",
                                            value = pauseReason,
                                            placeholder = "如：血压趋稳暂缓服用 / 不适暂停",
                                            singleLine = false,
                                            minHeight = 72.dp,
                                            onValueChange = { pauseReason = it }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ── 分组四：服用方式（页面最下方，勾选式）──
                    formItem(key = "mode") {
                        MedicationModeCard(
                            isConditional = isConditional,
                            onSelectMode = { isConditional = it }
                        )
                    }

                }
            }

            // ── 2. 顶部固定标题栏 + 实时联动预览名片（动态测高防遮挡，绝不压住第一张卡片）──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .zIndex(4f)
                    .onSizeChanged {
                        if (it.height != headerHeightPx) headerHeightPx = it.height
                    }
                    .background(
                        Brush.verticalGradient(
                            0.0f to PageBg,
                            0.88f to PageBg.copy(alpha = 0.97f),
                            1.0f to PageBg.copy(alpha = 0f)
                        )
                    )
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topBarHeight)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = InkDark
                        )
                    }
                    Text(
                        text = if (medication != null) "编辑服药方案" else "添加新药品",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark
                    )
                }

                MedicationLivePreviewCard(
                    name = name,
                    selectedPackageType = selectedPackageType,
                    previewBoxColor = previewBoxColor,
                    isConditional = isConditional,
                    previewSlotsLabel = previewSlotsLabel,
                    timesPerDay = selectedSlots.size,
                    previewDose = previewDose,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 12.dp)
                )
            }

            // ── 3. 底部悬浮保存主按钮（不随软键盘上浮，输入时自然被键盘遮挡、仅上方表单内容抬升）──
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .zIndex(4f)
                    .background(
                        Brush.verticalGradient(
                            listOf(PageBg.copy(alpha = 0f), PageBg.copy(alpha = 0.95f), PageBg)
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                val saveContainer = if (canSave) PrimaryBlue else Color(0xFFD5DCE6)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(25.dp))
                        .background(saveContainer)
                        .then(
                            if (canSave) {
                                Modifier.bouncyClickable(pressedScale = 0.975f) {
                                    val num = dosageValue.toFloatOrNull() ?: 1f
                                    val existing = medication ?: Medication()
                                    val usedDraftSlots = draftExtraSlots.filter { selectedSlots.contains(it.code) }
                                    onSave(
                                        existing.copy(
                                            name = name.trim(),
                                            category = selectedCategories
                                                .map { it.trim() }
                                                .filter { it.isNotEmpty() }
                                                .distinct()
                                                .joinToString("、"),
                                            weekdays = selectedWeekdays?.sorted(),
                                            purpose = purpose.trim(),
                                            manufacturer = manufacturer.trim().ifBlank { null },
                                            packageType = selectedPackageType,
                                            pillType = selectedPackageType,
                                            imagePath = "",
                                            color = colorHex,
                                            dosageValue = num,
                                            dosageUnit = dosageUnit,
                                            dosagePerTime = num,
                                            unit = dosageUnit,
                                            isConditional = isConditional,
                                            notes = notes.trim(),
                                            slots = selectedSlots,
                                            timesPerDay = selectedSlots.size,
                                            enabled = enabled,
                                            pauseReason = if (enabled) "" else pauseReason.trim(),
                                            pausedOnDateIso = if (!enabled && medication?.enabled == false) medication.pausedOnDateIso else null
                                        ),
                                        usedDraftSlots
                                    )
                                }
                            } else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            canSave -> "保存方案"
                            name.isBlank() -> "请先输入药品名称"
                            selectedWeekdays?.isEmpty() == true -> "请至少选择一个服药日"
                            else -> "请先选择服药时间段"
                        },
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (canSave) Color.White else Color(0xFF6B7280)
                    )
                }
            }
        }
        },
        overlayContent = {
            MedicationCategoryScreen(
                pinnedCategories = pinnedCategories,
                customCategories = customCategories,
                onReorderPinned = onReorderPinnedCategories,
                onPinCategory = onPinCategory,
                onUnpinCategory = onUnpinCategory,
                onAddCustomCategory = onAddCustomCategory,
                onBack = { showCategoryManager = false }
            )
        }
    )

    if (showAddSlotDialog) {
        SlotReminderDialog(
            config = null,
            existingSlots = slotConfigs + draftExtraSlots.filter { it.code in selectedSlots },
            defaultReminderType = defaultReminderType,
            onSave = { draft ->
                val created = draft.copy(label = draft.label.take(4))
                draftExtraSlots = (draftExtraSlots + created).distinctBy { it.code }
                selectedSlots = (selectedSlots + created.code).distinct()
            },
            onDismiss = { showAddSlotDialog = false }
        )
    }
}

/** 表单分段占位：整页一次性组合，滚动时只做平移，避免 LazyColumn 滑入新项时的组合/测量卡顿 */
@Composable
private inline fun formItem(key: String, content: @Composable () -> Unit) {
    content()
}

@Composable
private fun EditSectionHeader(
    title: String,
    trailingHint: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MutedSlate
            )
            if (!trailingHint.isNullOrBlank()) {
                Text(
                    text = trailingHint,
                    fontSize = 11.5.sp,
                    color = AppColors.SubtleText
                )
            }
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Text(
                text = actionLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryBlue,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun SoftInputField(
    label: String?,
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    accentColor: Color = PrimaryBlue,
    singleLine: Boolean = true,
    minHeight: Dp = 46.dp,
    onValueChange: (String) -> Unit
) {
    Column(modifier = modifier) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                fontSize = 13.sp,
                color = Color(0xFF475569),
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(7.dp))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .clip(RoundedCornerShape(13.dp))
                .background(SoftFieldBg)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
        ) {
            SmoothBasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else 6,
                textStyle = TextStyle(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkDark,
                    lineHeight = 21.sp
                ),
                cursorBrush = SolidColor(accentColor),
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        text = placeholder,
                        fontSize = 14.sp,
                        color = Color(0xFF94A3B8),
                        lineHeight = 20.sp
                    )
                }
            )
        }
    }
}

/**
 * 顶部清爽实时联动预览名片：
 * - 单一细边克制层次（无重复阴影+粗框叠加）
 * - 专心呈现药名、时间段「名称(时间)」与大号剂量，仅在「按情况」时轻标柔红徽章，不堆砌多余角标
 */
@Composable
private fun MedicationLivePreviewCard(
    name: String,
    selectedPackageType: String,
    previewBoxColor: Color,
    isConditional: Boolean,
    previewSlotsLabel: String,
    timesPerDay: Int,
    previewDose: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(0.6.dp, Color(0xFFE6EAF3), RoundedCornerShape(18.dp))
            .heightIn(min = 92.dp)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(previewBoxColor.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            MedicationPackageVisual(
                name = "",
                packageType = selectedPackageType,
                themeColor = previewBoxColor,
                size = 36.dp,
                showPackageShape = true
            )
        }
        Spacer(Modifier.width(12.dp))
        val cleanTextStyle = remember {
            TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.height(22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = name.ifBlank { "未命名药品" },
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (name.isBlank()) AppColors.SubtleText else InkDark,
                    style = cleanTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isConditional) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(SoftRedBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "按情况",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = CoralRed,
                            style = cleanTextStyle
                        )
                    }
                }
            }
            Text(
                text = previewSlotsLabel.ifBlank { "尚未选择服药时间段" },
                fontSize = 12.sp,
                color = if (previewSlotsLabel.isBlank()) AppColors.SubtleText else MutedSlate,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    lineHeight = 16.5.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        // 固定位置竖向分割线 + 固定 78dp 右侧用量频次区（兼容 2 字单位如「胶囊/毫升」不位移）
        Box(
            modifier = Modifier
                .width(0.8.dp)
                .height(42.dp)
                .background(Color(0xFFEAEEF5))
        )
        Spacer(Modifier.width(10.dp))
        val doseFontSize = if (previewDose.length >= 4) 15.5.sp else 18.sp
        val doseAnnotated = remember(previewDose, doseFontSize) {
            buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        fontSize = doseFontSize,
                        fontWeight = FontWeight.ExtraBold,
                        color = PrimaryBlue
                    )
                ) {
                    append(previewDose)
                }
                withStyle(
                    SpanStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryBlue.copy(alpha = 0.72f)
                    )
                ) {
                    append("/次")
                }
            }
        }
        Column(
            modifier = Modifier.width(78.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = doseAnnotated,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            HorizontalDivider(
                modifier = Modifier.width(64.dp),
                thickness = 0.8.dp,
                color = Color(0xFFE6EAF3)
            )
            Text(
                text = if (timesPerDay > 0) "每天 $timesPerDay 次" else "未设频次",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (timesPerDay > 0) MutedSlate else AppColors.SubtleText,
                style = TextStyle(
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * 独立包装外形与色标选卡：
 * - 遵循「加框区域里不再摆加框小块」，未选中态采用纯净浅灰底零边框，选中态统一为冰蓝底 + 1dp 主蓝细边
 * - 仅依赖外形 key 与主题色，输入文字/改时段时 100% Skip 零重绘 6 个矢量 Canvas
 */
@Composable
private fun PackageStyleCard(
    selectedPackageType: String,
    previewBoxColor: Color,
    onSelectPackageType: (String) -> Unit
) {
    val packageRows = remember { PRESET_PACKAGE_TYPES.chunked(3) }
    val selectedKey = PackageShape.fromKey(selectedPackageType).key
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        packageRows.forEach { rowOpts ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowOpts.forEach { opt ->
                    val isSelected = selectedKey == opt.key
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) SoftBlueBg else SoftFieldBg)
                            .border(
                                width = if (isSelected) 1.dp else 0.dp,
                                color = if (isSelected) PrimaryBlue else Color.Transparent,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectPackageType(opt.key) }
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        MedicationPackageVisual(
                            name = "",
                            packageType = opt.key,
                            themeColor = previewBoxColor,
                            size = 50.dp,
                            showPackageShape = true
                        )
                        Text(
                            text = opt.label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) PrimaryBlue else InkDark,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 基本信息卡片内的「服药时间段」区块：
 * 1. 顶部行：左侧「服药时间段」+ 右侧「+ 自定义时间段」
 * 2. 三个独立白色胶囊（一天一次 / 一天两次 / 一天三次）：
 *    - 新建默认选中「一天一次」；一旦已选时间段超过 3 个（如一天 4/5/6 次），则全部取消选中
 * 3. 单行紧凑横条列表：图标 + 时间 | 名称 + 右侧圆形勾选，选中整行背景变冰蓝（无多余边框）
 */
@Composable
private fun MedicationSlotScheduleSection(
    slotConfigs: List<SlotConfig>,
    selectedSlots: List<String>,
    onApplyPreset: (List<RecommendedSlotPreset>) -> Unit,
    onToggleSlot: (String) -> Unit,
    onOpenCustomSlot: () -> Unit
) {
    val freqOptions = remember {
        listOf(
            "一天一次" to listOf(RecommendedSlotPreset.MORNING),
            "一天两次" to listOf(RecommendedSlotPreset.MORNING, RecommendedSlotPreset.EVENING),
            "一天三次" to listOf(RecommendedSlotPreset.MORNING, RecommendedSlotPreset.NOON, RecommendedSlotPreset.EVENING)
        )
    }

    val selectedSet = remember(selectedSlots) { selectedSlots.toSet() }
    val matchedFreqIndex = remember(slotConfigs, selectedSet) {
        if (selectedSet.isEmpty()) return@remember -1
        freqOptions.indexOfFirst { (_, presets) ->
            if (selectedSet.size != presets.size) return@indexOfFirst false
            val picked = mutableSetOf<String>()
            val resolved = presets.mapNotNull { p ->
                p.findOverlappingSlot(slotConfigs, picked)?.also { picked.add(it.code) }?.code
            }
            resolved.size == presets.size && resolved.toSet() == selectedSet
        }
    }
    // 1~3 个时段对应一天一次/两次/三次；超过 3 个（如一天四五六次）时不选中任何快捷频次胶囊
    val activeFreqIndex = when {
        matchedFreqIndex >= 0 -> matchedFreqIndex
        selectedSet.size in 1..3 -> selectedSet.size - 1
        else -> -1
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "服药时间段",
                fontSize = 13.sp,
                color = Color(0xFF475569),
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "+ 自定义时间段",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = PrimaryBlue,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenCustomSlot)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        // 三个独立白色胶囊（超过 3 个时段时自动不选中）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            freqOptions.forEachIndexed { idx, (label, presets) ->
                val isSelected = idx == activeFreqIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) SoftBlueBg else Color.White)
                        .border(
                            width = if (isSelected) 1.2.dp else 0.8.dp,
                            color = if (isSelected) PrimaryBlue else Color(0xFFDCE3EE),
                            shape = CircleShape
                        )
                        .clickable { onApplyPreset(presets) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) PrimaryBlue else InkDark,
                        maxLines = 1
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (slotConfigs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SoftFieldBg)
                        .clickable(onClick = onOpenCustomSlot)
                        .padding(horizontal = 14.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "点上方频次自动生成，或添加自定义时间段",
                        fontSize = 12.5.sp,
                        color = MutedSlate,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                slotConfigs.forEach { slot ->
                    val isChecked = selectedSet.contains(slot.code)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isChecked) SoftBlueBg else SoftFieldBg)
                            .clickable { onToggleSlot(slot.code) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SlotColorfulSvgIcon(slot = slot, size = 18.dp)
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = slot.formattedTime(),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isChecked) PrimaryBlue else InkDark,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .width(1.dp)
                                .height(12.dp)
                                .background(
                                    if (isChecked) PrimaryBlue.copy(alpha = 0.28f)
                                    else Color(0xFFD0D7E2)
                                )
                        )
                        Text(
                            text = slot.displayLabel(),
                            fontSize = 13.5.sp,
                            fontWeight = if (isChecked) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isChecked) PrimaryBlue else MutedSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        SelectCheckMark(checked = isChecked)
                    }
                }
            }
        }
    }
}

/** 右侧圆形勾选标记：选中为主蓝实心 + 白勾，未选中为浅灰空心环 */
@Composable
private fun SelectCheckMark(checked: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (checked) PrimaryBlue else Color.White)
            .border(1.dp, if (checked) PrimaryBlue else Color(0xFFCBD5E1), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "已选中",
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/**
 * 服用方式（页面最下方）：两个勾选行，右侧圆形勾选，选中整行边框变色
 */
@Composable
private fun MedicationModeCard(
    isConditional: Boolean,
    onSelectMode: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditSectionHeader(title = "服用方式")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                Triple(false, "按时服用", "服药日按设定时间提醒"),
                Triple(true, "按需服用", "按医嘱在需要时服用")
            ).forEach { (mode, title, desc) ->
                val checked = isConditional == mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (checked) SoftBlueBg else SoftFieldBg)
                        .border(
                            width = if (checked) 1.dp else 0.dp,
                            color = if (checked) PrimaryBlue else Color.Transparent,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelectMode(mode) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            fontSize = 14.sp,
                            fontWeight = if (checked) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (checked) PrimaryBlue else InkDark
                        )
                        Text(text = desc, fontSize = 12.sp, color = MutedSlate)
                    }
                    Spacer(Modifier.width(10.dp))
                    SelectCheckMark(checked = checked)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicationWeekdaySelector(
    selectedWeekdays: Set<Int>?,
    onChange: (Set<Int>?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "服药日期",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF475569)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "每天", true to "自定义周期").forEach { (custom, label) ->
                val selected = (selectedWeekdays != null) == custom
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) SoftBlueBg else SoftFieldBg)
                        .clickable { onChange(if (custom) selectedWeekdays ?: emptySet() else null) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) PrimaryBlue else MutedSlate
                    )
                }
            }
        }
        if (selectedWeekdays != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
                    .forEachIndexed { index, label ->
                        val day = index + 1
                        val checked = day in selectedWeekdays
                        Box(
                            modifier = Modifier
                                .width(55.dp)
                                .height(42.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (checked) SoftBlueBg else SoftFieldBg)
                                .clickable {
                                    onChange(if (checked) selectedWeekdays - day else selectedWeekdays + day)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                                color = if (checked) PrimaryBlue else MutedSlate
                            )
                        }
                    }
            }
            Text(
                text = if (selectedWeekdays.isEmpty()) "请选择至少一天" else "只在选中的星期提醒服药",
                fontSize = 12.sp,
                color = if (selectedWeekdays.isEmpty()) CoralRed else MutedSlate
            )
        }
    }
}
