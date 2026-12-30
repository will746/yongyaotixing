package com.imm.yongyaotixing.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 首页未配置态独立空布局组件：
 * 内置纯 Canvas 矢量绘制的吃药提醒动效插画（扩散提醒波纹 + 悬浮时钟表盘 + 摇铃声波 + 悬浮双色胶囊 + 闪烁星光），
 * 根据当前缺少「服药时间」或「用药方案」动态展示对应文案与直达配置按钮。
 */
@Composable
fun HomeMedicationEmptyState(
    hasSlots: Boolean,
    hasMedications: Boolean,
    onAddSlot: () -> Unit,
    onOpenMedications: () -> Unit,
    onOpenReminders: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = true
) {
    val title = when {
        !hasSlots || !hasMedications -> "暂无用药方案"
        else -> "当前时段暂无用药"
    }
    val subtitle = when {
        !hasSlots || !hasMedications -> "添加用药方案并配置服药时间"
        else -> "为药品勾选时段后自动显示"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MedicationReminderAnimatedCanvas(
            size = 196.dp,
            isActive = isActive
        )

        Spacer(Modifier.height(14.dp))

        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = AppColors.InkDark,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = subtitle,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = AppColors.MutedSlate,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 280.dp)
        )

        Spacer(Modifier.height(26.dp))

        PrimaryActionButton(
            text = "添加用药方案",
            leadingIcon = Icons.Default.Add,
            onClick = onOpenMedications,
            modifier = Modifier.widthIn(max = 240.dp).fillMaxWidth(),
            height = 48.dp,
            cornerRadius = 24.dp,
            fontSize = 15.sp
        )
    }
}

/**
 * 纯 Canvas 矢量动画组件：吃药提醒 SVG 风格动态插画
 * - 柔和径向光晕 + 双层交错扩散提醒波纹
 * - 悬浮动态时钟表盘（平滑走针 + 底部联动投影）
 * - 右上角周期轻摇提醒铃铛 + 声波弧线
 * - 右下角错相悬浮双色药丸胶囊 + 闪烁四角星光
 */
