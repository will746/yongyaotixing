package com.imm.yongyaotixing.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.atan2

// 每种包装只保留轮廓和投影所需的画幅。图标、大图和印刷标签共用这一坐标系。
internal enum class PackageShape(val key: String, val viewport: Rect) {
    LONG_BOX("large_box", Rect(21f, 26f, 139f, 96f)),
    SQUARE_BOX("small_box", Rect(37f, 12f, 123f, 101f)),
    SMALL_BOTTLE("small_bottle", Rect(40f, 13f, 122f, 108f)),
    FLIP_TOP_BOX("large_bottle", Rect(37f, 21f, 123f, 104f)),
    SACHET("sachet_bag", Rect(44f, 4f, 116f, 109f)),
    PILL("single_pill", Rect(36f, 34f, 124f, 94f));

    companion object {
        fun fromKey(key: String): PackageShape = when (key) {
            "liquid_bottle" -> FLIP_TOP_BOX
            "strip_packet" -> SACHET
            else -> entries.firstOrNull { it.key == key } ?: SQUARE_BOX
        }
    }
}

internal data class PackageLabelArea(val bounds: Rect, val tilt: Float = 0f)

internal val PackageShape.labelArea: PackageLabelArea?
    get() = when (this) {
        PackageShape.LONG_BOX -> LongBox.labelArea
        PackageShape.SQUARE_BOX -> SquareBox.labelArea
        PackageShape.SMALL_BOTTLE -> PackageLabelArea(Rect(56f, 54f, 96f, 81f))
        PackageShape.FLIP_TOP_BOX -> PackageLabelArea(Rect(56f, 54f, 87f, 87f))
        PackageShape.SACHET -> PackageLabelArea(Rect(60f, 24f, 96f, 62f), SachetTilt)
        PackageShape.PILL -> null
    }

private class PaperBox(
    private val origin: Offset,
    private val width: Float,
    private val height: Float,
    private val tilt: Float,
    private val depth: Offset
) {
    fun front(u: Float, v: Float): Offset =
        origin + Offset(u * width, u * tilt + v * height)

    fun side(u: Float, v: Float): Offset = front(1f, v) + depth * u

    fun top(u: Float, v: Float): Offset = front(u, 0f) + depth * v

    val labelArea: PackageLabelArea
        get() {
            // The printed strip begins at 78% of the front face.
            val center = front(0.405f, 0.45f)
            val halfWidth = width * 0.345f
            val halfHeight = height * 0.37f
            return PackageLabelArea(
                Rect(
                    center.x - halfWidth,
                    center.y - halfHeight,
                    center.x + halfWidth,
                    center.y + halfHeight
                ),
                Math.toDegrees(atan2(tilt, width).toDouble()).toFloat()
            )
        }
}

private val LongBox = PaperBox(Offset(25f, 36f), 103f, 45f, 6f, Offset(7f, -5.5f))
private val SquareBox = PaperBox(Offset(41.5f, 27f), 63f, 61f, 4f, Offset(14f, -11f))
private const val SachetTilt = -9.74f

internal fun DrawScope.drawPackageArtwork(
    shape: PackageShape,
    theme: Color,
    showPlaceholder: Boolean = true
) {
    val viewport = shape.viewport
    val factor = minOf(size.width / viewport.width, size.height / viewport.height)
    if (factor <= 0f) return
    val left = size.width / 2f - viewport.center.x * factor
    val top = size.height / 2f - viewport.center.y * factor
    // 小图保留可见的细边，大图限制描边随缩放变粗。
    val boxStroke = (0.32f * factor).coerceIn(0.50f * density, 0.65f * density) / factor
    withTransform({
        translate(left, top)
        scale(factor, factor, Offset.Zero)
    }) {
        when (shape) {
            PackageShape.LONG_BOX -> drawPaperBox(LongBox, 58f, boxStroke, theme, showPlaceholder)
            PackageShape.SQUARE_BOX -> drawPaperBox(SquareBox, 42f, boxStroke, theme, showPlaceholder)
            PackageShape.SMALL_BOTTLE -> drawSmallBottle(theme, showPlaceholder)
            PackageShape.FLIP_TOP_BOX -> drawFlipTopBox(theme, showPlaceholder)
            PackageShape.SACHET -> drawSachet(theme, showPlaceholder)
            PackageShape.PILL -> drawPill(theme)
        }
    }
}

