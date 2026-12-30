package com.imm.yongyaotixing.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * 标准 iOS / 澎湃 OS 可逆橡皮筋阻尼映射：
 * - rawOffset 为原始累计越界像素，正负对称且严格单调可逆
 * - 拉出与回拉走同一条物理曲线，1:1 跟手、无漂移
 */
private fun iOSRubberBand(rawOffset: Float, maxPull: Float): Float {
    if (rawOffset == 0f || maxPull <= 0f) return 0f
    val absRaw = abs(rawOffset)
    val mapped = (1f - 1f / (absRaw * 0.48f / maxPull + 1f)) * maxPull
    return sign(rawOffset) * mapped
}

/**
 * 全屏满高橡皮筋回弹容器：
 * - 关闭 Android 默认拉伸形变 Stretch，保持卡片与字体绝对不拉扁
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BouncyOverscrollContainer(
    modifier: Modifier = Modifier,
    maxPullDistance: Dp = 116.dp,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .verticalBouncyOverscroll(
                    maxPullDistance = maxPullDistance,
                    enabled = enabled
                )
        ) {
            content()
        }
    }
}

/**
 * 类 iOS / 澎湃 OS 物理阻尼上下回弹（同步状态机 + 慢速松手 100% 兜底复位）：
 * - 手指拖动期间同步更新 rawDragPx（零协程调度滞后），彻底杜绝“慢速松手后回弹被覆盖或卡在半路”
 * - 通过 PointerEventPass.Final 无侵入监听手指全部抬起，即使极慢速轻拉/微调松手（无 Fling 速度）也能立即顺滑临界阻尼复位
 * - 临界阻尼弹簧（dampingRatio = 0.96f, stiffness = 260f）平滑柔和回位，不生硬、不回震
 */
fun Modifier.verticalBouncyOverscroll(
    maxPullDistance: Dp = 116.dp,
    enabled: Boolean = true
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val maxPullPx = with(LocalDensity.current) { maxPullDistance.toPx() }
    val enabledState by rememberUpdatedState(enabled)

    // 同步可读写状态，渲染层在 graphicsLayer {} 内直接读取，零重组
    var rawDragPx by remember { mutableFloatStateOf(0f) }
    val settleHolder = remember { object { var job: Job? = null } }

    fun cancelSettle() {
        settleHolder.job?.cancel()
        settleHolder.job = null
    }

    fun startSettleToZero(initialVelocity: Float = 0f) {
        val start = rawDragPx
        if (abs(start) < 0.5f) {
            rawDragPx = 0f
            return
        }
        cancelSettle()
        settleHolder.job = scope.launch {
            val anim = Animatable(start)
            anim.animateTo(
                targetValue = 0f,
                initialVelocity = initialVelocity,
                animationSpec = spring(
                    dampingRatio = 0.96f,
                    stiffness = 260f
                )
            ) {
                rawDragPx = value
            }
            rawDragPx = 0f
            settleHolder.job = null
        }
    }

    fun startImpactBounce(velocityY: Float) {
        val rawImpact = sign(velocityY) * (abs(velocityY) * 0.018f).coerceAtMost(maxPullPx * 0.78f)
        if (abs(rawImpact) < 4f) return
        cancelSettle()
        settleHolder.job = scope.launch {
            val anim = Animatable(rawDragPx)
            anim.animateTo(
                targetValue = rawImpact,
                animationSpec = spring(dampingRatio = 0.98f, stiffness = 520f)
            ) {
                rawDragPx = value
            }
            anim.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.94f, stiffness = 260f)
            ) {
                rawDragPx = value
            }
            rawDragPx = 0f
            settleHolder.job = null
        }
    }

    val connection = remember(maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!enabledState) return Offset.Zero
                val cur = rawDragPx
                if (source == NestedScrollSource.UserInput && cur != 0f && available.y != 0f) {
                    val pullingBack = (cur > 0f && available.y < 0f) || (cur < 0f && available.y > 0f)
                    if (pullingBack) {
                        cancelSettle()
                        val next = cur + available.y
                        val clamped = if (cur > 0f) next.coerceAtLeast(0f) else next.coerceAtMost(0f)
                        val consumedY = clamped - cur
                        rawDragPx = clamped
                        return Offset(0f, consumedY)
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (!enabledState) return Offset.Zero
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    cancelSettle()
                    rawDragPx = (rawDragPx + available.y).coerceIn(-maxPullPx * 4f, maxPullPx * 4f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (abs(rawDragPx) > 0.5f) {
                    startSettleToZero(initialVelocity = 0f)
                    return Velocity(0f, available.y)
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (abs(rawDragPx) > 0.5f) {
                    startSettleToZero(initialVelocity = 0f)
                } else if (abs(available.y) > 480f) {
                    startImpactBounce(available.y)
                }
                return Velocity.Zero
            }
        }
    }

    this
        // Final 阶段无侵入监听手指抬起：即使极慢速拖动松手（velocity ≈ 0 未触发 fling），也 100% 立即丝滑复位
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val anyPressed = event.changes.any { it.pressed }
                    if (!anyPressed && abs(rawDragPx) > 0.5f && settleHolder.job == null) {
                        startSettleToZero(initialVelocity = 0f)
                    }
                }
            }
        }
        .nestedScroll(connection)
        .graphicsLayer {
            translationY = iOSRubberBand(rawDragPx, maxPullPx)
        }
}