@Composable
fun MedicationReminderAnimatedCanvas(
    modifier: Modifier = Modifier,
    size: Dp = 196.dp,
    isActive: Boolean = true
) {
    // 当首页被上层页面（设置/配药/日历）覆盖时彻底停止无限动画，避免后台 120Hz 重绘抢占主线程与 GPU；
    // 活跃时也仅保留 State<Float> 引用并在 Canvas 绘制阶段读 .value，全程零 Composable 重组。
    val staticZero = remember { mutableFloatStateOf(0f) }
    val bobPhaseState: State<Float>
    val ripplePhaseState: State<Float>
    val bellPhaseState: State<Float>
    val minuteSweepDegState: State<Float>

    if (isActive) {
        val infinite = rememberInfiniteTransition(label = "medEmptyVectorAnim")
        bobPhaseState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "bobPhase"
        )
        ripplePhaseState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ripplePhase"
        )
        bellPhaseState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "bellPhase"
        )
        minuteSweepDegState = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "minuteSweepDeg"
        )
    } else {
        bobPhaseState = staticZero
        ripplePhaseState = staticZero
        bellPhaseState = staticZero
        minuteSweepDegState = staticZero
    }

    Canvas(modifier = modifier.size(size)) {
        val bobPhase = bobPhaseState.value
        val ripplePhase = ripplePhaseState.value
        val bellPhase = bellPhaseState.value
        val minuteSweepDeg = minuteSweepDegState.value
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.50f
        val baseCy = h * 0.50f

        // 时钟、右上响铃与左下胶囊采用同一套平滑浮沉节奏，形成协调的整体悬浮感
        val floatOffset = sin(bobPhase) * (h * 0.024f)
        val clockCy = baseCy + floatOffset

        // 1. 柔和淡蓝径向背景光晕
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0x281677FF),
                    Color(0x0E1677FF),
                    Color.Transparent
                ),
                center = Offset(cx, baseCy),
                radius = w * 0.45f
            ),
            radius = w * 0.45f,
            center = Offset(cx, baseCy)
        )

        // 2. 双层交错扩散提醒波纹
        val minRingR = w * 0.245f
        val maxRingR = w * 0.445f
        for (i in 0..1) {
            val p = (ripplePhase + i * 0.5f) % 1f
            val eased = 1f - (1f - p) * (1f - p)
            val radius = minRingR + (maxRingR - minRingR) * eased
            val ringAlpha = ((1f - p) * (1f - p) * 0.24f).coerceIn(0f, 1f)
            drawCircle(
                color = AppColors.PrimaryBlue.copy(alpha = ringAlpha),
                radius = radius,
                center = Offset(cx, clockCy),
                style = Stroke(width = 1.5.dp.toPx())
            )
        }

        // 3. 底部柔和悬浮投影（随整体上下浮动反向缩放）
        val floatRatio = (sin(bobPhase) + 1f) * 0.5f // 0=最高, 1=最低
        val shadowW = w * (0.34f + 0.045f * floatRatio)
        val shadowH = h * (0.046f + 0.008f * floatRatio)
        drawOval(
            color = Color(0xFF94A8C8).copy(alpha = 0.13f + 0.07f * floatRatio),
            topLeft = Offset(cx - shadowW / 2f, h * 0.855f - shadowH / 2f),
            size = Size(shadowW, shadowH)
        )

        // 4. 中心悬浮吃药时钟表盘
        val dialR = w * 0.235f
        drawCircle(
            color = Color(0x141677FF),
            radius = dialR + 3.dp.toPx(),
            center = Offset(cx, clockCy + 2.dp.toPx())
        )
        drawCircle(
            color = Color.White,
            radius = dialR,
            center = Offset(cx, clockCy)
        )
        drawCircle(
            color = Color(0xFFDCE7FA),
            radius = dialR,
            center = Offset(cx, clockCy),
            style = Stroke(width = 2.dp.toPx())
        )
        drawCircle(
            color = Color(0xFFF6F9FF),
            radius = dialR * 0.84f,
            center = Offset(cx, clockCy)
        )

        // 12 / 3 / 6 / 9 四个精致主刻度
        val tickStroke = 2.dp.toPx()
        for (k in 0 until 4) {
            val angle = k * 90.0 * PI / 180.0
            val rIn = dialR * 0.65f
            val rOut = dialR * 0.78f
            drawLine(
                color = if (k == 0) AppColors.PrimaryBlue else Color(0xFFBAC8DF),
                start = Offset(cx + (cos(angle) * rIn).toFloat(), clockCy + (sin(angle) * rIn).toFloat()),
                end = Offset(cx + (cos(angle) * rOut).toFloat(), clockCy + (sin(angle) * rOut).toFloat()),
                strokeWidth = tickStroke,
                cap = StrokeCap.Round
            )
        }

        // 时针固定指向 10 点方向不动，仅分针平滑转圈
        val hourAngleRad = -150.0 * PI / 180.0
        val hourLen = dialR * 0.38f
        drawLine(
            color = AppColors.InkDark,
            start = Offset(cx, clockCy),
            end = Offset(
                cx + (cos(hourAngleRad) * hourLen).toFloat(),
                clockCy + (sin(hourAngleRad) * hourLen).toFloat()
            ),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )

        // 分针（主蓝持续平滑转圈）
        val minAngleRad = (-90.0 + minuteSweepDeg) * PI / 180.0
        val minLen = dialR * 0.56f
        drawLine(
            color = AppColors.PrimaryBlue,
            start = Offset(cx, clockCy),
            end = Offset(
                cx + (cos(minAngleRad) * minLen).toFloat(),
                clockCy + (sin(minAngleRad) * minLen).toFloat()
            ),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round
        )

        // 中心轴圆点
        drawCircle(color = AppColors.PrimaryBlue, radius = 3.6.dp.toPx(), center = Offset(cx, clockCy))
        drawCircle(color = Color.White, radius = 1.5.dp.toPx(), center = Offset(cx, clockCy))

        // 5. 右上角更外延的响铃徽章 + 精致摇铃声波弧（随时钟同步上下悬浮）
        val bellCx = cx + dialR * 1.02f
        val bellCy = clockCy - dialR * 0.94f
        val bellBadgeR = w * 0.092f
        val isRinging = bellPhase < 0.36f
        val ringT = if (isRinging) bellPhase / 0.36f else 0f
        val bellSwingDeg = if (isRinging) {
            (sin(ringT * 4f * PI) * (1f - ringT * 0.4f) * 14.0).toFloat()
        } else 0f

        // 徽章柔和蓝影 + 白边 + 蓝渐变底圆
        drawCircle(
            color = Color(0x1C1677FF),
            radius = bellBadgeR + 3.dp.toPx(),
            center = Offset(bellCx, bellCy + 1.5.dp.toPx())
        )
        drawCircle(
            color = Color.White,
            radius = bellBadgeR + 2.2.dp.toPx(),
            center = Offset(bellCx, bellCy)
        )
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF4E9EFF), AppColors.PrimaryBlue),
                start = Offset(bellCx - bellBadgeR, bellCy - bellBadgeR),
                end = Offset(bellCx + bellBadgeR, bellCy + bellBadgeR)
            ),
            radius = bellBadgeR,
            center = Offset(bellCx, bellCy)
        )

        // 精致矢量铃铛轮廓
        rotate(degrees = bellSwingDeg, pivot = Offset(bellCx, bellCy - bellBadgeR * 0.32f)) {
            val br = bellBadgeR * 0.48f
            val bellPath = Path().apply {
                moveTo(bellCx - br * 0.95f, bellCy + br * 0.46f)
                cubicTo(
                    bellCx - br * 0.72f, bellCy + br * 0.24f,
                    bellCx - br * 0.68f, bellCy - br * 0.62f,
                    bellCx, bellCy - br * 0.68f
                )
                cubicTo(
                    bellCx + br * 0.68f, bellCy - br * 0.62f,
                    bellCx + br * 0.72f, bellCy + br * 0.24f,
                    bellCx + br * 0.95f, bellCy + br * 0.46f
                )
                close()
            }
            drawPath(path = bellPath, color = Color.White)
            // 铃铛底部圆润下沿线 + 顶部小环 + 铃舌
            drawLine(
                color = Color.White,
                start = Offset(bellCx - br * 0.96f, bellCy + br * 0.46f),
                end = Offset(bellCx + br * 0.96f, bellCy + br * 0.46f),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(color = Color.White, radius = br * 0.16f, center = Offset(bellCx, bellCy - br * 0.78f))
            drawCircle(color = Color.White, radius = br * 0.21f, center = Offset(bellCx, bellCy + br * 0.74f))
        }

        // 右上外侧对称双层声波弧
        if (isRinging) {
            val waveAlpha = (sin(ringT * PI).toFloat() * 0.80f).coerceIn(0f, 1f)
            val waveR1 = bellBadgeR * 1.38f
            val waveR2 = bellBadgeR * 1.72f
            drawArc(
                color = AppColors.PrimaryBlue.copy(alpha = waveAlpha),
                startAngle = -64f,
                sweepAngle = 52f,
                useCenter = false,
                topLeft = Offset(bellCx - waveR1, bellCy - waveR1),
                size = Size(waveR1 * 2f, waveR1 * 2f),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = AppColors.PrimaryBlue.copy(alpha = waveAlpha * 0.50f),
                startAngle = -58f,
                sweepAngle = 40f,
                useCenter = false,
                topLeft = Offset(bellCx - waveR2, bellCy - waveR2),
                size = Size(waveR2 * 2f, waveR2 * 2f),
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // 6. 左下角双色药丸胶囊（与时钟严格同步上下悬浮，融为一个整体）
        val capCx = cx - dialR * 0.80f
        val capCy = clockCy + dialR * 0.66f
        val capW = w * 0.235f
        val capH = w * 0.115f
        val capR = capH / 2f

        rotate(degrees = -34f, pivot = Offset(capCx, capCy)) {
            val left = capCx - capW / 2f
            val top = capCy - capH / 2f

            drawRoundRect(
                color = Color(0x1E1677FF),
                topLeft = Offset(left, top + 2.5.dp.toPx()),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capR, capR)
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(left, top),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capR, capR)
            )

            val leftHalf = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = left,
                        top = top,
                        right = capCx,
                        bottom = top + capH,
                        topLeftCornerRadius = CornerRadius(capR, capR),
                        bottomLeftCornerRadius = CornerRadius(capR, capR)
                    )
                )
            }
            drawPath(
                path = leftHalf,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF4E9EFF), AppColors.PrimaryBlue),
                    start = Offset(left, top),
                    end = Offset(capCx, top + capH)
                )
            )

            drawRoundRect(
                color = AppColors.PrimaryBlue,
                topLeft = Offset(left, top),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capR, capR),
                style = Stroke(width = 1.8.dp.toPx(), join = StrokeJoin.Round)
            )

            drawLine(
                color = Color.White.copy(alpha = 0.68f),
                start = Offset(left + capW * 0.16f, top + capH * 0.28f),
                end = Offset(left + capW * 0.36f, top + capH * 0.28f),
                strokeWidth = 1.7.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // 7. 均衡分布的闪烁四角星光与微光点（避开左下胶囊与右上响铃）
        val twinkle1 = 0.45f + 0.55f * ((sin(bobPhase * 1.5f) + 1f) * 0.5f)
        val twinkle2 = 0.40f + 0.60f * ((cos(bobPhase * 1.5f + 0.8f) + 1f) * 0.5f)

        drawFourPointSparkle(
            center = Offset(w * 0.21f, h * 0.26f + floatOffset * 0.65f),
            radius = w * 0.036f * (0.82f + 0.22f * twinkle1),
            color = AppColors.PrimaryBlue.copy(alpha = 0.72f * twinkle1)
        )
        drawFourPointSparkle(
            center = Offset(w * 0.79f, h * 0.68f + floatOffset * 0.65f),
            radius = w * 0.030f * (0.82f + 0.22f * twinkle2),
            color = Color(0xFF60A5FA).copy(alpha = 0.78f * twinkle2)
        )
        drawCircle(
            color = Color(0xFF93C5FD).copy(alpha = 0.65f * twinkle2),
            radius = w * 0.013f,
            center = Offset(w * 0.82f, h * 0.50f + floatOffset * 0.5f)
        )
        drawCircle(
            color = Color(0xFFBFDBFE).copy(alpha = 0.85f * twinkle1),
            radius = w * 0.011f,
            center = Offset(w * 0.32f, h * 0.19f + floatOffset * 0.5f)
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    color: Color
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x, center.y, center.x + radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y + radius)
        quadraticTo(center.x, center.y, center.x - radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y - radius)
        close()
    }
    drawPath(path = path, color = color)
}

/**
 * 统一的全屏高度空布局背景板（供首页与时间轴共享）：
 * - 整屏高度纯白圆角背景板，边缘视觉语言 100% 统一
 * - 内部采用 3:7 黄金视觉重心上抬，避免纯数学居中显得偏低沉闷
 */
@Composable
fun FullScreenEmptyPanel(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    showBackgroundCard: Boolean = true,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    icon: @Composable BoxScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (showBackgroundCard) {
                    Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White)
                        .border(0.6.dp, AppColors.CardBorder, RoundedCornerShape(24.dp))
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(0.28f))

        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(if (showBackgroundCard) AppColors.SoftBlueBg else Color.White)
                .then(
                    if (showBackgroundCard) Modifier
                    else Modifier.border(0.8.dp, AppColors.CardBorder, CircleShape)
                ),
            contentAlignment = Alignment.Center,
            content = icon
        )

        Spacer(Modifier.height(14.dp))

        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = AppColors.InkDark,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = subtitle,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = AppColors.MutedSlate,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 272.dp)
        )

        if (!actionText.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.height(22.dp))
            PrimaryActionButton(
                text = actionText,
                leadingIcon = Icons.Default.Add,
                onClick = onAction,
                modifier = Modifier.width(204.dp),
                height = 46.dp,
                cornerRadius = 23.dp,
                fontSize = 14.5.sp
            )
        }

        Spacer(Modifier.weight(0.72f))
    }
}