private fun DrawScope.drawPaperBox(
    box: PaperBox,
    shadowWidth: Float,
    strokeWidth: Float,
    theme: Color,
    showPlaceholder: Boolean
) = with(box) {
    groundShadow(80f, front(1f, 1f).y + 2f, shadowWidth, 7f, 0.20f)
    face(Color(0xFFF4F7FB), listOf(front(0f, 0f), front(1f, 0f), top(1f, 1f), top(0f, 1f)))
    face(Color(0xFFCDD8E5), listOf(front(1f, 0f), side(1f, 0f), side(1f, 1f), front(1f, 1f)))
    face(Color.White, listOf(front(0f, 0f), front(1f, 0f), front(1f, 1f), front(0f, 1f)))
    face(
        theme.tint(0.14f),
        listOf(front(0.78f, 0.07f), front(0.95f, 0.07f), front(0.95f, 0.93f), front(0.78f, 0.93f))
    )
    if (showPlaceholder) {
        edge(NameInk, 3f, listOf(front(0.09f, 0.34f), front(0.60f, 0.34f)))
        edge(LabelInk, 2f, listOf(front(0.09f, 0.53f), front(0.39f, 0.53f)))
    }
    // 闭合外轮廓，三条面交线各走一次，棱角处不叠加圆头描边。
    val outline = pointPath(
        listOf(front(0f, 0f), top(0f, 1f), top(1f, 1f), side(1f, 1f), front(1f, 1f), front(0f, 1f)),
        closed = true
    ).apply {
        val corner = front(1f, 0f)
        val back = top(1f, 1f)
        val bottom = front(1f, 1f)
        val left = front(0f, 0f)
        moveTo(left.x, left.y)
        lineTo(corner.x, corner.y)
        lineTo(back.x, back.y)
        moveTo(corner.x, corner.y)
        lineTo(bottom.x, bottom.y)
    }
    drawPath(outline, Color(0xFFB3C2D4), style = Stroke(strokeWidth, join = StrokeJoin.Round))
}

private val BottleBody by lazy {
    outline("M62 31 H98 V43 Q98 47 104 50 Q110 53 110 60 V87 Q110 98 80 98 Q50 98 50 87 V60 Q50 53 56 50 Q62 47 62 43 Z")
}
private val BottleLabel by lazy {
    outline("M51 58 Q77 63 109 57 V75 Q82 82 51 76 Z")
}
private val BottleDetailLabel by lazy {
    outline("M51 52 Q77 56 109 52 V78 Q82 85 51 80 Z")
}
private val BottleCap = Brush.horizontalGradient(
    0f to Color(0xFFC9D6E5), 0.26f to Color.White, 0.60f to Color(0xFFEDF3FA),
    1f to Color(0xFFB6C9DF), startX = 55f, endX = 105f
)

private fun DrawScope.drawSmallBottle(theme: Color, showPlaceholder: Boolean) {
    groundShadow(81f, 100f, 40f, 8f, 0.27f)
    val glass = Brush.horizontalGradient(
        0f to theme.tint(0.51f), 0.19f to Color(0xFFF4F9FF),
        0.56f to theme.tint(0.77f), 1f to theme.tint(0.43f), startX = 50f, endX = 110f
    )
    drawPath(BottleBody, glass)
    drawPath(BottleBody, Color(0xFFA4B7CC), style = Stroke(0.8f))
    edge(Color.White, 1.8f, listOf(Offset(55f, 58f), Offset(54f, 66f), Offset(54f, 86f), Offset(57f, 91f)))
    edge(theme.tint(0.32f), 0.85f, listOf(Offset(61f, 93f), Offset(73f, 95f), Offset(91f, 95f), Offset(102f, 91f)))

    rotate(-15.47f, Offset(68f, 87f)) {
        round(theme.tint(0.36f), 58f, 83.5f, 20f, 7f, 3.5f)
        round(theme.tint(0.81f), 59f, 83.2f, 18f, 5.5f, 3f)
    }
    rotate(14.9f, Offset(91f, 88f)) {
        round(theme.tint(0.32f), 82f, 84.5f, 18f, 7f, 3.5f)
        round(theme.tint(0.72f), 83f, 84.5f, 16f, 5.2f, 3f)
    }

    drawPath(if (showPlaceholder) BottleLabel else BottleDetailLabel, Color.White)
    if (showPlaceholder) {
        face(theme.tint(0.17f), listOf(Offset(98f, 59f), Offset(107f, 57.5f), Offset(107f, 76f), Offset(98f, 78f)))
        placeholderLabel(59f, 65f, 24f, 17f)
    } else {
        face(
            theme.tint(0.17f),
            listOf(Offset(98f, 53.5f), Offset(107f, 52.5f), Offset(107f, 78.5f), Offset(98f, 80f))
        )
    }

    round(theme.shade(0.15f), 55f, 35f, 50f, 9f, 4.2f)
    drawOval(theme.tint(0.10f), Offset(55.5f, 34.9f), Size(49f, 10.2f))
    drawRoundRect(BottleCap, Offset(55f, 23f), Size(50f, 15f), CornerRadius(4.4f))
    drawOval(BottleCap, Offset(55.5f, 31.6f), Size(49f, 8.8f))
    drawOval(Color(0xFFF8FBFF), Offset(55f, 17.3f), Size(50f, 11.4f))
    drawOval(Color(0xFFE6EEF7), Offset(59.4f, 18.9f), Size(41.2f, 8.2f))
    for (index in 0..8) {
        val x = 58f + index * 5.5f
        edge(Color(0xFFAEBFD4), 0.8f, listOf(Offset(x, 29f), Offset(x, 36f)))
    }
}

