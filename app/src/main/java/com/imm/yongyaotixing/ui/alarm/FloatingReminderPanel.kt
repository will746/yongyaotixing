package com.imm.yongyaotixing.ui.alarm

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imm.yongyaotixing.alarm.ReminderPlan
import com.imm.yongyaotixing.alarm.countdownText
import com.imm.yongyaotixing.ui.components.BorderedActionButton
import com.imm.yongyaotixing.ui.components.PrimaryActionButton
import com.imm.yongyaotixing.ui.components.bouncyClickable
import com.imm.yongyaotixing.ui.theme.AppColors

private val IslandSecondary = Color(0xFF556B86)
private val IslandCardGradient = listOf(Color(0xFFEAF4FF), Color(0xFFF9FCFF), Color.White)
private val IslandBorder = Color(0xFFD6E6FF)
private val IslandTagBg = Color(0xFFE5F0FF)

/**
 * 蓝白配色「岛式展开卡片」（方案 A · 左侧紧贴一体型）：
 * - 左上角蓝色倒计时环紧邻大号蓝色等宽倒计时 + 轻胶囊标签 + 计划时间副标题；
 * - 去掉横条进度条，底部恢复左「收起」/ 右「去吃药」双胶囊操作栏；
 * - 内部整块内容同步中心缩放渐显，彻底消除展开时「按钮早于视图出现」的错位。
 */
