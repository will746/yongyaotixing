package com.imm.yongyaotixing.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.imm.yongyaotixing.data.model.DoseAnswer
import com.imm.yongyaotixing.data.model.TakingProgress
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.ui.components.AnimatedBottomSheetDialog
import com.imm.yongyaotixing.ui.components.BoldCloseButton
import com.imm.yongyaotixing.ui.components.BurstExplosionSvg
import com.imm.yongyaotixing.ui.components.MedicationActionConfirmation
import com.imm.yongyaotixing.ui.components.MedicationConfirmAction
import com.imm.yongyaotixing.ui.components.MedicationPackageVisual
import com.imm.yongyaotixing.ui.components.MedicationTitle
import com.imm.yongyaotixing.ui.components.PrimaryActionButton
import com.imm.yongyaotixing.ui.components.SkippedStampBadge
import com.imm.yongyaotixing.ui.components.SlotColorfulSvgIcon
import com.imm.yongyaotixing.ui.components.TakenStampBadge
import com.imm.yongyaotixing.ui.components.bouncyClickable
import com.imm.yongyaotixing.ui.components.BorderedActionButton
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val GuideBackground = Color(0xFFF5F7FA)
private val GuideInk = Color(0xFF192332)
private val GuideSecondary = Color(0xFF606D7D)

/** 保留首页时间栏，只有关闭按钮或返回键可以手动退出引导。 */
@Composable
fun GuidedTakingDialog(
    titleBarHeight: Dp,
    slot: SlotConfig,
    queue: List<Medication>,
    progress: TakingProgress,
    onAnswer: (Medication, DoseAnswer) -> Unit,
    onRequestUnmark: (Medication) -> Unit,
    onPreview: (Medication) -> Unit,
    onPauseMed: ((Medication) -> Unit)? = null,
    onCheckSkipPrompt: (Medication) -> Unit = {},
    onCompleteAll: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    if (queue.isEmpty()) return

    val (optional, required) = remember(queue) { queue.partition { it.isConditional } }
    val canReview = progress.canReviewOptional(queue)
    var showOptional by remember(slot.code) { mutableStateOf(canReview) }
    val reviewing = canReview && (required.isEmpty() || showOptional)
    var pauseCandidate by remember(slot.code) { mutableStateOf<Medication?>(null) }
    val advanceState = remember(slot.code, reviewing) { mutableStateOf<String?>(null) }

    AnimatedBottomSheetDialog(
        onDismiss = onDismiss,
        lightNavigationBars = true,
        dismissOnOutsideClick = false
    ) { dismissWithAnimation ->
        Surface(
            modifier = Modifier
                .padding(top = titleBarHeight)
                .fillMaxSize()
                // 拦截表层空白点击
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            color = GuideBackground
        ) {
            key(slot.code, reviewing) {
                val reveal = remember { Animatable(0f) }
                LaunchedEffect(Unit) { reveal.animateTo(1f, tween(200)) }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(top = 12.dp, bottom = 10.dp)
                        .graphicsLayer {
                            alpha = reveal.value
                            translationX = (1f - reveal.value) * (if (reviewing) 14.dp else (-14).dp).toPx()
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val close = { dismissWithAnimation(null) }
                    if (reviewing) {
                        OptionalDoseReview(
                            medications = optional,
                            progress = progress,
                            onBack = if (required.isNotEmpty()) ({ showOptional = false }) else null,
                            onClose = close,
                            onPreview = onPreview,
                            onTake = { onAnswer(it, DoseAnswer.TAKEN) },
                            onRequestUnmark = onRequestUnmark,
                            onFinish = onCompleteAll
                        )
                    } else {
                        DosePager(
                            slot = slot,
                            cards = required,
                            progress = progress,
                            onClose = close,
                            onAnswer = onAnswer,
                            onRequestUnmark = onRequestUnmark,
                            onRequestPause = if (onPauseMed == null) null else { med -> pauseCandidate = med },
                            onCheckSkipPrompt = onCheckSkipPrompt,
                            advanceState = advanceState,
                            onStageFinished = {
                                if (canReview) showOptional = true
                                else if (optional.isEmpty()) onCompleteAll(emptySet())
                            }
                        )
                    }
                }
            }
        }
    }
    pauseCandidate?.let { med ->
        MedicationActionConfirmation(
            medication = med,
            slot = slot,
            action = MedicationConfirmAction.PAUSE,
            onCancel = { pauseCandidate = null },
            onConfirm = {
                pauseCandidate = null
                advanceState.value = med.id
                onPauseMed?.invoke(med)
            }
        )
    }
}

