package com.imm.yongyaotixing.ui.complete

import kotlin.math.max

/** 收起时先让出中间的标题位置，再与标题一起停靠。 */
internal fun slideFraction(collapse: Float): Float {
    val t = ((collapse - 0.12f) / 0.45f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal data class CompletionListSpacing(val rowPadding: Int = 0, val topInset: Int = 0)

/** 仅给药品行增加呼吸感内边距，列表默认靠副标题下方从上往下排布，不强行居中下坠。 */
internal fun completionSpacingPx(spareHeight: Int, rowCount: Int, maxStep: Int): CompletionListSpacing {
    if (spareHeight <= 0 || rowCount == 0) return CompletionListSpacing()
    val padding = (spareHeight / (2 * rowCount + 4)).coerceAtMost(maxStep)
    return CompletionListSpacing(rowPadding = padding, topInset = 0)
}

internal data class RewardPose(val x: Float, val y: Float, val size: Float)

internal class RewardBounds(
    private val width: Float,
    private val height: Float,
    private val initial: Float,
    val hero: Float,
    private val compact: Float
) {
    fun pose(travel: Float, collapse: Float): RewardPose {
        val slide = slideFraction(collapse)
        val diameter = max(compact, hero * (1f - collapse))
        return RewardPose(
            x = (width + (compact - width) * slide * travel) / 2f,
            y = (height + (diameter - height) * travel) / 2f,
            size = initial + (diameter - initial) * travel
        )
    }
}
