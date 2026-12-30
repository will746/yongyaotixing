package com.imm.yongyaotixing.ui.complete

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal class RewardBurst(val center: Offset)

private val Colors = listOf(Color(0xFFFFB534), Color(0xFF4588FF), Color(0xFF27B79B))

private class Ribbon(index: Int) {
    val color = Colors[index % Colors.size]
    val lane = (index + 0.2f + Random.nextFloat() * 0.6f) / 12f
    val spin = (if (index % 2 == 0) 1f else -1f) * (400f + Random.nextFloat() * 460f)
    val phase = Random.nextFloat() * 6.28f
    val lift = 0.25f + Random.nextFloat() * 0.8f
    val speed = 1f + Random.nextFloat() * 0.23f
}

/** 一次点击一束，连点时用新的一束替换，绘制层不拦截滑动或返回。 */
@Composable
internal fun RewardConfetti(origin: Offset, onFinished: () -> Unit) {
    val ribbons = remember { List(12, ::Ribbon) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(1400, easing = LinearEasing))
        onFinished()
    }
    Canvas(Modifier.fillMaxSize()) {
        val elapsed = progress.value
        val flash = (elapsed * 5f).coerceAtMost(1f)
        if (flash < 1f) {
            repeat(12) { i ->
                val angle = i * PI / 6
                val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                val radius = (14f + 60f * flash).dp.toPx()
                drawLine(
                    Colors[i % Colors.size], origin + direction * radius,
                    origin + direction * (radius + 18.dp.toPx() * (1f - flash)),
                    strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round, alpha = 1f - flash
                )
            }
        }
        for (piece in ribbons) {
            val t = elapsed * piece.speed
            if (t >= 1f) continue
            // 横向初速大、随后减速；顶部点击时降低上抛高度，避免飞出屏幕。
            val drag = 1f - t
            val spread = 1f - drag * drag * drag * drag * drag
            val angle = piece.phase + t * 12f
            val x = origin.x + (piece.lane * size.width - origin.x) * spread +
                sin(angle) * 14.dp.toPx() * spread
            val lift = minOf(origin.y * 0.88f, 160.dp.toPx()) * piece.lift
            val y = origin.y - lift * spread + (size.height - origin.y + lift) * t * t
            val width = (2f + 4f * abs(cos(angle))).dp.toPx()
            val height = (10f + 4f * piece.lift).dp.toPx()
            rotate(piece.spin * t + piece.phase * 50f, pivot = Offset(x, y)) {
                drawRoundRect(
                    piece.color, Offset(x - width / 2f, y - height / 2f),
                    Size(width, height), CornerRadius(1.3.dp.toPx()),
                    alpha = (drag * 4f).coerceAtMost(1f)
                )
            }
        }
    }
}