@Composable
private fun GuideHeader(
    slot: SlotConfig,
    completedCount: Int,
    total: Int,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp)
                .widthIn(max = 138.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SlotColorfulSvgIcon(slot = slot, size = 22.dp)
            Text(
                text = slot.displayLabel(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 16.5.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = GuideInk
            )
        }

        if (total > 0) {
            val digitPlaceholder = "8".repeat(total.toString().length)
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .defaultMinSize(minWidth = 68.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .border(0.7.dp, Color(0xFFDCE5F2), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 4.5.dp)
                    .semantics { contentDescription = "共 $total 种必吃药，已完成 $completedCount 种" },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.CenterEnd) {
                    Text(
                        text = digitPlaceholder,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        modifier = Modifier
                            .graphicsLayer { alpha = 0f }
                            .clearAndSetSemantics { }
                    )
                    AnimatedContent(
                        targetState = completedCount,
                        transitionSpec = {
                            if (targetState >= initialState) {
                                (slideInVertically(tween(220)) { h -> h } + fadeIn(tween(180)))
                                    .togetherWith(slideOutVertically(tween(180)) { h -> -h } + fadeOut(tween(140)))
                            } else {
                                (slideInVertically(tween(220)) { h -> -h } + fadeIn(tween(180)))
                                    .togetherWith(slideOutVertically(tween(180)) { h -> h } + fadeOut(tween(140)))
                            }
                        },
                        label = "guideCompletedCountRoll"
                    ) { count ->
                        Text(
                            text = count.toString(),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (count == total) Color(0xFF16805D) else AppColors.PrimaryBlue,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
                Text(
                    text = "/$total",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GuideSecondary,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }

        BoldCloseButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(48.dp)
                .semantics { contentDescription = "关闭" },
            size = 38.dp
        )
    }
}

@Composable
private fun ColumnScope.DosePager(
    slot: SlotConfig,
    cards: List<Medication>,
    progress: TakingProgress,
    onClose: () -> Unit,
    onAnswer: (Medication, DoseAnswer) -> Unit,
    onRequestUnmark: (Medication) -> Unit,
    onRequestPause: ((Medication) -> Unit)?,
    onCheckSkipPrompt: (Medication) -> Unit,
    advanceState: MutableState<String?>,
    onStageFinished: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val takenIds = progress.taken
    val skippedIds = progress.skipped
    var advancingId by advanceState
    val pagerState = rememberPagerState(initialPage = progress.nextIndex(cards) ?: 0) { cards.size }
    val currentPage = pagerState.currentPage.coerceIn(0, cards.lastIndex)
    val currentMed = cards[currentPage]
    val isCurrentDone = currentMed.id in takenIds
    val isCurrentSkipped = currentMed.id in skippedIds
    // 在回调里读取最新状态，防止连续点击误操作正在补位的下一张卡。
    fun transitioning() = advancingId != null
    val shortAction = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale < 360f
    val nextIndex = progress.nextPendingAfter(cards, currentMed.id)

    LaunchedEffect(currentMed.id, isCurrentDone, isCurrentSkipped) {
        if (!isCurrentDone && !isCurrentSkipped) onCheckSkipPrompt(currentMed)
    }

    LaunchedEffect(advancingId, cards, progress) {
        val id = advancingId ?: return@LaunchedEffect
        if (id !in takenIds && id !in skippedIds && cards.any { it.id == id }) return@LaunchedEffect
        delay(if (id in takenIds) 460L else 240L)
        val target = progress.nextPendingAfter(cards, id)
        try {
            if (target == null) onStageFinished()
            else pagerState.animateScrollToPage(target, animationSpec = spring(0.78f, 310f))
        } finally {
            advancingId = null
        }
    }

    fun markTaken() {
        if (transitioning() || pagerState.isScrollInProgress) return
        if (!progress.isPending(currentMed)) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        advancingId = currentMed.id
        onAnswer(currentMed, DoseAnswer.TAKEN)
    }

    fun markNotNeeded() {
        if (transitioning() || pagerState.isScrollInProgress) return
        if (!progress.isPending(currentMed)) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        advancingId = currentMed.id
        onAnswer(currentMed, DoseAnswer.NOT_NEEDED)
    }

    val completedCount = remember(cards, takenIds, skippedIds) {
        cards.count { it.id in takenIds || it.id in skippedIds }
    }
    GuideHeader(
        slot = slot,
        completedCount = completedCount,
        total = cards.size,
        onClose = onClose
    )
    Spacer(Modifier.height(8.dp))

    // 2. 胶囊步骤轴全宽贴边滑动，内部预留首尾留白以避免裁切。
    CapsuleStepAxis(
        queue = cards,
        takenIds = takenIds,
        skippedIds = skippedIds,
        currentPage = currentPage,
        pageOffsetProvider = { pagerState.currentPageOffsetFraction },
        onSelectNode = { targetIdx ->
            if (!transitioning() && targetIdx in cards.indices) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    pagerState.animateScrollToPage(
                        page = targetIdx,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f)
                    )
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(12f)
    )

    Spacer(Modifier.height(14.dp))

    // 3. 中部 ViewPager 横向切换（预热相邻页，切换零掉帧）
    HorizontalPager(
        state = pagerState,
        userScrollEnabled = advancingId == null,
        beyondViewportPageCount = 1,
        key = { index -> cards.getOrNull(index)?.id ?: index },
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        contentPadding = PaddingValues(horizontal = 18.dp),
        pageSpacing = 18.dp
    ) { pageIdx ->
        val med = cards[pageIdx]
        CleanVerticalMedPagerCard(
            med = med,
            isDone = med.id in takenIds,
            isSkipped = med.id in skippedIds,
            modifier = Modifier.fillMaxSize()
        )
    }

    if (onRequestPause != null) {
        val pauseLinkAlpha = animateFloatAsState(
            targetValue = if (!isCurrentDone) 1f else 0f,
            animationSpec = tween(180),
            label = "pauseLinkAlpha"
        )
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .graphicsLayer { alpha = pauseLinkAlpha.value }
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isCurrentDone) {
                        if (transitioning() || pagerState.isScrollInProgress) return@clickable
                        onRequestPause(currentMed)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "身体不适？",
                    fontSize = 13.sp,
                    color = GuideSecondary
                )
                Text(
                    text = "停止服用「${currentMed.name}」",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.PrimaryBlue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    } else {
        Spacer(Modifier.height(18.dp))
    }

    // 最后一种必吃药打卡后，有按需药时进入核对清单。
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isCurrentDone && !isCurrentSkipped) {
            BorderedActionButton(
                text = "不需要服", height = 54.dp, cornerRadius = 17.dp, fontSize = 16.sp,
                onClick = ::markNotNeeded,
                modifier = Modifier.weight(if (shortAction) 1f else 0.85f)
            )
            PrimaryActionButton(
                text = "已服用",
                leadingIcon = Icons.Default.Check,
                onClick = ::markTaken,
                modifier = Modifier.weight(1.25f),
                height = 54.dp,
                cornerRadius = 17.dp,
                fontSize = 17.sp
            )
        } else if (isCurrentSkipped) {
            BorderedActionButton(
                text = "恢复待服", height = 54.dp, cornerRadius = 17.dp, fontSize = 16.sp,
                onClick = {
                    if (transitioning() || pagerState.isScrollInProgress) return@BorderedActionButton
                    onAnswer(currentMed, DoseAnswer.PENDING)
                },
                modifier = Modifier.weight(if (shortAction) 1.2f else 1f)
            )
            PrimaryActionButton(
                text = if (nextIndex == null) "完成" else "下一种",
                onClick = {
                    if (transitioning() || pagerState.isScrollInProgress) return@PrimaryActionButton
                    if (nextIndex != null) scope.launch { pagerState.animateScrollToPage(nextIndex) }
                    else onStageFinished()
                },
                modifier = Modifier.weight(1f),
                height = 54.dp,
                cornerRadius = 17.dp,
            )
        } else {
            BorderedActionButton(
                text = "改为未服用", height = 54.dp, cornerRadius = 17.dp, fontSize = 16.sp,
                onClick = {
                    if (transitioning() || pagerState.isScrollInProgress) return@BorderedActionButton
                    onRequestUnmark(currentMed)
                },
                modifier = Modifier.weight(if (shortAction) 1.2f else 1f)
            )
            PrimaryActionButton(
                text = if (nextIndex == null) "完成" else "下一种",
                onClick = {
                    if (transitioning() || pagerState.isScrollInProgress) return@PrimaryActionButton
                    if (nextIndex != null) scope.launch { pagerState.animateScrollToPage(nextIndex) }
                    else onStageFinished()
                },
                modifier = Modifier.weight(1f),
                height = 54.dp,
                cornerRadius = 17.dp,
            )
        }
    }
}

