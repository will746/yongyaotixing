package com.imm.yongyaotixing.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imm.yongyaotixing.R
import com.imm.yongyaotixing.data.model.SlotConfig
import kotlin.math.abs
import kotlin.math.roundToInt

private val PorcelainTrack = Brush.verticalGradient(listOf(Color.White, Color(0xFFFBFCFF)))
private val CompletedTab = Brush.verticalGradient(
    0f to Color(0xFFFFF1CC), 0.52f to Color(0xFFFFFAEA), 1f to Color(0xFFFFFDF5)
)
private val SelectedTab = Brush.linearGradient(
    0f to Color(0xFF3788F8), 0.56f to Color(0xFF196DEC), 1f to Color(0xFF145ACA)
)
private val SunRiseEasing = CubicBezierEasing(0.18f, 1.4f, 0.22f, 1f)

private fun rubberBandProgress(overshoot: Float, limit: Float): Float {
    if (overshoot == 0f) return 0f
    val sign = if (overshoot > 0f) 1f else -1f
    val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
    return sign * limit * pull
}

/** 首页时段胶囊。时段底色和太阳固定在原位，蓝色滑块跟随 Pager。 */
@Composable
fun LiquidGlassSlotTabBar(
    slots: List<SlotConfig>,
    pagerState: PagerState,
    completedSlots: Set<String>,
    onSelectSlot: (Int, SlotConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    if (slots.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val selectSlot by rememberUpdatedState(onSelectSlot)
    var isPressing by remember { mutableStateOf(false) }
    var dragPageFloat by remember { mutableStateOf<Float?>(null) }
    val count = slots.size
    val lastIdx = slots.lastIndex

    val isInteracting by remember(pagerState) {
        derivedStateOf {
            isPressing || dragPageFloat != null || pagerState.isScrollInProgress
        }
    }
    val lensLiftState = animateFloatAsState(
        targetValue = if (isInteracting) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "glassLensLift"
    )

    // 仅在选中索引真正跨过中线变化时重组文字颜色，而非滑动每帧重组
    val activeIdx by remember(pagerState, lastIdx) {
        derivedStateOf {
            val pos = dragPageFloat ?: (pagerState.currentPage + pagerState.currentPageOffsetFraction)
            pos.roundToInt().coerceIn(0, lastIdx)
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val inset = 4.dp
        val showLabels = count < 4
        val minWidth = (if (showLabels) 90.dp else 66.dp) * density.fontScale.coerceAtLeast(1f)
        val width = maxOf(maxWidth, minWidth * count + inset * 2)
        val slotWidth = (width - inset * 2) / count
        val barHeight = with(density) { 32.dp + 22.sp.toDp().coerceAtLeast(22.dp) }
        val scrollable = width > maxWidth
        val trackModifier = if (scrollable) {
            val target = with(density) {
                (inset + slotWidth * (activeIdx + 0.5f) - maxWidth / 2).roundToPx().coerceAtLeast(0)
            }
            val scroll = rememberScrollState(initial = target)
            LaunchedEffect(target, width, maxWidth) { scroll.animateScrollTo(target) }
            Modifier.horizontalScroll(scroll)
        } else Modifier

        // 笑脸占用真实布局空间，避免向上越过轨道的阴影图层时被裁切。
        val sunSpace = 20.dp
        Box(
            modifier = trackModifier
                .width(width)
                .height(sunSpace + barHeight)
                .pointerInput(slots, scrollable, rtl, width) {
                    // 窄屏下整条时段栏可横向滚动，拖动交给外层，点按交给各标签。
                    if (slots.isEmpty() || scrollable) return@pointerInput
                    val barW = size.width.toFloat().coerceAtLeast(1f)
                    val insetPx = inset.toPx()
                    val innerW = (barW - insetPx * 2f).coerceAtLeast(1f)
                    val slotW = innerW / count
                    val touchSlop = viewConfiguration.touchSlop

                    fun xToPage(px: Float): Float {
                        val raw = (px - insetPx) / slotW - 0.5f
                        return when {
                            raw < 0f -> rubberBandProgress(raw, 0.18f)
                            raw > lastIdx -> lastIdx + rubberBandProgress(raw - lastIdx, 0.18f)
                            else -> raw
                        }
                    }

                    fun xToIndex(px: Float): Int =
                        ((px - insetPx) / slotW).toInt().coerceIn(0, lastIdx)

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downX = if (rtl) barW - down.position.x else down.position.x
                        isPressing = true
                        var dragging = false
                        var lastHapticIdx = xToIndex(downX)

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val curX = if (rtl) barW - change.position.x else change.position.x
                            if (!dragging && abs(curX - downX) > touchSlop) {
                                dragging = true
                            }
                            if (dragging) {
                                dragPageFloat = xToPage(curX)
                                val hoverIdx = xToIndex(curX)
                                if (hoverIdx != lastHapticIdx) {
                                    lastHapticIdx = hoverIdx
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            if (change.changedToUp() || !change.pressed) {
                                val finalIdx = if (dragging) {
                                    dragPageFloat?.roundToInt()?.coerceIn(0, lastIdx) ?: xToIndex(curX)
                                } else {
                                    xToIndex(curX)
                                }
                                dragPageFloat = null
                                isPressing = false
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                slots.getOrNull(finalIdx)?.let { selectSlot(finalIdx, it) }
                                break
                            }
                            change.consume()
                        }
                        dragPageFloat = null
                        isPressing = false
                    }
                }
        ) {

            // 只裁切轨道内的背景与滑块，笑脸在独立的前景层绘制。
            Box(
                Modifier.matchParentSize()
                    .padding(top = sunSpace)
                    .shadow(
                        4.dp, CircleShape, clip = false,
                        ambientColor = Color(0x302E4B7D), spotColor = Color(0x40364F75)
                    )
                    .background(PorcelainTrack, CircleShape)
                    .clip(CircleShape)
                    .padding(inset)
            ) {
                Row(Modifier.fillMaxSize()) {
                    slots.forEach { slot ->
                        val fill = if (slot.code in completedSlots) {
                            Modifier.background(CompletedTab, CircleShape)
                                .border(1.dp, Color(0x14DD970B), CircleShape)
                        } else Modifier
                        Spacer(
                            Modifier.weight(1f).fillMaxHeight().padding(horizontal = 1.dp).then(fill)
                        )
                    }
                }
                Box(
                    Modifier
                        .offset {
                            val pos = (dragPageFloat ?: (pagerState.currentPage + pagerState.currentPageOffsetFraction))
                                .coerceIn(-0.18f, lastIdx + 0.18f)
                            IntOffset((slotWidth.toPx() * pos).roundToInt(), 0)
                        }
                        .width(slotWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val move = abs(pagerState.currentPageOffsetFraction).coerceAtMost(0.5f)
                            val stretch = if (dragPageFloat != null) 0.06f else 0f
                            val swell = 1f + 0.035f * lensLiftState.value
                            scaleX = swell * (1f + move * 0.24f + stretch)
                            scaleY = swell * (1f - move * 0.06f - stretch * 0.35f)
                        }
                        .shadow(4.dp, CircleShape, clip = false, spotColor = Color(0x991456C1))
                        .background(SelectedTab, CircleShape)
                        .border(0.7.dp, Color(0x52FFFFFF), CircleShape)
                )
            }

            Row(Modifier.fillMaxSize().padding(horizontal = inset).selectableGroup()) {
                slots.forEachIndexed { idx, slot ->
                    key(slot.code) {
                        val isSelected = activeIdx == idx
                        val isDone = slot.code in completedSlots
                        val action = if (scrollable) {
                            Modifier.selectable(isSelected, role = Role.Tab) { onSelectSlot(idx, slot) }
                        } else {
                            // 常规尺寸由整条胶囊处理手势，额外提供读屏操作。
                            Modifier.semantics(mergeDescendants = true) {
                                role = Role.Tab
                                selected = isSelected
                                onClick {
                                    onSelectSlot(idx, slot)
                                    true
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(action)
                                .semantics {
                                    contentDescription = "${slot.displayLabel()} ${slot.formattedTime()}"
                                    if (isDone) stateDescription = "已完成"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val color = when {
                                isSelected -> Color.White
                                isDone -> Color(0xFF755023)
                                else -> Color(0xFF4E5C70)
                            }
                            Row(
                                modifier = Modifier.align(Alignment.BottomCenter)
                                    .height(barHeight)
                                    .padding(horizontal = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                            ) {
                                Text(
                                    text = slot.formattedTime(),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = color,
                                    maxLines = 1,
                                    style = TextStyle(fontFeatureSettings = "tnum", lineHeight = 22.sp)
                                )
                                if (showLabels) {
                                    Text(
                                        text = slot.displayLabel(),
                                        modifier = Modifier.weight(1f, fill = false),
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = color,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isDone) {
                                SlotCompletionSun(Modifier.align(Alignment.TopCenter))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlotCompletionSun(modifier: Modifier = Modifier) {
    // 只在完成标记进入组合时播放，切换选中项或翻页不会重播。
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        rise.animateTo(1f, tween(durationMillis = 420, easing = SunRiseEasing))
    }
    Image(
        painter = painterResource(R.drawable.ic_slot_sun),
        contentDescription = null,
        modifier = modifier.size(44.dp, 34.dp).graphicsLayer {
            val progress = rise.value
            transformOrigin = TransformOrigin(0.5f, 0.8f)
            alpha = progress.coerceIn(0f, 1f)
            scaleX = 0.8f + 0.2f * progress
            scaleY = scaleX
            translationY = 6.dp.toPx() * (1f - progress)
        }
    )
}

@Composable
internal fun SlotCompletionSmileIcon(size: Dp, modifier: Modifier = Modifier, partial: Boolean = false) {
    Image(
        painter = painterResource(if (partial) R.drawable.ic_slot_sun_partial else R.drawable.ic_slot_sun),
        contentDescription = null,
        modifier = modifier.size(size, size * (34f / 44f))
    )
}
