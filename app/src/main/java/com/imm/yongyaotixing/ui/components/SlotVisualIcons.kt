package com.imm.yongyaotixing.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.ui.theme.Springs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private enum class SlotDayPhase {
    MORNING,
    NOON,
    EVENING,
    BEDTIME
}

private fun resolveDayPhase(slot: SlotConfig): SlotDayPhase {
    val label = slot.displayLabel()
    return when {
        slot.code == "morning" || label.contains("早") || label.contains("晨") -> SlotDayPhase.MORNING
        slot.code == "noon" || label.contains("午") -> SlotDayPhase.NOON
        slot.code == "evening" || label.contains("晚") && !label.contains("睡") -> SlotDayPhase.EVENING
        slot.code == "bedtime" || label.contains("睡") || label.contains("夜") -> SlotDayPhase.BEDTIME
        slot.hour in 5..10 -> SlotDayPhase.MORNING
        slot.hour in 11..14 -> SlotDayPhase.NOON
        slot.hour in 15..19 -> SlotDayPhase.EVENING
        else -> SlotDayPhase.BEDTIME
    }
}

/**
 * 顶部时段胶囊与时段配置共用的彩色 SVG 风格矢量图标：
 * 根据时段 code / 名称 / 小时智能匹配日出、烈日、暮色、星空月色四套高精度矢量插画。
 */