/**
 * 极简横向胶囊步骤轴：仅显示一颗颗药丸节点（第一颗、第二颗……），不堆叠药名；
 * 横向切换时高亮底托跟随移动，勾选完成瞬间播放 SVG 爆炸动效。
 */
@Composable
private fun CapsuleStepAxis(
    queue: List<Medication>,
    takenIds: Set<String>,
    skippedIds: Set<String>,
    currentPage: Int,
    pageOffsetProvider: () -> Float,
    onSelectNode: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val count = queue.size
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val edgePad = 14.dp
    BoxWithConstraints(modifier) {
        // 滚动视图直达屏幕左右边缘；首尾留白放在可滚动区域内部，彻底消除边缘裁切。
        val innerWidth = (maxWidth - edgePad * 2).coerceAtLeast(1.dp)
        val visibleSteps = (innerWidth / 44.dp).toInt().coerceIn(1, minOf(8, count))
        val step = innerWidth / visibleSteps
        val viewport = maxWidth
        val edgePadPx = with(density) { edgePad.toPx() }
        LaunchedEffect(currentPage, step, viewport, edgePad, density) {
            val offset = edgePad + step * (currentPage + 0.5f) - viewport / 2
            scroll.animateScrollTo(with(density) { offset.roundToPx() }.coerceAtLeast(0))
        }
        Row(
            modifier = Modifier.fillMaxWidth()
                .horizontalScroll(scroll)
                .drawBehind {
                    if (count <= 1) return@drawBehind
                    val stepPx = step.roundToPx().toFloat()
                    val start = Offset(edgePadPx + stepPx / 2f, size.height / 2f)
                    val end = Offset(start.x + stepPx * (count - 1), start.y)
                    drawLine(
                        color = Color(0xFFDDE2EC),
                        start = start,
                        end = end,
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
                    )
                    val page = (currentPage + pageOffsetProvider()).coerceIn(0f, (count - 1).toFloat())
                    if (page > 0f) {
                        drawLine(
                            color = AppColors.PrimaryBlue.copy(alpha = 0.55f),
                            start = start,
                            end = Offset(start.x + stepPx * page, start.y),
                            strokeWidth = 2.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
                .padding(horizontal = edgePad),
            verticalAlignment = Alignment.CenterVertically
        ) {
            queue.forEachIndexed { idx, med ->
                key(med.id) {
                    val taken = med.id in takenIds
                    val skipped = !taken && med.id in skippedIds
                    val status = when {
                        taken -> "已服用"
                        skipped -> "不需要服"
                        else -> "待服用"
                    }
                    CapsuleNodeItem(
                        isTaken = taken,
                        isSkipped = skipped,
                        isCurrent = idx == currentPage,
                        onClick = { onSelectNode(idx) },
                        modifier = Modifier.width(step).semantics {
                            selected = idx == currentPage
                            contentDescription = "第${idx + 1}种，${med.name}，$status"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CapsuleNodeItem(
    isTaken: Boolean,
    isSkipped: Boolean = false,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 非当前步骤缩小紧凑展示，聚焦到当前步骤时明显放大并保留浅蓝底圈与蓝边。
    val focusScaleState = animateFloatAsState(
        targetValue = if (isCurrent) 1.12f else 0.76f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "capsuleFocusScale"
    )
    val haloScaleState = animateFloatAsState(
        targetValue = if (isCurrent) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "capsuleHaloScale"
    )
    val checkPop = remember { Animatable(if (isTaken) 1f else 0f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(isTaken) {
        if (!initialized) {
            initialized = true
            checkPop.snapTo(if (isTaken) 1f else 0f)
            return@LaunchedEffect
        }
        if (isTaken) {
            checkPop.snapTo(0.45f)
            checkPop.animateTo(1f, spring(dampingRatio = 0.44f, stiffness = 360f))
        } else {
            checkPop.animateTo(0f, tween(150))
        }
    }

    Box(
        modifier = modifier
            .height(52.dp)
            .bouncyClickable(pressedScale = 0.92f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (haloScaleState.value > 0.02f) {
            Box(
                Modifier
                    .size(44.dp)
                    .graphicsLayer {
                        val hs = haloScaleState.value
                        scaleX = hs
                        scaleY = hs
                        alpha = hs.coerceIn(0f, 1f)
                    }
                    .background(Color(0xFFE1ECFF), CircleShape)
            )
        }
        BurstExplosionSvg(
            trigger = isTaken,
            size = 148.dp,
            modifier = Modifier.zIndex(8f)
        )

        if (isTaken) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .graphicsLayer {
                        val s = checkPop.value.coerceAtLeast(0.85f) * focusScaleState.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(Color(0xFF43B986))
                    .then(
                        if (isCurrent) Modifier.border(1.5.dp, AppColors.PrimaryBlue, CircleShape)
                        else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else if (isSkipped) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .graphicsLayer {
                        val s = focusScaleState.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(Color(0xFFFFF3E0))
                    .border(
                        width = if (isCurrent) 1.5.dp else 0.9.dp,
                        color = if (isCurrent) AppColors.PrimaryBlue else Color(0xFFEA7A18),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(12.dp)
                        .height(2.4.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEA7A18))
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .graphicsLayer {
                        val s = focusScaleState.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(
                        width = if (isCurrent) 1.5.dp else 0.75.dp,
                        color = if (isCurrent) AppColors.PrimaryBlue else Color(0xFFD0D7E4),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                MiniCapsuleSvgGraphic(active = isCurrent, size = 19.dp)
            }
        }
    }
}

@Composable
private fun MiniCapsuleSvgGraphic(
    active: Boolean,
    size: Dp = 18.dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        rotate(degrees = -35f, pivot = Offset(cx, cy)) {
            val pw = w * 0.78f
            val ph = h * 0.42f
            val left = cx - pw / 2f
            val top = cy - ph / 2f
            val r = ph / 2f

            val shellColor = if (active) AppColors.PrimaryBlue else Color(0xFFB4BECE)
            val tailFill = if (active) Color(0xFFE6F0FF) else Color(0xFFF3F5F9)

            drawRoundRect(
                color = tailFill,
                topLeft = Offset(left, top),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(r, r)
            )
            val leftHalf = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = left,
                        top = top,
                        right = cx,
                        bottom = top + ph,
                        topLeftCornerRadius = CornerRadius(r, r),
                        bottomLeftCornerRadius = CornerRadius(r, r)
                    )
                )
            }
            drawPath(leftHalf, color = shellColor)
            drawRoundRect(
                color = shellColor,
                topLeft = Offset(left, top),
                size = Size(pw, ph),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = (w * 0.08f).coerceAtLeast(1.2f))
            )
        }
    }
}

/** 说明与识别区分开。没有备忘的常规药不保留空标题。 */
@Composable
private fun CleanVerticalMedPagerCard(
    med: Medication,
    isDone: Boolean,
    isSkipped: Boolean = false,
    modifier: Modifier = Modifier
) {
    // 保留旧版包装淡出和落印动效，文字独立变淡，方便回看药名与剂量。
    val artworkAlpha = animateFloatAsState(
        targetValue = when {
            isDone -> 0.33f
            isSkipped -> 0.55f
            else -> 1f
        },
        animationSpec = tween(260),
        label = "vpMedAlpha"
    )
    val textAlpha = animateFloatAsState(
        targetValue = when {
            isDone -> 0.84f
            isSkipped -> 0.72f
            else -> 1f
        },
        animationSpec = tween(260),
        label = "vpTextAlpha"
    )
    val cardAlpha = animateFloatAsState(
        targetValue = if (isDone || isSkipped) 0.72f else 1f,
        animationSpec = tween(260),
        label = "vpCardAlpha"
    )
    val themeColor = remember(med.color) {
        runCatching { Color(android.graphics.Color.parseColor(med.color)) }.getOrDefault(AppColors.PrimaryBlue)
    }
    val notes = med.notes.trim()
    val hasInstructions = notes.isNotEmpty()
    val shape = RoundedCornerShape(25.dp)
    BoxWithConstraints(modifier) {
        val compact = maxHeight < 420.dp
        val artworkHeight = if (hasInstructions) {
            (maxHeight * 0.39f).coerceIn(106.dp, 222.dp)
        } else {
            (maxHeight * 0.46f).coerceIn(136.dp, 232.dp)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .shadow(3.dp, shape, ambientColor = Color(0x18253C65), spotColor = Color(0x16253C65))
                .drawBehind {
                    drawRect(if (isDone) Color(0xFFECEEF3).copy(alpha = cardAlpha.value) else Color.White)
                }
                .border(0.75.dp, Color(0xFFE6ECF5), shape)
                .verticalScroll(rememberScrollState())
        ) {
            if (hasInstructions) {
                DoseInstructions(
                    notes = notes,
                    compact = compact,
                    modifier = Modifier.graphicsLayer { alpha = textAlpha.value }
                )
            }

            Spacer(Modifier.weight(1f))
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp)
                        .graphicsLayer { alpha = textAlpha.value },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MedicationPackageVisual(
                        name = med.name,
                        modifier = Modifier.graphicsLayer { alpha = artworkAlpha.value },
                        manufacturer = med.manufacturer,
                        packageType = med.packageType.ifEmpty { med.pillType },
                        themeColor = if (isDone) Color(0xFF94A3B8) else themeColor,
                        size = artworkHeight,
                        largeWidth = 322.dp,
                        largeHeight = artworkHeight,
                        leftAlignBoxName = true
                    )
                    Spacer(Modifier.height(if (compact) 8.dp else 18.dp))
                    MedicationTitle(
                        name = med.name,
                        fontSize = if (compact) 24.sp else 26.sp,
                        color = if (isDone) Color(0xFF435064) else GuideInk,
                        centered = true
                    )
                    Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
                    Text(
                        text = buildAnnotatedString {
                            append("每次\u00A0")
                            val numberStyle = SpanStyle(
                                fontSize = if (compact) 30.sp else 35.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            withStyle(numberStyle) { append(med.formattedDosage().removeSuffix(med.dosageUnit)) }
                            append("\u00A0${med.dosageUnit}")
                        },
                        fontSize = 21.sp,
                        lineHeight = if (compact) 38.sp else 46.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDone) Color(0xFF435064) else Color(0xFF0C65EB),
                        textAlign = TextAlign.Center
                    )
                }
                TakenStampBadge(
                    visible = isDone,
                    label = "已服用",
                    large = true,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 14.dp, end = 18.dp)
                )
                SkippedStampBadge(
                    visible = !isDone && isSkipped,
                    label = "不需要服",
                    large = true,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 14.dp, end = 18.dp)
                )
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun DoseInstructions(
    notes: String,
    compact: Boolean,
    modifier: Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = if (compact) 12.dp else 16.dp)
            .background(Color(0xFFF1F6FC), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = "服药说明",
            tint = Color(0xFF5B7391),
            modifier = Modifier.padding(top = if (compact) 1.dp else 2.dp).size(18.dp)
        )
        Text(
            text = notes,
            modifier = Modifier.weight(1f),
            color = Color(0xFF566A82),
            fontSize = 14.sp,
            lineHeight = if (compact) 20.sp else 22.sp,
            letterSpacing = 0.sp
        )
    }
}