private val FlipTopBody by lazy {
    outline("M55 39 H99 Q105 39 109 44 Q112 48 112 53 V82 Q112 88 106 92 L100 95 H57 Q48 94 48 86 V53 Q48 44 55 39 Z")
}
private val FlipTopFront by lazy {
    outline("M56 42 H93 Q101 42 101 50 V86 Q101 94 94 95 H57 Q48 94 48 86 V53 Q48 45 56 42 Z")
}
private val FlipTopLidSide by lazy {
    outline("M51 31 L61 26 H101 Q107 26 112 31 Q115 34 115 39 V43 L105 49 H51 Q44 49 44 43 V38 Q44 34 51 31 Z")
}
private val FlipTopLidTop by lazy {
    outline("M51 31 L61 26 H101 Q107 26 112 31 L105 36 H48 Q46 35 51 31 Z")
}
private val FlipTopLidFront by lazy {
    outline("M48 36 H103 Q107 36 107 40 V45 Q107 49 103 49 H51 Q44 49 44 43 V40 Q44 36 48 36 Z")
}
private val FlipTopPlastic = Brush.linearGradient(
    0f to Color.White, 0.6f to Color(0xFFF3F7FC), 1f to Color(0xFFDFE9F6),
    start = Offset(51f, 45f), end = Offset(101f, 96f)
)

private fun DrawScope.drawFlipTopBox(theme: Color, showPlaceholder: Boolean) {
    groundShadow(80f, 96f, 42f, 8f, 0.22f)
    drawPath(FlipTopBody, Color(0xFFD5E1EF))
    drawPath(FlipTopBody, Color(0xFFA9BED7), style = Stroke(0.8f))
    drawPath(FlipTopFront, FlipTopPlastic)
    face(
        Color(0xFFC4D4E8),
        listOf(Offset(101f, 51f), Offset(108f, 47f), Offset(108f, 83f), Offset(104f, 89f), Offset(101f, 90f))
    )
    edge(Color(0xFFC7D8EC), 0.9f, listOf(Offset(52f, 88f), Offset(58f, 91f), Offset(93f, 91f), Offset(98f, 88f)))

    drawPath(FlipTopLidSide, theme.shade(0.13f))
    drawPath(FlipTopLidTop, theme.tint(0.40f))
    drawPath(FlipTopLidFront, theme.tint(0.09f))
    round(theme.shade(0.21f), 68f, 45.5f, 14f, 6f, 2.5f)
    edge(theme.tint(0.43f), 0.9f, listOf(Offset(70f, 47f), Offset(80f, 47f)))

    if (showPlaceholder) {
        round(Color.White, 55f, 59f, 40f, 23f, 3f)
        drawRect(theme.tint(0.20f), Offset(88f, 59f), Size(7f, 23f))
        placeholderLabel(59f, 65f, 21f, 13f)
    } else {
        round(Color.White, 55f, 53f, 40f, 35f, 3f)
        drawRect(theme.tint(0.20f), Offset(89f, 54f), Size(5f, 33f))
    }
}

private val SachetOutline by lazy {
    outline("M-23 -43 H24 L23 -35 L24 -28 Q22 0 24 28 L25 36 L23 44 H-24 L-25 36 L-23 28 Q-22 0 -24 -28 L-25 -35 Z")
}
private val SachetFoil = Brush.horizontalGradient(
    0f to Color(0xFFCFD9E7), 0.14f to Color(0xFFF2F7FD),
    0.56f to Color.White, 1f to Color(0xFFD7E3F0), startX = -24f, endX = 24f
)