@Composable
fun SlotColorfulSvgIcon(
    slot: SlotConfig,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    val phase = resolveDayPhase(slot)
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f

        when (phase) {
            SlotDayPhase.MORNING -> {
                // 清晨日出：暖橘金太阳从海天蓝地平线升起
                val horizonY = h * 0.68f
                val sunR = w * 0.25f
                val sunCy = horizonY - sunR * 0.25f

                // 外圈金光射线
                val rayStroke = (w * 0.085f).coerceAtLeast(1.4f)
                for (i in 0..4) {
                    val deg = -165.0 + i * 37.5
                    val rad = deg * PI / 180.0
                    val rStart = sunR * 1.28f
                    val rEnd = sunR * 1.72f
                    drawLine(
                        color = Color(0xFFFFA938),
                        start = Offset(
                            cx + (cos(rad) * rStart).toFloat(),
                            sunCy + (sin(rad) * rStart).toFloat()
                        ),
                        end = Offset(
                            cx + (cos(rad) * rEnd).toFloat(),
                            sunCy + (sin(rad) * rEnd).toFloat()
                        ),
                        strokeWidth = rayStroke,
                        cap = StrokeCap.Round
                    )
                }

                // 朝阳本体
                drawArc(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFFFFD84D), Color(0xFFFF8826))
                    ),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(cx - sunR, sunCy - sunR),
                    size = Size(sunR * 2f, sunR * 2f)
                )

                // 地平线暖橙细带 + 清晨天蓝水波
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color(0xFFFFB24D), Color(0xFF38BDF8), Color(0xFF0EA5E9))
                    ),
                    start = Offset(w * 0.10f, horizonY),
                    end = Offset(w * 0.90f, horizonY),
                    strokeWidth = (w * 0.095f).coerceAtLeast(1.5f),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF38BDF8).copy(alpha = 0.85f),
                    start = Offset(w * 0.26f, h * 0.84f),
                    end = Offset(w * 0.74f, h * 0.84f),
                    strokeWidth = (w * 0.08f).coerceAtLeast(1.3f),
                    cap = StrokeCap.Round
                )
            }

            SlotDayPhase.NOON -> {
                // 正午明媚太阳：亮黄暖金太阳核 + 8 道对称阳光射线
                val coreR = w * 0.24f
                val rayStroke = (w * 0.088f).coerceAtLeast(1.4f)
                for (i in 0 until 8) {
                    val rad = (i * 45.0) * PI / 180.0
                    val r1 = coreR * 1.38f
                    val r2 = coreR * 1.84f
                    drawLine(
                        color = if (i % 2 == 0) Color(0xFFFF9500) else Color(0xFFFFBC2E),
                        start = Offset(cx + (cos(rad) * r1).toFloat(), cy + (sin(rad) * r1).toFloat()),
                        end = Offset(cx + (cos(rad) * r2).toFloat(), cy + (sin(rad) * r2).toFloat()),
                        strokeWidth = rayStroke,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFEE6B), Color(0xFFFFA81C), Color(0xFFFF8800)),
                        center = Offset(cx - coreR * 0.2f, cy - coreR * 0.2f),
                        radius = coreR * 1.35f
                    ),
                    radius = coreR,
                    center = Offset(cx, cy)
                )
            }

            SlotDayPhase.EVENING -> {
                // 傍晚/晚上：温暖霞光 + 橙金紫渐变弯月与晚星
                // 柔暖霞光背景晕
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0x38FF8B5E), Color.Transparent),
                        center = Offset(w * 0.45f, h * 0.56f),
                        radius = w * 0.46f
                    ),
                    radius = w * 0.46f,
                    center = Offset(w * 0.45f, h * 0.56f)
                )
                // 下方微弯晚霞弧线
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color(0xFFFF9254), Color(0xFFF46B84))
                    ),
                    start = Offset(w * 0.16f, h * 0.84f),
                    end = Offset(w * 0.84f, h * 0.84f),
                    strokeWidth = (w * 0.085f).coerceAtLeast(1.4f),
                    cap = StrokeCap.Round
                )

                // 暮色弯月（琥珀金 -> 晚霞珊瑚）
                val moonPath = Path().apply {
                    moveTo(w * 0.54f, h * 0.14f)
                    cubicTo(w * 0.28f, h * 0.18f, w * 0.20f, h * 0.50f, w * 0.36f, h * 0.68f)
                    cubicTo(w * 0.48f, h * 0.78f, w * 0.68f, h * 0.74f, w * 0.77f, h * 0.58f)
                    cubicTo(w * 0.60f, h * 0.64f, w * 0.46f, h * 0.52f, w * 0.46f, h * 0.36f)
                    cubicTo(w * 0.46f, h * 0.26f, w * 0.49f, h * 0.19f, w * 0.54f, h * 0.14f)
                    close()
                }
                drawPath(
                    path = moonPath,
                    brush = Brush.linearGradient(
                        listOf(Color(0xFFFFC14D), Color(0xFFFF7D54))
                    )
                )

                // 右上星光
                drawCircle(
                    color = Color(0xFFFFD659),
                    radius = w * 0.075f,
                    center = Offset(w * 0.73f, h * 0.27f)
                )
            }

            SlotDayPhase.BEDTIME -> {
                // 睡前「弯月 + zZ」组合矢量图标：左下靛蓝静谧弯月 + 右上错落漂浮的两个圆角 Z z
                val moonPath = Path().apply {
                    moveTo(w * 0.44f, h * 0.16f)
                    cubicTo(w * 0.16f, h * 0.22f, w * 0.09f, h * 0.56f, w * 0.27f, h * 0.77f)
                    cubicTo(w * 0.42f, h * 0.92f, w * 0.67f, h * 0.87f, w * 0.75f, h * 0.67f)
                    cubicTo(w * 0.55f, h * 0.72f, w * 0.39f, h * 0.60f, w * 0.39f, h * 0.42f)
                    cubicTo(w * 0.39f, h * 0.30f, w * 0.41f, h * 0.22f, w * 0.44f, h * 0.16f)
                    close()
                }
                drawPath(
                    path = moonPath,
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF7B8BFF), Color(0xFF4C5CE8)),
                        start = Offset(w * 0.15f, h * 0.20f),
                        end = Offset(w * 0.68f, h * 0.86f)
                    )
                )

                // 中号 Z（紧邻弯月凹弧偏右上）
                val bigZ = Path().apply {
                    moveTo(w * 0.50f, h * 0.36f)
                    lineTo(w * 0.71f, h * 0.36f)
                    lineTo(w * 0.50f, h * 0.57f)
                    lineTo(w * 0.72f, h * 0.57f)
                }
                drawPath(
                    path = bigZ,
                    color = Color(0xFFFFC53D),
                    style = Stroke(
                        width = (w * 0.095f).coerceAtLeast(1.5f),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // 小号 z（漂浮在更右上方）
                val smallZ = Path().apply {
                    moveTo(w * 0.72f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.14f)
                    lineTo(w * 0.72f, h * 0.30f)
                    lineTo(w * 0.89f, h * 0.30f)
                }
                drawPath(
                    path = smallZ,
                    color = Color(0xFFFFD666),
                    style = Stroke(
                        width = (w * 0.078f).coerceAtLeast(1.3f),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

/**
 * 底部「开始吃药 / 继续吃药」按钮专用药丸胶囊矢量图标（替代 Play 三角箭头）
 */
@Composable
fun TakeMedicationCapsuleIcon(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = Color.White
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        rotate(degrees = -38f, pivot = Offset(cx, cy)) {
            val pillW = w * 0.78f
            val pillH = h * 0.40f
            val left = cx - pillW / 2f
            val top = cy - pillH / 2f
            val r = pillH / 2f

            // 整颗胶囊精细轮廓线
            drawRoundRect(
                color = tint,
                topLeft = Offset(left, top),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = (w * 0.095f).coerceAtLeast(1.6f))
            )

            // 左侧实心填充半段，呈现清晰双色胶囊视觉
            val halfClip = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = left,
                        top = top,
                        right = cx,
                        bottom = top + pillH,
                        topLeftCornerRadius = CornerRadius(r, r),
                        bottomLeftCornerRadius = CornerRadius(r, r)
                    )
                )
            }
            drawPath(halfClip, color = tint)

            // 右半内部微光高光弧
            drawLine(
                color = tint.copy(alpha = 0.72f),
                start = Offset(cx + pillW * 0.14f, cy - pillH * 0.16f),
                end = Offset(cx + pillW * 0.30f, cy - pillH * 0.16f),
                strokeWidth = (w * 0.065f).coerceAtLeast(1.1f),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * 首页右上角「吃药日历」图标：自带蓝顶页眉、装订环与服药打勾角的精细矢量日历
 */
@Composable
fun CalendarPictoIcon(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val padX = w * 0.10f
        val topY = h * 0.18f
        val boxW = w - padX * 2f
        val boxH = h * 0.72f
        val radius = w * 0.16f

        // 日历主体卡片底色 + 极细边线
        drawRoundRect(
            color = Color(0xFFF6F9FF),
            topLeft = Offset(padX, topY),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(radius, radius)
        )
        drawRoundRect(
            color = Color(0xFF93B4E8),
            topLeft = Offset(padX, topY),
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(radius, radius),
            style = Stroke(width = (w * 0.065f).coerceAtLeast(1.1f))
        )

        // 顶部蓝色日历头栏
        val headerPath = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = padX,
                    top = topY,
                    right = padX + boxW,
                    bottom = topY + boxH * 0.32f,
                    topLeftCornerRadius = CornerRadius(radius, radius),
                    topRightCornerRadius = CornerRadius(radius, radius)
                )
            )
        }
        drawPath(headerPath, color = Color(0xFF1677FF))

        // 两个顶部装订卡扣
        val pinW = (w * 0.075f).coerceAtLeast(1.3f)
        listOf(0.34f, 0.66f).forEach { xr ->
            drawLine(
                color = Color(0xFF1E3A8A),
                start = Offset(w * xr, h * 0.08f),
                end = Offset(w * xr, h * 0.25f),
                strokeWidth = pinW,
                cap = StrokeCap.Round
            )
        }

        // 日期圆点 + 右下角已服绿勾徽章
        val dotR = w * 0.048f
        drawCircle(Color(0xFF94A3B8), radius = dotR, center = Offset(w * 0.33f, h * 0.56f))
        drawCircle(Color(0xFF94A3B8), radius = dotR, center = Offset(w * 0.50f, h * 0.56f))
        drawCircle(Color(0xFF94A3B8), radius = dotR, center = Offset(w * 0.33f, h * 0.72f))

        val badgeCx = w * 0.70f
        val badgeCy = h * 0.72f
        val badgeR = w * 0.19f
        drawCircle(color = Color.White, radius = badgeR * 1.15f, center = Offset(badgeCx, badgeCy))
        drawCircle(color = Color(0xFF10B981), radius = badgeR, center = Offset(badgeCx, badgeCy))
        val tick = Path().apply {
            moveTo(badgeCx - badgeR * 0.45f, badgeCy + badgeR * 0.02f)
            lineTo(badgeCx - badgeR * 0.12f, badgeCy + badgeR * 0.36f)
            lineTo(badgeCx + badgeR * 0.48f, badgeCy - badgeR * 0.30f)
        }
        drawPath(
            path = tick,
            color = Color.White,
            style = Stroke(
                width = (w * 0.075f).coerceAtLeast(1.2f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

/**
 * 首页右上角「设置」双色精工齿轮矢量图标
 */
@Composable
fun SettingsPictoIcon(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val cx = w / 2f
        val cy = this.size.height / 2f
        val toothOuterR = w * 0.41f
        val toothInnerR = w * 0.30f
        val strokeW = (w * 0.115f).coerceAtLeast(1.6f)

        // 8 个对称齿
        for (i in 0 until 8) {
            val rad = (i * 45.0) * PI / 180.0
            drawLine(
                color = Color(0xFF334155),
                start = Offset(cx + (cos(rad) * toothInnerR).toFloat(), cy + (sin(rad) * toothInnerR).toFloat()),
                end = Offset(cx + (cos(rad) * toothOuterR).toFloat(), cy + (sin(rad) * toothOuterR).toFloat()),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }

        // 外环与蓝色核心点
        drawCircle(
            color = Color(0xFF334155),
            radius = toothInnerR,
            center = Offset(cx, cy),
            style = Stroke(width = strokeW)
        )
        drawCircle(
            color = Color(0xFFE8F2FF),
            radius = w * 0.16f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = Color(0xFF1677FF),
            radius = w * 0.105f,
            center = Offset(cx, cy)
        )
    }
}

/**
 * 勾选瞬间的 SVG 绚丽烟花礼花炸开动效：
 * - 使用 requiredSize + clip = false 突破步骤轴行高约束，真正向步骤圆点四周大范围散射绽放
 * - 包含主爆心脉冲光环、12 条带重力的弧形拖尾礼花光束、以及错落四芒星与多彩火花群
 */
@Composable
fun BurstExplosionSvg(
    trigger: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 142.dp,
    animateOnMount: Boolean = false
) {
    val progress = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(trigger) {
        if (!initialized) {
            initialized = true
            if (trigger && animateOnMount) {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(durationMillis = 740, easing = FastOutSlowInEasing))
            } else {
                progress.snapTo(0f)
            }
            return@LaunchedEffect
        }
        if (trigger) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis = 740, easing = FastOutSlowInEasing))
        }
    }

    val t = progress.value
    if (t <= 0.001f || t >= 0.999f) return

    val palette = remember {
        listOf(
            Color(0xFF10B981),
            Color(0xFF1677FF),
            Color(0xFFFFB020),
            Color(0xFFFF5E7E),
            Color(0xFF38BDF8),
            Color(0xFFA855F7)
        )
    }

    Canvas(
        modifier = modifier
            .requiredSize(size)
            .graphicsLayer { clip = false }
    ) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val maxR = this.size.minDimension / 2f
        val alpha = (1f - t).pow(1.15f).coerceIn(0f, 1f)
        val trailAlpha = (1f - t).pow(0.85f).coerceIn(0f, 1f)

        // 1. 中心烟花炸开的双层冲击波纹环
        val innerRingR = maxR * (0.20f + 0.42f * t)
        drawCircle(
            color = Color(0xFF10B981).copy(alpha = alpha * 0.65f),
            radius = innerRingR,
            center = Offset(cx, cy),
            style = Stroke(width = (2.8.dp.toPx() * (1f - 0.7f * t)).coerceAtLeast(0.6f))
        )
        val outerRingR = maxR * (0.28f + 0.64f * t)
        drawCircle(
            color = Color(0xFFFFB020).copy(alpha = alpha * 0.42f),
            radius = outerRingR,
            center = Offset(cx, cy),
            style = Stroke(width = (1.6.dp.toPx() * (1f - 0.6f * t)).coerceAtLeast(0.4f))
        )

        // 2. 12 道带微重力下垂感的烟花拖尾火花线（向步骤进度点四周大范围炸开）
        val drop = maxR * 0.14f * t * t
        for (i in 0 until 12) {
            val deg = i * 30.0 + (if (i % 2 == 0) 4.0 else -4.0)
            val rad = deg * PI / 180.0
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val distStart = maxR * (0.18f + 0.48f * t)
            val distEnd = maxR * (0.34f + 0.64f * t) * (if (i % 2 == 0) 1f else 0.84f)
            val startPt = Offset(cx + dx * distStart, cy + dy * distStart + drop * 0.5f)
            val endPt = Offset(cx + dx * distEnd, cy + dy * distEnd + drop)
            val c = palette[i % palette.size].copy(alpha = trailAlpha * 0.95f)
            drawLine(
                color = c,
                start = startPt,
                end = endPt,
                strokeWidth = (2.5.dp.toPx() * (1f - 0.6f * t)).coerceAtLeast(0.9f),
                cap = StrokeCap.Round
            )
            // 烟花拖尾顶端亮点弹头
            drawCircle(
                color = c,
                radius = (2.1.dp.toPx() * (1f - 0.35f * t)).coerceAtLeast(0.8f),
                center = endPt
            )
        }

        // 3. 10 颗错落四溅的高亮度四芒星花与小彩珠（覆盖更大的外围环带）
        for (i in 0 until 10) {
            val deg = i * 36.0 + 15.0
            val rad = deg * PI / 180.0
            val layerFactor = if (i % 3 == 0) 1.0f else if (i % 3 == 1) 0.78f else 0.56f
            val dist = maxR * (0.24f + 0.72f * t) * layerFactor
            val px = cx + (cos(rad) * dist).toFloat()
            val py = cy + (sin(rad) * dist).toFloat() + drop * 0.7f
            val c = palette[(i + 2) % palette.size].copy(alpha = alpha)
            if (i % 2 == 0) {
                val sr = (maxR * 0.088f) * (1f - 0.3f * t)
                val star = Path().apply {
                    moveTo(px, py - sr)
                    quadraticTo(px, py, px + sr, py)
                    quadraticTo(px, py, px, py + sr)
                    quadraticTo(px, py, px - sr, py)
                    quadraticTo(px, py, px, py - sr)
                    close()
                }
                drawPath(star, color = c)
            } else {
                drawCircle(
                    color = c,
                    radius = (2.6.dp.toPx() * (1f - 0.38f * t)).coerceAtLeast(0.8f),
                    center = Offset(px, py)
                )
            }
        }
    }
}