@Composable
internal fun FloatingReminderPanel(
    plan: ReminderPlan,
    seconds: Int?,
    expanded: Boolean,
    pillBounds: () -> Rect,
    onPillAlpha: (Float) -> Unit,
    onAction: () -> Unit,
    onCollapse: () -> Unit,
    onClose: (() -> Unit)?,
    onHidden: () -> Unit
) {
    val density = LocalDensity.current
    val window = LocalView.current
    val progress = remember { Animatable(0f) }
    var origin by remember { mutableStateOf<Rect?>(null) }
    val swipeThresholdPx = with(density) { 28.dp.toPx() }

    LaunchedEffect(expanded) {
        val motion = if (expanded) {
            spring<Float>(dampingRatio = 0.78f, stiffness = 420f)
        } else {
            spring<Float>(dampingRatio = 0.92f, stiffness = 500f)
        }
        progress.animateTo(if (expanded) 1f else 0f, motion) {
            onPillAlpha((1f - value * 5f).coerceIn(0f, 1f))
        }
        if (!expanded) {
            onPillAlpha(1f)
            onHidden()
        }
    }

    // 过渡稳定后再响应点击与手势，避免动画中误触。
    fun whenVisible(action: () -> Unit) {
        if (expanded && progress.value >= 0.75f) action()
    }

    val remainingFraction = seconds?.let {
        (it * 1000f / plan.leadMillis.coerceAtLeast(1L)).coerceIn(0f, 1f)
    }
    val timeLabel = plan.slot.formattedTime()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Color(0xFF13243D), alpha = 0.30f * progress.value.coerceIn(0f, 1f))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                whenVisible(onCollapse)
            }
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .padding(top = 12.dp, start = 14.dp, end = 14.dp)
                .widthIn(max = 384.dp)
                .fillMaxWidth()
                .onGloballyPositioned { card ->
                    val location = IntArray(2)
                    window.getLocationOnScreen(location)
                    val offset = card.positionInWindow()
                    origin = pillBounds().translate(-offset.x - location[0], -offset.y - location[1])
                }
                .pointerInput(Unit) {
                    var totalDragY = 0f
                    var collapsedInDrag = false
                    detectVerticalDragGestures(
                        onDragStart = {
                            totalDragY = 0f
                            collapsedInDrag = false
                        },
                        onVerticalDrag = { _, dragAmount ->
                            totalDragY += dragAmount
                            if (!collapsedInDrag && totalDragY <= -swipeThresholdPx) {
                                collapsedInDrag = true
                                whenVisible(onCollapse)
                            }
                        }
                    )
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { /* 阻止点击卡片内部穿透到遮罩层 */ }
                .drawWithCache {
                    val cardBrush = Brush.verticalGradient(IslandCardGradient)
                    val cornerTarget = 28.dp.toPx()
                    val strokeWidth = 1.dp.toPx()
                    val padLeftPx = PillShadowPadStart.toPx()
                    val padTopPx = PillShadowPadTop.toPx()
                    val padRightPx = PillShadowPadEnd.toPx()
                    val padBottomPx = PillShadowPadBottom.toPx()
                    onDrawWithContent {
                        val p = progress.value
                        val clampedP = p.coerceIn(0f, 1f)
                        val from = origin?.let { raw ->
                            val left = raw.left + padLeftPx
                            val top = raw.top + padTopPx
                            val right = (raw.right - padRightPx).coerceAtLeast(left + 1f)
                            val bottom = (raw.bottom - padBottomPx).coerceAtLeast(top + 1f)
                            Rect(left, top, right, bottom)
                        }
                        if (from == null) {
                            val fallbackPath = Path().apply {
                                addRoundRect(
                                    RoundRect(Rect(0f, 0f, size.width, size.height), CornerRadius(cornerTarget))
                                )
                            }
                            drawPath(fallbackPath, cardBrush)
                            clipPath(fallbackPath) {
                                this@onDrawWithContent.drawContent()
                            }
                            drawPath(fallbackPath, IslandBorder, style = Stroke(width = strokeWidth))
                        } else {
                            val endRect = Rect(0f, 0f, size.width, size.height)
                            val bounds = Rect(
                                left = lerpScalar(from.left, endRect.left, p),
                                top = lerpScalar(from.top, endRect.top, p),
                                right = lerpScalar(from.right, endRect.right, p),
                                bottom = lerpScalar(from.bottom, endRect.bottom, p)
                            )
                            val radius = lerpScalar(from.height / 2f, cornerTarget, clampedP).coerceAtLeast(0f)
                            val path = Path().apply {
                                addRoundRect(RoundRect(bounds, CornerRadius(radius)))
                            }
                            if (clampedP < 1f) {
                                drawPath(path, AppColors.PrimaryAction)
                            }
                            drawPath(path, cardBrush, alpha = clampedP)
                            clipPath(path) {
                                this@onDrawWithContent.drawContent()
                            }
                            drawPath(
                                path = path,
                                color = IslandBorder,
                                alpha = clampedP,
                                style = Stroke(width = strokeWidth)
                            )
                        }
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val clampedP = progress.value.coerceIn(0f, 1f)
                        val startCenter = origin?.center
                        if (startCenter != null) {
                            translationX = (startCenter.x - size.width / 2f) * (1f - clampedP) * 0.28f
                            translationY = (startCenter.y - size.height / 2f) * (1f - clampedP) * 0.28f
                        }
                        val s = 0.86f + 0.14f * clampedP
                        scaleX = s
                        scaleY = s
                        alpha = ((clampedP - 0.25f) / 0.55f).coerceIn(0f, 1f)
                    }
                    .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    CapsuleArt(
                        diameter = 46.dp,
                        remaining = remainingFraction,
                        ringOnLightSurface = true
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (seconds != null) countdownText(seconds) else timeLabel,
                                color = AppColors.PrimaryAction,
                                fontSize = 26.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(IslandTagBg)
                                    .padding(horizontal = 8.dp, vertical = 2.5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (seconds != null) "后服药" else "该吃药啦",
                                    color = AppColors.PrimaryAction,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                        Text(
                            text = if (seconds != null) {
                                "吃药提醒 · 计划 $timeLabel 服药"
                            } else {
                                "吃药提醒 · 用药时间到了"
                            },
                            color = IslandSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (onClose != null) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(IslandTagBg)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "隐藏本次提醒"
                                }
                                .bouncyClickable(pressedScale = 0.90f) { whenVisible(onClose) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = null,
                                tint = IslandSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BorderedActionButton(
                        text = "收起",
                        onClick = { whenVisible(onCollapse) },
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                        cornerRadius = 22.dp,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    PrimaryActionButton(
                        text = "去吃药",
                        onClick = { whenVisible(onAction) },
                        modifier = Modifier.weight(1.55f),
                        height = 44.dp,
                        cornerRadius = 22.dp,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(34.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFCBD5E1))
                )
            }
        }
    }
}

private fun lerpScalar(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction
