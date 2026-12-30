package com.imm.yongyaotixing.ui.alarm

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imm.yongyaotixing.alarm.ReminderPlan
import com.imm.yongyaotixing.alarm.countdownText
import com.imm.yongyaotixing.ui.components.BorderedActionButton
import com.imm.yongyaotixing.ui.components.PrimaryActionButton
import com.imm.yongyaotixing.ui.components.bouncyClickable
import com.imm.yongyaotixing.ui.theme.AppColors
import com.imm.yongyaotixing.ui.theme.Springs

private val Ink = Color(0xFF162B49)
private val Secondary = Color(0xFF556B86)
private val ScreenBackground = Brush.verticalGradient(listOf(Color(0xFFDFEDFF), Color(0xFFF1F7FF), Color.White))
private val CardBackground = Brush.verticalGradient(listOf(Color(0xFFEAF4FF), Color(0xFFFCFDFF), Color.White))

internal val PillShadowPadStart = 8.dp
internal val PillShadowPadEnd = 8.dp
internal val PillShadowPadTop = 6.dp
internal val PillShadowPadBottom = 14.dp

@Composable
internal fun CountdownPill(plan: ReminderPlan, seconds: Int?, modifier: Modifier = Modifier) {
    val appearScale = remember { Animatable(0.72f) }
    val appearAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appearAlpha.animateTo(1f, tween(160))
    }
    LaunchedEffect(Unit) {
        appearScale.animateTo(1f, Springs.pop())
    }
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = appearScale.value
                scaleY = appearScale.value
                alpha = appearAlpha.value
            }
            .padding(
                start = PillShadowPadStart,
                end = PillShadowPadEnd,
                top = PillShadowPadTop,
                bottom = PillShadowPadBottom
            )
            .shadow(
                elevation = 6.dp,
                shape = CircleShape,
                ambientColor = Color(0x240D3B8E),
                spotColor = Color(0x420D3B8E)
            )
            .background(AppColors.PrimaryAction, CircleShape)
            .border(0.7.dp, Color.White.copy(alpha = 0.28f), CircleShape)
            .heightIn(min = 46.dp)
            .padding(start = 7.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CapsuleArt(32.dp, remaining = seconds?.let { it * 1000f / plan.leadMillis.coerceAtLeast(1L) })
        Text(
            text = seconds?.let(::countdownText) ?: "该吃药",
            color = AppColors.OnPrimaryAction, fontSize = 17.5.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ReminderScreen(
    plan: ReminderPlan,
    fullScreen: Boolean,
    seconds: Int?,
    onAction: () -> Unit,
    onCollapse: () -> Unit,
    onClose: (() -> Unit)? = null,
    cardModifier: Modifier = Modifier
) {
    val reveal = remember { Animatable(if (fullScreen) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (fullScreen) reveal.animateTo(1f, tween(240, easing = LinearOutSlowInEasing))
    }
    val frame = if (fullScreen) Modifier.fillMaxSize().background(ScreenBackground)
        .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout))
        .padding(horizontal = 26.dp, vertical = 16.dp)
    else Modifier.widthIn(max = 364.dp).padding(horizontal = 16.dp, vertical = 12.dp)
    BoxWithConstraints(frame) {
        val artSize = if (fullScreen) minOf(268.dp, maxHeight * 0.32f, maxWidth * 0.82f)
            else minOf(144.dp, maxHeight * 0.21f)
        val surface = if (fullScreen) Modifier.fillMaxWidth().heightIn(min = (maxHeight - 70.dp).coerceAtLeast(0.dp))
            else Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 22.dp)
        val card = if (fullScreen) Modifier.fillMaxSize().graphicsLayer {
            alpha = reveal.value
            translationY = 12.dp.toPx() * (1f - reveal.value)
        } else cardModifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(CardBackground)
        Column(
            modifier = card.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!fullScreen && onClose != null) {
                Row(
                    modifier = Modifier.align(Alignment.End).padding(top = 6.dp, end = 16.dp)
                        .semantics { role = Role.Button }
                        .bouncyClickable(onClick = onClose)
                        .padding(vertical = 8.dp)
                        .background(AppColors.SecondaryAction.copy(alpha = 0.8f), CircleShape)
                        .border(1.dp, Secondary.copy(alpha = 0.24f), CircleShape)
                        .heightIn(min = 32.dp)
                        .padding(start = 9.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = Secondary)
                    Text("关闭悬浮窗", fontSize = 13.sp, lineHeight = 18.sp, color = Secondary)
                }
            }
            Column(
                modifier = surface,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (fullScreen) Spacer(Modifier.weight(1f))
                CapsuleArt(artSize)
                Spacer(Modifier.height(if (fullScreen) 20.dp else 10.dp))
                if (seconds != null) {
                    Text(
                        text = buildAnnotatedString {
                            append("距您计划 ")
                            withStyle(SpanStyle(color = Ink, fontWeight = FontWeight.SemiBold)) {
                                append(plan.slot.formattedTime())
                            }
                            append(" 的用药时间还剩")
                        },
                        fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp,
                        color = Secondary, textAlign = TextAlign.Center,
                        style = TextStyle(lineBreak = LineBreak.Heading, fontFeatureSettings = "tnum")
                    )
                    Spacer(Modifier.height(8.dp))
                    CountdownReading(seconds)
                } else {
                    Text(
                        plan.slot.formattedTime(), color = Ink,
                        fontSize = if (fullScreen) 62.sp else 48.sp,
                        letterSpacing = (-1).sp, fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "该吃药啦", fontSize = if (fullScreen) 27.sp else 23.sp,
                        color = Ink, letterSpacing = 1.sp, fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(28.dp))
                if (fullScreen) Spacer(Modifier.weight(1f))
                ReminderActions(fullScreen, onAction, onCollapse)
            }
            if (fullScreen) {
                Spacer(Modifier.height(18.dp))
                Box(
                    modifier = Modifier.size(52.dp).bouncyClickable(onClick = onCollapse)
                        .background(AppColors.SecondaryAction, CircleShape)
                        .border(0.7.dp, AppColors.SecondaryActionBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, "收起为悬浮球", tint = AppColors.OnSecondaryAction)
                }
            }
        }
    }
}

/** 数字固定宽度，单位沿基线缩小，倒计时时不来回跳动。 */
@Composable
private fun CountdownReading(seconds: Int) {
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val available = with(LocalDensity.current) { maxWidth.toSp().value }
        val numberSize = minOf(44f, available / 4.1f)
        val unit = SpanStyle(
            color = Secondary, fontSize = (numberSize * 0.42f).sp,
            fontWeight = FontWeight.Normal, letterSpacing = 0.sp
        )
        Text(
            text = buildAnnotatedString {
                append((seconds / 60).toString())
                withStyle(unit) { append(" 分 ") }
                append((seconds % 60).toString().padStart(2, '0'))
                withStyle(unit) { append(" 秒") }
            },
            style = TextStyle(
                color = Ink, fontWeight = FontWeight.Medium, fontSize = numberSize.sp,
                letterSpacing = (-0.6).sp, fontFeatureSettings = "tnum"
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun ReminderActions(
    fullScreen: Boolean, onAction: () -> Unit, onCollapse: () -> Unit
) {
    @Composable
    fun OpenButton(modifier: Modifier) {
        PrimaryActionButton(
            text = "去吃药", onClick = onAction,
            modifier = modifier, height = if (fullScreen) 62.dp else 56.dp,
            cornerRadius = 18.dp,
            fontSize = if (fullScreen) 20.sp else 18.sp, fontWeight = FontWeight.Medium
        )
    }
    if (fullScreen) {
        OpenButton(Modifier.fillMaxWidth())
        return
    }
    @Composable
    fun CollapseButton(modifier: Modifier) {
        BorderedActionButton(
            text = "收起", onClick = onCollapse, modifier = modifier,
            height = 56.dp, cornerRadius = 18.dp, fontSize = 17.sp, fontWeight = FontWeight.Medium
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 196.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OpenButton(Modifier.fillMaxWidth())
                CollapseButton(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CollapseButton(Modifier.weight(1f))
                OpenButton(Modifier.weight(1.65f))
            }
        }
    }
}

/**
 * 同一颗药丸在悬浮球内显示剩余进度，在展开岛/全屏页呈现。
 * 采用与 App 图标一致的红蓝立体胶囊，全程单向顺时针 360° 丝滑旋转，并在「红蓝胶囊 ↔ 立体刻痕圆药丸」之间无缝衔接变形。
 */
@Composable
internal fun CapsuleArt(
    diameter: Dp,
    remaining: Float? = null,
    ringOnLightSurface: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "capsule")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "reminderMorph"
    )
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (remaining == null) pulse.animateTo(1f, tween(560, easing = LinearOutSlowInEasing))
    }
    Canvas(Modifier.size(diameter)) {
        val d = size.minDimension
        val t = phase.value
        if (remaining != null) {
            if (ringOnLightSurface) {
                val ringStroke = 2.6.dp.toPx()
                drawCircle(Color(0xFFEFF6FF), d * 0.38f)
                drawCircle(Color(0xFFD9E9FF), d * 0.44f, style = Stroke(ringStroke))
                drawArc(
                    brush = Brush.linearGradient(listOf(Color(0xFF60A5FA), AppColors.PrimaryAction)),
                    startAngle = -90f,
                    sweepAngle = 360f * remaining.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(d * 0.06f, d * 0.06f),
                    size = Size(d * 0.88f, d * 0.88f),
                    style = Stroke(ringStroke, cap = StrokeCap.Round)
                )
            } else {
                drawCircle(Color(0xFFEAF2FF), d * 0.38f)
                drawCircle(Color.White.copy(alpha = 0.32f), d * 0.46f, style = Stroke(2.dp.toPx()))
                drawArc(
                    Color.White, -90f, 360f * remaining.coerceIn(0f, 1f), false,
                    topLeft = Offset(d * 0.04f, d * 0.04f), size = Size(d * 0.92f, d * 0.92f),
                    style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        } else {
            drawCircle(Brush.radialGradient(listOf(Color(0xFFBFDFFF), Color(0x00CDE4FF))), d / 2f)
            drawCircle(Color(0x80FFFFFF), d * 0.35f)
            drawCircle(Color.White, d * 0.35f, style = Stroke(1.dp.toPx()))
            drawCircle(
                Color(0xFF8BC1FF).copy(alpha = 0.62f * (1f - pulse.value)),
                d * (0.36f + pulse.value * 0.13f),
                style = Stroke(1.2.dp.toPx())
            )
        }

        fun smoothStep(x: Float): Float {
            val c = x.coerceIn(0f, 1f)
            return c * c * (3f - 2f * c)
        }

        // 两段顺时针 180° 加速转场与缓慢巡航叠加，完整一圈 360° 起止角度与角速度完全连续不回摆
        val spin1 = smoothStep((t - 0.30f) / 0.20f)
        val spin2 = smoothStep((t - 0.80f) / 0.20f)
        val morph = if (t < 0.50f) spin1 else 1f - spin2
        val angle = -42f + t * 72f + (spin1 + spin2) * 144f
        val morphScale = 1f - 0.05f * kotlin.math.sin(morph * kotlin.math.PI).toFloat()

        val capW = d * 0.58f
        val capH = capW / 2.1f
        val pillD = d * 0.44f
        val w = (capW + (pillD - capW) * morph) * morphScale
        val h = (capH + (pillD - capH) * morph) * morphScale
        val origin = Offset(center.x - w / 2f, center.y - h / 2f)
        val bounds = Size(w, h)
        val corner = CornerRadius(h / 2f)

        // 投影始终在屏幕空间朝正下方偏移，不随药丸旋转翻到上方
        withTransform({
            translate(top = d * 0.045f)
            rotate(angle, pivot = center)
        }) {
            drawRoundRect(Color(0x220F172A), origin, bounds, corner)
        }

        rotate(angle) {
            if (morph in 0.02f..0.98f) {
                drawRoundRect(Color(0xFFF3F7FF).copy(alpha = 0.92f), origin, bounds, corner)
            }

            val capsuleAlpha = (1f - smoothStep((morph - 0.12f) / 0.72f)).coerceIn(0f, 1f)
            if (capsuleAlpha > 0.01f) {
                fun capFill(colors: List<Color>) = Brush.verticalGradient(
                    colors.map { it.copy(alpha = it.alpha * capsuleAlpha) },
                    origin.y,
                    origin.y + h
                )
                // 左半珊瑚红柱体
                drawRoundRect(
                    brush = capFill(
                        listOf(
                            Color(0xFFFF8585),
                            Color(0xFFF44343),
                            Color(0xFFDC2626),
                            Color(0xFF991B1B)
                        )
                    ),
                    topLeft = origin,
                    size = bounds,
                    cornerRadius = corner
                )
                // 蓝帽遮挡产生的微弱中缝阴影
                drawRect(
                    color = Color(0x42450A0A).copy(alpha = 0.26f * capsuleAlpha),
                    topLeft = Offset(center.x - w * 0.045f, origin.y),
                    size = Size(w * 0.045f, h)
                )
                // 右半电光蓝套帽（略微外扩形成立体台阶）
                val capOrigin = origin - Offset(w * 0.01f, h * 0.02f)
                val capBounds = Size(w * 1.01f, h * 1.04f)
                val capCorner = CornerRadius(capBounds.height / 2f)
                clipRect(left = center.x - w * 0.01f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(
                                Color(0xFF7CC2FF),
                                Color(0xFF2E93FF),
                                Color(0xFF1684FC),
                                Color(0xFF0846A6)
                            ).map { it.copy(alpha = it.alpha * capsuleAlpha) },
                            capOrigin.y,
                            capOrigin.y + capBounds.height
                        ),
                        topLeft = capOrigin,
                        size = capBounds,
                        cornerRadius = capCorner
                    )
                }
                // 套帽反光边、顶部顺滑高光带与右端晶点
                drawLine(
                    color = Color.White.copy(alpha = 0.28f * capsuleAlpha),
                    start = Offset(center.x, capOrigin.y + capBounds.height * 0.08f),
                    end = Offset(center.x, capOrigin.y + capBounds.height * 0.92f),
                    strokeWidth = (w * 0.025f).coerceAtLeast(1f)
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.65f * capsuleAlpha),
                    start = origin + Offset(w * 0.16f, h * 0.22f),
                    end = origin + Offset(w * 0.78f, h * 0.22f),
                    strokeWidth = h * 0.12f,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.55f * capsuleAlpha),
                    radius = h * 0.07f,
                    center = Offset(origin.x + w * 0.87f, origin.y + h * 0.26f)
                )
            }

            val pillAlpha = smoothStep((morph - 0.08f) / 0.74f).coerceIn(0f, 1f)
            if (pillAlpha > 0.01f) {
                val tabletRim = Brush.verticalGradient(
                    listOf(
                        Color(0xFF7CC2FF).copy(alpha = pillAlpha),
                        Color(0xFF2E93FF).copy(alpha = pillAlpha),
                        Color(0xFF0D5BD9).copy(alpha = pillAlpha)
                    ),
                    origin.y,
                    origin.y + h
                )
                val tabletDome = Brush.verticalGradient(
                    listOf(
                        Color(0xFFFFFFFF).copy(alpha = pillAlpha),
                        Color(0xFFF3F8FF).copy(alpha = pillAlpha),
                        Color(0xFFD6E7FF).copy(alpha = pillAlpha)
                    ),
                    origin.y,
                    origin.y + h
                )
                drawRoundRect(tabletRim, origin, bounds, corner)
                val inset = w * 0.09f
                val innerOrigin = origin + Offset(inset, inset)
                val innerSize = Size((w - inset * 2f).coerceAtLeast(1f), (h - inset * 2f).coerceAtLeast(1f))
                drawRoundRect(tabletDome, innerOrigin, innerSize, CornerRadius(innerSize.height / 2f))

                // 药片中间刻痕与亮边
                val scorePad = w * 0.20f
                val grooveOffset = (h * 0.045f).coerceAtLeast(1f)
                drawLine(
                    color = Color(0xFF2459A6).copy(alpha = 0.38f * pillAlpha),
                    start = Offset(origin.x + scorePad, center.y - grooveOffset * 0.4f),
                    end = Offset(origin.x + w - scorePad, center.y - grooveOffset * 0.4f),
                    strokeWidth = (h * 0.075f).coerceAtLeast(1.4f),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.85f * pillAlpha),
                    start = Offset(origin.x + scorePad, center.y + grooveOffset),
                    end = Offset(origin.x + w - scorePad, center.y + grooveOffset),
                    strokeWidth = (h * 0.055f).coerceAtLeast(1f),
                    cap = StrokeCap.Round
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.72f * pillAlpha),
                    startAngle = -140f,
                    sweepAngle = 82f,
                    useCenter = false,
                    topLeft = origin + Offset(w * 0.16f, h * 0.16f),
                    size = Size(w * 0.68f, h * 0.68f),
                    style = Stroke(width = (h * 0.08f).coerceAtLeast(1.4f), cap = StrokeCap.Round)
                )
            }
        }
    }
}