/**
 * 服药完成页专用大号精致 SVG 握拳→大拇指弹出点赞动画 👍：
 * - 立体圆润手掌先以干净握拳姿态弹性落位，停留一瞬后大拇指顺滑优雅地向上舒展弹出
 * - 伴随手腕轻点头回正、暖光波纹扩散及柔和上弧星芒，兼顾长辈辨识度与现代高级质感
 */
@Composable
fun ThumbsUpRewardSvg(
    modifier: Modifier = Modifier,
    size: Dp = 156.dp,
    onRewardShown: () -> Unit = {}
) {
    val enterScale = remember { Animatable(0.72f) }
    val thumbExtend = remember { Animatable(0f) }
    val wristTilt = remember { Animatable(8f) }
    val burstProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // 点赞从第一帧开始，星芒收尾后再移动同一个图标。系统关闭动画时也不必等待。
        coroutineScope {
            launch { enterScale.animateTo(1f, Springs.rewardPop()) }
            launch {
                thumbExtend.animateTo(1f, tween(durationMillis = 570, delayMillis = 180, easing = FastOutSlowInEasing))
            }
            launch {
                wristTilt.animateTo(-9f, tween(480, easing = FastOutSlowInEasing))
                wristTilt.animateTo(0f, Springs.rewardPop())
            }
            burstProgress.animateTo(1f, tween(durationMillis = 700, delayMillis = 420))
            onRewardShown()
        }
    }

    val palette = remember {
        listOf(
            Color(0xFFFFB020),
            Color(0xFF1677FF),
            Color(0xFF38BDF8),
            Color(0xFF10B981)
        )
    }

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { clip = false }
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val maxR = this.size.minDimension / 2f

        // 1. 极淡环境暖金浅晕（去掉生硬白色圆底，让大拇指直接自然悬浮于页面背景之上）
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFFFF3D6).copy(alpha = 0.55f), Color(0x00FFF3D6)),
                center = Offset(cx, cy),
                radius = maxR * 0.92f
            ),
            radius = maxR * 0.92f,
            center = Offset(cx, cy)
        )

        // 2. 大拇指弹出瞬间：外扩波纹环 + 轻盈四芒星闪烁（仅分布于上部及左右）
        val bp = burstProgress.value
        if (bp in 0.001f..0.999f) {
            val ringAlpha = (1f - bp).pow(1.4f) * 0.45f
            drawCircle(
                color = Color(0xFFFFB020).copy(alpha = ringAlpha),
                radius = maxR * (0.58f + 0.36f * bp),
                center = Offset(cx, cy),
                style = Stroke(width = 2.4.dp.toPx() * (1f - 0.5f * bp))
            )

            val spAlpha = (1f - bp).pow(1.15f).coerceIn(0f, 1f)
            val rIn = maxR * (0.54f + 0.16f * bp)
            val rOut = maxR * (0.66f + 0.28f * bp)
            for (i in 0 until 7) {
                val deg = -162.0 + i * 27.0
                val rad = deg * PI / 180.0
                val dx = cos(rad).toFloat()
                val dy = sin(rad).toFloat()
                val c = palette[i % palette.size].copy(alpha = spAlpha * 0.92f)
                if (i % 2 == 0) {
                    val sx = cx + dx * rOut
                    val sy = cy + dy * rOut
                    val sr = (maxR * 0.075f) * (1f - 0.35f * bp)
                    val star = Path().apply {
                        moveTo(sx, sy - sr)
                        quadraticTo(sx, sy, sx + sr, sy)
                        quadraticTo(sx, sy, sx, sy + sr)
                        quadraticTo(sx, sy, sx - sr, sy)
                        quadraticTo(sx, sy, sx, sy - sr)
                        close()
                    }
                    drawPath(star, color = c)
                } else {
                    drawLine(
                        color = c,
                        start = Offset(cx + dx * rIn, cy + dy * rIn),
                        end = Offset(cx + dx * rOut, cy + dy * rOut),
                        strokeWidth = (2.dp.toPx() * (1f - 0.4f * bp)).coerceAtLeast(1f),
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // 3. 通透无白底托的舒展流线型点赞矢量手势
        val es = enterScale.value
        val te = thumbExtend.value.coerceIn(0f, 1.32f)
        val iconBox = w * 0.78f
        val left = cx - iconBox / 2f
        val top = cy - iconBox / 2f + iconBox * 0.02f
        fun px(xr: Float) = left + iconBox * xr
        fun py(yr: Float) = top + iconBox * yr

        rotate(degrees = wristTilt.value, pivot = Offset(cx, cy)) {
            withTransform({
                scale(scaleX = es, scaleY = es, pivot = Offset(cx, cy))
            }) {

                // A. 优雅弧线大拇指（从拳背自然拱起伸出，带指腹暖光与指节柔和折影）
                val thumbAlpha = ((te - 0.04f) / 0.22f).coerceIn(0f, 1f)
                if (thumbAlpha > 0.01f) {
                    val pivotX = px(0.46f)
                    val pivotY = py(0.45f)
                    withTransform({
                        scale(
                            scaleX = 0.78f + 0.22f * te.coerceAtMost(1.08f),
                            scaleY = te.coerceAtLeast(0.05f),
                            pivot = Offset(pivotX, pivotY)
                        )
                    }) {
                        val thumbPath = Path().apply {
                            // 从左侧虎口优雅弯曲向上直立，线条如 iOS/现代扁平3D 图标般自然顺滑
                            moveTo(px(0.34f), py(0.47f))
                            cubicTo(px(0.39f), py(0.40f), px(0.43f), py(0.28f), px(0.45f), py(0.16f))
                            cubicTo(px(0.46f), py(0.08f), px(0.575f), py(0.08f), px(0.585f), py(0.175f))
                            cubicTo(px(0.595f), py(0.255f), px(0.56f), py(0.345f), px(0.545f), py(0.43f))
                            lineTo(px(0.34f), py(0.47f))
                            close()
                        }
                        drawPath(
                            path = thumbPath,
                            brush = Brush.verticalGradient(
                                listOf(Color(0xFFFFE58F), Color(0xFFFFC14E), Color(0xFFFFA52E)),
                                startY = py(0.09f),
                                endY = py(0.47f)
                            ),
                            alpha = thumbAlpha
                        )
                        // 指肚柔和高光曲线
                        drawLine(
                            color = Color.White.copy(alpha = 0.62f * thumbAlpha),
                            start = Offset(px(0.485f), py(0.27f)),
                            end = Offset(px(0.50f), py(0.165f)),
                            strokeWidth = (iconBox * 0.024f).coerceAtLeast(1.5f),
                            cap = StrokeCap.Round
                        )
                    }
                }

                // B. 流畅一体手掌背（与四指协调过渡）
                val palmPath = Path().apply {
                    moveTo(px(0.34f), py(0.45f))
                    cubicTo(px(0.36f), py(0.42f), px(0.52f), py(0.40f), px(0.68f), py(0.41f))
                    lineTo(px(0.68f), py(0.81f))
                    lineTo(px(0.39f), py(0.81f))
                    cubicTo(px(0.35f), py(0.81f), px(0.335f), py(0.77f), px(0.335f), py(0.73f))
                    lineTo(px(0.335f), py(0.48f))
                    close()
                }
                drawPath(
                    path = palmPath,
                    brush = Brush.linearGradient(
                        listOf(Color(0xFFFFD873), Color(0xFFFFAE36), Color(0xFFF58D18)),
                        start = Offset(px(0.34f), py(0.42f)),
                        end = Offset(px(0.76f), py(0.82f))
                    )
                )

                // C. 独立立体四指卷握胶囊（上宽下收、自然错落圆润，摆脱呆板方框感）
                val fingers = listOf(
                    Triple(0.408f, 0.495f, 0.825f), // 食指（最宽舒）
                    Triple(0.508f, 0.595f, 0.805f), // 中指
                    Triple(0.608f, 0.695f, 0.775f), // 无名指
                    Triple(0.708f, 0.795f, 0.730f)  // 小指（略短收窄）
                )
                fingers.forEachIndexed { idx, (yTop, yBot, xEnd) ->
                    val fLeft = px(0.575f)
                    val fWidth = px(xEnd) - fLeft
                    val fTop = py(yTop)
                    val fHeight = py(yBot) - fTop
                    val fCorner = fHeight / 2f
                    // 底部轻阴影让层叠指节更具立体呼吸感
                    drawRoundRect(
                        color = Color(0xFFDD6B08).copy(alpha = 0.22f),
                        topLeft = Offset(fLeft, fTop + 1.4.dp.toPx()),
                        size = Size(fWidth, fHeight),
                        cornerRadius = CornerRadius(fCorner, fCorner)
                    )
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            listOf(
                                if (idx == 0) Color(0xFFFFDA7B) else Color(0xFFFFCE66),
                                Color(0xFFFFB242)
                            ),
                            startX = fLeft,
                            endX = fLeft + fWidth
                        ),
                        topLeft = Offset(fLeft, fTop),
                        size = Size(fWidth, fHeight),
                        cornerRadius = CornerRadius(fCorner, fCorner)
                    )
                    // 指节迎光面柔和反光线
                    drawLine(
                        color = Color.White.copy(alpha = 0.38f),
                        start = Offset(fLeft + fWidth * 0.22f, fTop + fHeight * 0.26f),
                        end = Offset(fLeft + fWidth * 0.68f, fTop + fHeight * 0.26f),
                        strokeWidth = (fHeight * 0.14f).coerceAtLeast(1f),
                        cap = StrokeCap.Round
                    )
                }

                // D. 现代医疗蓝圆润袖口（带精致小银扣与柔和高光边缘）
                val cuffLeft = px(0.165f)
                val cuffTop = py(0.455f)
                val cuffW = iconBox * 0.148f
                val cuffH = iconBox * 0.365f
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF4BA3FF), Color(0xFF1677FF), Color(0xFF0E5AD6)),
                        startY = cuffTop,
                        endY = cuffTop + cuffH
                    ),
                    topLeft = Offset(cuffLeft, cuffTop),
                    size = Size(cuffW, cuffH),
                    cornerRadius = CornerRadius(cuffW * 0.45f, cuffW * 0.45f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f),
                    radius = cuffW * 0.18f,
                    center = Offset(cuffLeft + cuffW * 0.5f, cuffTop + cuffH * 0.74f)
                )
            }
        }
    }
}