private fun DrawScope.drawSachet(theme: Color, showPlaceholder: Boolean) {
    groundShadow(80f, 102f, 36f, 7f, 0.23f)
    translate(80f, 54f) {
        rotate(SachetTilt, Offset.Zero) {
            drawPath(SachetOutline, SachetFoil)
            drawPath(SachetOutline, Color(0xFFA7BAD1), style = Stroke(0.75f))
            face(
                theme.tint(0.60f),
                listOf(Offset(-23f, -43f), Offset(24f, -43f), Offset(23f, -34f), Offset(-24f, -34f))
            )
            face(
                theme.tint(0.42f),
                listOf(Offset(-25f, 36f), Offset(25f, 36f), Offset(23f, 44f), Offset(-24f, 44f))
            )
            edge(theme.tint(0.43f), 0.9f, listOf(Offset(-20f, -34f), Offset(20f, -34f)))
            edge(theme.tint(0.24f), 0.9f, listOf(Offset(-20f, 36f), Offset(20f, 36f)))
            edge(Color.White, 1.4f, listOf(Offset(-20f, -29f), Offset(-18f, -5f), Offset(-20f, 30f)))
            edge(Color(0xFFC1D0E1), 1f, listOf(Offset(20f, -28f), Offset(19f, 3f), Offset(21f, 30f)))
            face(
                theme.tint(0.13f),
                listOf(Offset(-17f, 18f), Offset(17f, 11f), Offset(17f, 30f), Offset(-17f, 30f))
            )
            if (showPlaceholder) placeholderLabel(-13f, -16f, 25f, 15f, 7f)
            edge(theme.tint(0.66f), 1.4f, listOf(Offset(-14f, 23f), Offset(7f, 19f)))
        }
    }
}

private fun DrawScope.drawPill(theme: Color) {
    // Keep the smaller tablet aligned with its contact shadow.
    scale(0.8f, 0.8f, Offset(80f, 84f)) {
        groundShadow(80f, 84f, 54f, 10.5f, 0.25f)
        translate(80f, 59f) {
            rotate(-21.77f, Offset.Zero) {
                val thickness = Brush.linearGradient(
                    0f to theme.tint(0.49f), 0.5f to theme.tint(0.66f), 1f to theme.tint(0.32f),
                    start = Offset(-47f, 0f), end = Offset(47f, 14f)
                )
                val surface = Brush.verticalGradient(
                    listOf(Color(0xFFFBFDFF), theme.tint(0.84f)), startY = -21f, endY = 17f
                )
                drawRoundRect(thickness, Offset(-45f, -13f), Size(90f, 36f), CornerRadius(18f))
                drawRoundRect(surface, Offset(-45f, -20f), Size(90f, 35f), CornerRadius(17.5f))
                edge(
                    Color.White, 1.5f,
                    listOf(Offset(-33f, -13f), Offset(-24f, -16f), Offset(21f, -16f), Offset(32f, -13f))
                )
                edge(
                    theme.tint(0.65f), 1.15f,
                    listOf(Offset(-33f, 9f), Offset(-23f, 12f), Offset(23f, 12f), Offset(34f, 8f))
                )
                edge(theme.tint(0.44f), 2.9f, listOf(Offset(1f, -16f), Offset(-2f, 10f)))
                edge(Color(0xFFF9FCFF), 1.4f, listOf(Offset(3f, -16f), Offset(0f, 10f)))
            }
        }
    }
}

private val NameInk = Color(0xFF304A69)
private val LabelInk = Color(0xFF879EB9)
private val ShadowInk = Color(0xFF203455)

private fun DrawScope.placeholderLabel(x: Float, y: Float, name: Float, detail: Float, gap: Float = 6f) {
    round(NameInk, x, y, name, 2.8f, 1.2f)
    round(LabelInk, x, y + gap, detail, 1.9f, 0.9f)
}

private fun DrawScope.groundShadow(x: Float, y: Float, radius: Float, depth: Float, strength: Float) {
    val center = Offset(x, y)
    scale(1f, depth / radius, center) {
        val shadow = Brush.radialGradient(
            0f to ShadowInk.copy(alpha = strength),
            0.55f to ShadowInk.copy(alpha = strength * 0.45f),
            1f to ShadowInk.copy(alpha = 0f),
            center = center,
            radius = radius
        )
        drawCircle(shadow, radius, center)
    }
}

private fun outline(data: String): Path = PathParser().parsePathString(data).toPath()

private fun pointPath(points: List<Offset>, closed: Boolean): Path = Path().apply {
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    if (closed) close()
}

private fun DrawScope.face(color: Color, points: List<Offset>) {
    drawPath(pointPath(points, closed = true), color)
}

private fun DrawScope.edge(color: Color, width: Float, points: List<Offset>) {
    drawPath(
        pointPath(points, closed = false),
        color,
        style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.round(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float) {
    drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r))
}

private fun Color.tint(factor: Float): Color = mix(Color.White, factor)

private fun Color.shade(factor: Float): Color = mix(Color(0xFF102845), factor)

private fun Color.mix(other: Color, factor: Float): Color = Color(
    red + (other.red - red) * factor,
    green + (other.green - green) * factor,
    blue + (other.blue - blue) * factor,
    alpha
)
