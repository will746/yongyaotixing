package com.imm.yongyaotixing.ui.medication

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.imm.yongyaotixing.data.repository.LocalStorage
import com.imm.yongyaotixing.ui.components.BouncyOverscrollContainer
import com.imm.yongyaotixing.ui.components.LightPageTopBar
import com.imm.yongyaotixing.ui.components.SmoothBasicTextField
import com.imm.yongyaotixing.ui.components.bouncyClickable
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 独立「用药分类」管理页（频道标签式三区工作台）：
 * - 第一排：添加类别（直接输入自定义疾病/药品分类名并固定到下方）
 * - 第二排：已固定类型（在用药配置页展示的 Flow 标签；拖动区域与纯白背景板边界 100% 对齐，
 *   长按立即呼出「×」移除角标并可直接在 Flow 内 2D 拖动实时换位，编辑态下按住即可直接拖换）
 * - 第三排：待添加类别（完整临床推荐池 + 移出项；点击直接飞入上方已固定 Flow）
 * - 所有标签均为自适应宽度 Flow 排版，长病名完整显示绝不截断。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedicationCategoryScreen(
    pinnedCategories: List<String>,
    customCategories: List<String>,
    onReorderPinned: (List<String>) -> Unit,
    onPinCategory: (String) -> Unit,
    onUnpinCategory: (String) -> Unit,
    onAddCustomCategory: (String) -> Boolean,
    onBack: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current

    var inputText by remember { mutableStateOf("") }
    var inputHint by remember { mutableStateOf<String?>(null) }
    var pinLimitHint by remember { mutableStateOf<String?>(null) }
    var isEditMode by remember { mutableStateOf(false) }

    val minPinned = MedicationViewModel.MIN_PINNED_CATEGORIES
    val maxPinned = MedicationViewModel.MAX_PINNED_CATEGORIES

    // 本地排序态副本：拖拽期间即时驱动 Flow 重排，松手后一次性持久化；仅在外部 pinnedCategories 真正变化时同步
    var localPinned by remember { mutableStateOf(pinnedCategories.take(maxPinned)) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pinnedCategories) {
        if (draggingKey == null) {
            localPinned = pinnedCategories.take(maxPinned)
        }
    }

    // 待添加列表 = 内置推荐池 + 用户历史自定义类别 - 当前已固定列表
    val availableCategories = remember(localPinned, customCategories) {
        val pinnedSet = localPinned.toSet()
        (LocalStorage.ALL_BUILTIN_CATEGORIES + customCategories)
            .distinct()
            .filter { !pinnedSet.contains(it) }
    }

    fun submitNewCategory() {
        val trimmed = inputText.trim()
        if (trimmed.isEmpty()) return
        if (localPinned.contains(trimmed)) {
            inputHint = "「$trimmed」已在已固定列表中"
            return
        }
        if (localPinned.size >= maxPinned) {
            inputHint = "最多固定 $maxPinned 种，请先移除一个"
            return
        }
        val added = onAddCustomCategory(trimmed)
        if (added) {
            localPinned = (localPinned + trimmed).distinct().take(maxPinned)
            inputText = ""
            inputHint = null
            pinLimitHint = null
            focusManager.clearFocus()
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else {
            inputHint = "「$trimmed」已在已固定列表中"
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.PageBg)
    ) {
        BouncyOverscrollContainer(
            modifier = Modifier.fillMaxSize(),
            enabled = draggingKey == null
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                userScrollEnabled = draggingKey == null,
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = statusTop + 64.dp,
                    bottom = navBottom + 36.dp
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // ── 第一排：添加类别 ──
                item(key = "add_category") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitleRow(
                            title = "添加类别",
                            trailingHint = "新增后自动固定"
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.White)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(AppColors.SoftFieldBg)
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    SmoothBasicTextField(
                                        value = inputText,
                                        onValueChange = {
                                            inputText = it.take(16)
                                            if (inputHint != null) inputHint = null
                                        },
                                        singleLine = true,
                                        maxLength = 16,
                                        textStyle = TextStyle(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = AppColors.InkDark
                                        ),
                                        cursorBrush = SolidColor(AppColors.PrimaryBlue),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        onKeyboardAction = { submitNewCategory() },
                                        modifier = Modifier.fillMaxWidth(),
                                        placeholder = {
                                            Text(
                                                text = "输入疾病或用药分类，如：类风湿性关节炎",
                                                fontSize = 13.sp,
                                                color = AppColors.SubtleText,
                                                maxLines = 1
                                            )
                                        }
                                    )
                                }

                                val canAdd = inputText.trim().isNotEmpty()
                                Box(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(
                                            if (canAdd) AppColors.PrimaryBlue else Color.Transparent
                                        )
                                        .then(
                                            if (canAdd) {
                                                Modifier.bouncyClickable(pressedScale = 0.95f) {
                                                    submitNewCategory()
                                                }
                                            } else Modifier
                                        )
                                        .padding(horizontal = if (canAdd) 18.dp else 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "添加",
                                        fontSize = 14.sp,
                                        fontWeight = if (canAdd) FontWeight.Bold else FontWeight.Medium,
                                        color = if (canAdd) Color.White else AppColors.SubtleText
                                    )
                                }
                            }

                            if (!inputHint.isNullOrBlank()) {
                                Text(
                                    text = inputHint!!,
                                    fontSize = 12.sp,
                                    color = AppColors.CoralRed,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }

                // ── 第二排：已固定类型（手势边界与白色背景板 100% 重合，无内边距错位裁切）──
                item(key = "pinned_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitleRow(
                            title = "已固定",
                            countText = "${localPinned.size}/$maxPinned",
                            trailingHint = if (isEditMode) "按住拖动换位" else "长按拖动排序",
                            actionLabel = if (isEditMode) "完成" else if (localPinned.isNotEmpty()) "编辑" else null,
                            onAction = { isEditMode = !isEditMode }
                        )

                        if (localPinned.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.White)
                                    .padding(horizontal = 14.dp, vertical = 16.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(AppColors.SoftFieldBg)
                                        .padding(vertical = 22.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "点击下方类别即可固定到这里",
                                        fontSize = 13.sp,
                                        color = AppColors.MutedSlate
                                    )
                                }
                            }
                        } else {
                            ReorderablePinnedFlowCard(
                                categories = localPinned,
                                isEditMode = isEditMode,
                                canRemove = localPinned.size > minPinned,
                                draggingKey = draggingKey,
                                onDraggingKeyChange = { draggingKey = it },
                                onEnterEditMode = { isEditMode = true },
                                onLocalReorder = { localPinned = it },
                                onCommitReorder = { finalList ->
                                    onReorderPinned(finalList)
                                },
                                onRemoveItem = { cat ->
                                    if (localPinned.size <= minPinned) {
                                        pinLimitHint = "最少保留 $minPinned 种固定分类"
                                        return@ReorderablePinnedFlowCard
                                    }
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    pinLimitHint = null
                                    localPinned = localPinned.filter { it != cat }
                                    onUnpinCategory(cat)
                                }
                            )
                        }

                        if (!pinLimitHint.isNullOrBlank()) {
                            Text(
                                text = pinLimitHint!!,
                                fontSize = 12.sp,
                                color = AppColors.CoralRed,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }
                    }
                }

                // ── 第三排：待添加类别（点击直接跑到上方已固定 Flow）──
                item(key = "available_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val isFull = localPinned.size >= maxPinned
                        SectionTitleRow(
                            title = "待添加",
                            countText = availableCategories.size.toString(),
                            trailingHint = if (isFull) "已达上限 $maxPinned 种" else "点击加入上方"
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.White)
                                .padding(horizontal = 14.dp, vertical = 16.dp)
                                .animateContentSize(
                                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)
                                )
                        ) {
                            if (availableCategories.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "全部类别均已固定",
                                        fontSize = 13.sp,
                                        color = AppColors.SubtleText
                                    )
                                }
                            } else {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    availableCategories.forEach { cat ->
                                        key(cat) {
                                            Row(
                                                modifier = Modifier
                                                    .height(38.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(
                                                        if (isFull) Color(0xFFF3F5F9) else Color(0xFFEEF3FA)
                                                    )
                                                    .border(
                                                        width = 0.9.dp,
                                                        color = if (isFull) Color(0xFFE2E8F0) else Color(0xFFC8D7EE),
                                                        shape = RoundedCornerShape(12.dp)
                                                    )
                                                    .bouncyClickable(pressedScale = 0.95f) {
                                                        if (localPinned.size >= maxPinned) {
                                                            pinLimitHint = "最多固定 $maxPinned 种分类，请先移除一个"
                                                            return@bouncyClickable
                                                        }
                                                        pinLimitHint = null
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        localPinned = (localPinned + cat).distinct()
                                                        onPinCategory(cat)
                                                    }
                                                    .padding(start = 10.dp, end = 13.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = null,
                                                    tint = if (isFull) AppColors.SubtleText else AppColors.PrimaryBlue,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = cat,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isFull) AppColors.MutedSlate else AppColors.InkDark,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        LightPageTopBar(
            title = "添加用药类别",
            onBack = onBack,
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            AnimatedVisibility(
                visible = isEditMode,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.92f),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f)
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(AppColors.PrimaryBlue)
                        .bouncyClickable(pressedScale = 0.94f) {
                            isEditMode = false
                        }
                        .padding(horizontal = 15.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "完成",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitleRow(
    title: String,
    countText: String? = null,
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
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.InkDark
            )
            if (!countText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xFFE9EDF5))
                        .padding(horizontal = 6.5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = countText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.MutedSlate,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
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
                color = AppColors.PrimaryBlue,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * 2D 零跳动 Flow 拖拽排序白卡（绝对坐标平滑弹簧引擎）：
 * - 每个标签在 Layout 中统一置于 (0, 0)，由各自的绝对坐标 Animatable(x, y) 驱动 graphicsLayer 平移
 * - 拖动悬停换位时，取消旧任务并从当前视觉位置沿直线平滑滑向新槽位，零跳帧、零跑偏、零过冲
 * - 起拖仅震动一次，松手先将动画锚点对齐松手位置再平滑落入最终槽位并持久化
 */
@Composable
private fun ReorderablePinnedFlowCard(
    categories: List<String>,
    isEditMode: Boolean,
    canRemove: Boolean,
    draggingKey: String?,
    onDraggingKeyChange: (String?) -> Unit,
    onEnterEditMode: () -> Unit,
    onLocalReorder: (List<String>) -> Unit,
    onCommitReorder: (List<String>) -> Unit,
    onRemoveItem: (String) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val slotRects = remember { LinkedHashMap<String, Rect>() }
    val itemPosAnims = remember { HashMap<String, Animatable<Offset, AnimationVector2D>>() }
    val itemAnimJobs = remember { HashMap<String, Job>() }
    val initializedKeys = remember { HashSet<String>() }

    var desiredCenter by remember { mutableStateOf(Offset.Zero) }

    val latestCategories by rememberUpdatedState(categories)
    val latestIsEditMode by rememberUpdatedState(isEditMode)
    val latestCanRemove by rememberUpdatedState(canRemove)
    val latestOnRemoveItem by rememberUpdatedState(onRemoveItem)
    val latestOnLocalReorder by rememberUpdatedState(onLocalReorder)
    val latestOnCommitReorder by rememberUpdatedState(onCommitReorder)

    val padHPx = with(density) { 14.dp.roundToPx() }
    val padVPx = with(density) { 16.dp.roundToPx() }
    val hGapPx = with(density) { 9.dp.roundToPx() }
    val vGapPx = with(density) { 10.dp.roundToPx() }
    val halfGapX = hGapPx * 0.55f
    val halfGapY = vGapPx * 0.55f
    val badgeSizePx = with(density) { 24.dp.toPx() }
    val cardInsetPx = with(density) { 10.dp.toPx() }
    val swapHysteresisPx = with(density) { 20.dp.toPx() }

    LaunchedEffect(categories) {
        val valid = categories.toSet()
        slotRects.keys.toList().forEach { k -> if (!valid.contains(k)) slotRects.remove(k) }
        initializedKeys.toList().forEach { k -> if (!valid.contains(k)) initializedKeys.remove(k) }
        itemAnimJobs.keys.toList().forEach { k ->
            if (!valid.contains(k)) {
                itemAnimJobs.remove(k)?.cancel()
            }
        }
        itemPosAnims.keys.toList().forEach { k -> if (!valid.contains(k)) itemPosAnims.remove(k) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position

                    // 1. 编辑态优先检测是否点中右上角「×」移除热区
                    if (latestIsEditMode && latestCanRemove) {
                        val hitRemoveKey = latestCategories.firstOrNull { key ->
                            val r = slotRects[key] ?: return@firstOrNull false
                            downPos.x in (r.right - badgeSizePx - 6f)..(r.right + 8f) &&
                                downPos.y in (r.top - 8f)..(r.top + badgeSizePx + 6f)
                        }
                        if (hitRemoveKey != null) {
                            down.consume()
                            var releasedInside = false
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Main)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                ch.consume()
                                if (ch.changedToUp() || !ch.pressed) {
                                    releasedInside = (ch.position - downPos).getDistance() < touchSlop * 2f
                                    break
                                }
                            }
                            if (releasedInside) {
                                latestOnRemoveItem(hitRemoveKey)
                            }
                            return@awaitEachGesture
                        }
                    }

                    // 2. 检测命中的标签本体
                    val targetKey = latestCategories.firstOrNull { key ->
                        val rect = slotRects[key] ?: return@firstOrNull false
                        downPos.x in (rect.left - 4f)..(rect.right + 4f) &&
                            downPos.y in (rect.top - 4f)..(rect.bottom + 4f)
                    } ?: return@awaitEachGesture

                    val initialRect = slotRects[targetKey] ?: return@awaitEachGesture

                    var isDraggingNow = false
                    var movedBeyondSlop = false
                    val pressStartMs = System.currentTimeMillis()
                    val longPressMs = 220L

                    // 3. 等待抬起 / 长按起拖 / 编辑态下滑动即刻起拖
                    while (true) {
                        val elapsed = System.currentTimeMillis() - pressStartMs
                        val remaining = (longPressMs - elapsed).coerceAtLeast(1L)

                        val ev = if (!latestIsEditMode && !movedBeyondSlop) {
                            withTimeoutOrNull(remaining) {
                                awaitPointerEvent(PointerEventPass.Main)
                            }
                        } else {
                            awaitPointerEvent(PointerEventPass.Main)
                        }

                        if (ev == null) {
                            isDraggingNow = true
                            break
                        }

                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        val dist = (ch.position - downPos).getDistance()

                        if (ch.changedToUp() || !ch.pressed) {
                            if (!movedBeyondSlop && !latestIsEditMode) {
                                ch.consume()
                            }
                            return@awaitEachGesture
                        }

                        if (dist > touchSlop) {
                            movedBeyondSlop = true
                            if (latestIsEditMode) {
                                ch.consume()
                                isDraggingNow = true
                                break
                            } else {
                                return@awaitEachGesture
                            }
                        }
                    }

                    if (!isDraggingNow) return@awaitEachGesture

                    // 4. 正式进入 2D 跟手拖拽阶段（仅起拖震动一次；绝对坐标弹簧平滑让位）
                    var workingList = latestCategories.toList()
                    var lastSwappedKey: String? = null
                    var lastSwapCenter = Offset.Zero
                    var lastSwapMs = 0L

                    itemAnimJobs.remove(targetKey)?.cancel()
                    desiredCenter = initialRect.center
                    onDraggingKeyChange(targetKey)
                    onEnterEditMode()
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)

                    var canceled = false
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Main)
                        val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (ch == null) {
                            canceled = true
                            break
                        }
                        if (ch.changedToUp() || !ch.pressed) {
                            ch.consume()
                            break
                        }

                        val curPos = ch.position
                        ch.consume()

                        val halfW = initialRect.width * 0.5f
                        val halfH = initialRect.height * 0.5f
                        val minX = (halfW + cardInsetPx).coerceAtMost(size.width * 0.5f)
                        val maxX = (size.width - halfW - cardInsetPx).coerceAtLeast(minX)
                        val minY = (halfH + cardInsetPx).coerceAtMost(size.height * 0.5f)
                        val maxY = (size.height - halfH - cardInsetPx).coerceAtLeast(minY)
                        desiredCenter = Offset(
                            x = (initialRect.center.x + (curPos.x - downPos.x)).coerceIn(minX, maxX),
                            y = (initialRect.center.y + (curPos.y - downPos.y)).coerceIn(minY, maxY)
                        )

                        if (lastSwappedKey != null && (desiredCenter - lastSwapCenter).getDistance() >= swapHysteresisPx) {
                            lastSwappedKey = null
                        }

                        val nowMs = System.currentTimeMillis()
                        if (nowMs - lastSwapMs >= 80L) {
                            val curIdx = workingList.indexOf(targetKey)
                            if (curIdx >= 0) {
                                val probe = desiredCenter
                                val candidateKey = workingList
                                    .asSequence()
                                    .filter { k -> k != targetKey && k != lastSwappedKey }
                                    .mapNotNull { k -> slotRects[k]?.let { k to it } }
                                    .filter { (_, r) ->
                                        probe.x in (r.left - halfGapX)..(r.right + halfGapX) &&
                                            probe.y in (r.top - halfGapY)..(r.bottom + halfGapY)
                                    }
                                    .minByOrNull { (_, r) -> (r.center - probe).getDistance() }
                                    ?.first

                                if (candidateKey != null) {
                                    val targetIdx = workingList.indexOf(candidateKey)
                                    if (targetIdx >= 0 && targetIdx != curIdx) {
                                        val mutable = workingList.toMutableList()
                                        val moved = mutable.removeAt(curIdx)
                                        mutable.add(targetIdx, moved)
                                        workingList = mutable
                                        lastSwappedKey = candidateKey
                                        lastSwapCenter = desiredCenter
                                        lastSwapMs = nowMs
                                        latestOnLocalReorder(workingList)
                                    }
                                }
                            }
                        }
                    }

                    // 5. 松手先同步锚点到松手视觉坐标，持久化新顺序，再丝滑落入最终槽位
                    val curRect = slotRects[targetKey]
                    if (!canceled) {
                        latestOnCommitReorder(workingList)
                    }
                    if (curRect != null) {
                        val releaseTopLeft = Offset(
                            x = desiredCenter.x - curRect.width * 0.5f,
                            y = desiredCenter.y - curRect.height * 0.5f
                        )
                        val anim = itemPosAnims.getOrPut(targetKey) {
                            Animatable(releaseTopLeft, Offset.VectorConverter)
                        }
                        itemAnimJobs.remove(targetKey)?.cancel()
                        scope.launch {
                            anim.snapTo(releaseTopLeft)
                            onDraggingKeyChange(null)
                            val dest = slotRects[targetKey]?.topLeft ?: curRect.topLeft
                            anim.animateTo(
                                targetValue = dest,
                                animationSpec = spring(dampingRatio = 0.88f, stiffness = 480f)
                            )
                        }
                    } else {
                        onDraggingKeyChange(null)
                    }
                }
            }
    ) {
        Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                categories.forEach { cat ->
                    key(cat) {
                        val isDragging = draggingKey == cat
                        val posAnim = remember(cat) {
                            itemPosAnims.getOrPut(cat) {
                                val initial = slotRects[cat]?.topLeft ?: Offset.Zero
                                Animatable(initial, Offset.VectorConverter)
                            }
                        }

                        val liftScaleState = animateFloatAsState(
                            targetValue = if (isDragging) 1.07f else 1f,
                            animationSpec = spring(dampingRatio = 0.80f, stiffness = 480f),
                            label = "catDragLift"
                        )

                        Box(
                            modifier = Modifier
                                .zIndex(if (isDragging) 10f else 0f)
                                .graphicsLayer {
                                    if (isDragging) {
                                        val r = slotRects[cat]
                                        val halfW = (r?.width ?: size.width) * 0.5f
                                        val halfH = (r?.height ?: size.height) * 0.5f
                                        translationX = desiredCenter.x - halfW
                                        translationY = desiredCenter.y - halfH
                                    } else {
                                        val p = posAnim.value
                                        translationX = p.x
                                        translationY = p.y
                                    }
                                    val s = liftScaleState.value
                                    scaleX = s
                                    scaleY = s
                                    shadowElevation = if (isDragging) 14.dp.toPx() else 0f
                                    shape = RoundedCornerShape(12.dp)
                                    clip = false
                                }
                        ) {
                            val bgColor = when {
                                isDragging -> Color.White
                                else -> AppColors.SoftFieldBg
                            }
                            val borderColor = when {
                                isDragging -> AppColors.PrimaryBlue
                                isEditMode -> Color(0xFFD6DFEE)
                                else -> Color.Transparent
                            }
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp, end = 4.dp)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bgColor)
                                    .border(
                                        width = if (borderColor != Color.Transparent) 1.dp else 0.dp,
                                        color = borderColor,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = cat,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppColors.InkDark,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            // 编辑态浮现的精致「×」移除角标（仅在超过最少固定数时显示）
                            androidx.compose.animation.AnimatedVisibility(
                                visible = isEditMode && canRemove && !isDragging,
                                enter = scaleIn(
                                    initialScale = 0.4f,
                                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f)
                                ) + fadeIn(tween(120)),
                                exit = scaleOut(targetScale = 0.4f, animationSpec = tween(100)) + fadeOut(tween(100)),
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Box(
                                    modifier = Modifier.size(22.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(17.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF64748B))
                                            .border(1.2.dp, Color.White, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Canvas(modifier = Modifier.size(7.dp)) {
                                            val stroke = 1.6.dp.toPx()
                                            drawLine(
                                                color = Color.White,
                                                start = Offset(0f, 0f),
                                                end = Offset(size.width, size.height),
                                                strokeWidth = stroke,
                                                cap = StrokeCap.Round
                                            )
                                            drawLine(
                                                color = Color.White,
                                                start = Offset(size.width, 0f),
                                                end = Offset(0f, size.height),
                                                strokeWidth = stroke,
                                                cap = StrokeCap.Round
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { measurables, constraints ->
            val maxW = constraints.maxWidth
            val contentMaxX = (maxW - padHPx).coerceAtLeast(padHPx)
            val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val placeables = measurables.map { it.measure(childConstraints) }

            var x = padHPx
            var y = padVPx
            var rowH = 0

            placeables.forEachIndexed { i, p ->
                if (x > padHPx && x + p.width > contentMaxX) {
                    x = padHPx
                    y += rowH + vGapPx
                    rowH = 0
                }

                val cat = categories.getOrNull(i)
                if (cat != null) {
                    val newPos = Offset(x.toFloat(), y.toFloat())
                    slotRects[cat] = Rect(newPos.x, newPos.y, newPos.x + p.width, newPos.y + p.height)

                    val anim = itemPosAnims.getOrPut(cat) { Animatable(newPos, Offset.VectorConverter) }
                    if (!initializedKeys.contains(cat)) {
                        initializedKeys.add(cat)
                        if (anim.value != newPos) {
                            itemAnimJobs.remove(cat)?.cancel()
                            itemAnimJobs[cat] = scope.launch { anim.snapTo(newPos) }
                        }
                    } else if (cat != draggingKey && anim.targetValue != newPos) {
                        itemAnimJobs.remove(cat)?.cancel()
                        itemAnimJobs[cat] = scope.launch {
                            anim.animateTo(
                                targetValue = newPos,
                                animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f)
                            )
                        }
                    }
                }

                x += p.width + hGapPx
                if (p.height > rowH) rowH = p.height
            }

            val totalHeight = (y + rowH + padVPx).coerceAtLeast(padVPx * 2)
            layout(maxW, totalHeight) {
                // 所有子项统一置于 (0, 0)，由绝对坐标 Animatable 在 graphicsLayer 中零抖动平滑平移
                placeables.forEach { p ->
                    p.placeRelative(0, 0)
                }
            }
        }
    }
}
