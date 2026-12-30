package com.imm.yongyaotixing.alarm

import kotlin.math.roundToInt

/** 安全区域内的相对位置，横竖屏切换或胶囊文字变宽时仍贴在原来的一侧。 */
internal data class PillDock(val right: Boolean = true, val heightFraction: Float = 0.22f)

internal class OverlayGeometry(width: Int, height: Int, pillWidth: Int, pillHeight: Int) {
    private val maxX = (width - pillWidth).coerceAtLeast(0)
    private val maxY = (height - pillHeight).coerceAtLeast(0)

    fun clampX(x: Int) = x.coerceIn(0, maxX)
    fun clampY(y: Int) = y.coerceIn(0, maxY)
    fun x(dock: PillDock) = if (dock.right) maxX else 0
    fun y(dock: PillDock) = clampY((maxY * dock.heightFraction).roundToInt())

    fun nearest(x: Int, y: Int) = PillDock(
        right = clampX(x) >= maxX / 2f,
        heightFraction = if (maxY == 0) 0f else clampY(y).toFloat() / maxY
    )
}
