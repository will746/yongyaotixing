package com.imm.yongyaotixing.ui.complete

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imm.yongyaotixing.data.model.CompletedDose
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.ui.components.MedicationPackageIcon
import com.imm.yongyaotixing.ui.components.PrimaryActionButton
import com.imm.yongyaotixing.ui.components.ThumbsUpRewardSvg
import com.imm.yongyaotixing.ui.theme.AppColors
import com.imm.yongyaotixing.ui.theme.Springs

private val CompactSize = 48.dp
private val ConfirmHeight = 54.dp
private val RewardPose.center get() = Offset(x, y)

@Composable
internal fun CompleteScreen(dose: CompletedDose, onReset: () -> Unit) {
    var rewardShown by remember { mutableStateOf(false) }
    val travel = animateFloatAsState(
        targetValue = if (rewardShown) 1f else 0f,
        animationSpec = tween(durationMillis = 820, delayMillis = 240, easing = FastOutSlowInEasing),
        label = "rewardToHeader"
    )
    val showRecords by remember { derivedStateOf { travel.value >= 0.98f } }
    val list = rememberLazyListState()
    var burst by remember { mutableStateOf<RewardBurst?>(null) }
    val pop = remember { Animatable(1f) }
    LaunchedEffect(burst) {
        if (burst != null) {
            pop.snapTo(0.91f)
            pop.animateTo(1f, Springs.pop())
        }
    }

    Box(Modifier.fillMaxSize().background(AppColors.PageBg)
        .pointerInput(Unit) { detectTapGestures(onTap = {}) }) {
        BoxWithConstraints(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            val initialSize = minOf(208.dp, maxWidth, maxHeight).coerceAtLeast(1.dp)
            val density = LocalDensity.current
            val heroSize = (maxHeight * 0.10f).coerceIn(68.dp, 80.dp)
            val bounds = remember(constraints, density, heroSize, initialSize) {
                with(density) {
                    RewardBounds(
                        constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(),
                        initialSize.toPx(), heroSize.toPx(), CompactSize.toPx()
                    )
                }
            }
            // 图标固定停靠在顶部居中位置，滚动列表时不发生歪斜位移。
            fun pose() = bounds.pose(travel.value, 0f)
            fun celebrate() { burst = RewardBurst(pose().center) }
            Box(Modifier.fillMaxSize().pointerInput(bounds) {
                detectTapGestures { tap ->
                    val thumb = pose()
                    if ((tap - thumb.center).getDistance() <= thumb.size / 2f) celebrate()
                }
            }) {
                CompletedDoseList(dose, list, this@BoxWithConstraints.constraints, heroSize, showRecords, onReset)
                ThumbsUpRewardSvg(
                    size = initialSize,
                    modifier = Modifier.graphicsLayer {
                        val thumb = pose()
                        translationX = thumb.center.x - size.width / 2f
                        translationY = thumb.center.y - size.height / 2f
                        scaleX = thumb.size / size.width * pop.value
                        scaleY = scaleX
                    }.semantics {
                        role = Role.Button
                        contentDescription = "点赞庆祝"
                        onClick("放彩带") {
                            celebrate()
                            true
                        }
                    },
                    onRewardShown = { rewardShown = true }
                )
            }
            burst?.let { event ->
                key(event) { RewardConfetti(event.center) { burst = null } }
            }
        }
    }
}

// 只在初次布局或窗口、字体变化时读取紧凑高度，避免滚动时改变行高。
private fun LazyListState.measureSpacing(rowCount: Int, maxStep: Int): CompletionListSpacing? {
    val info = layoutInfo
    val items = info.visibleItemsInfo
    if (items.isEmpty()) return null
    if (items.size < info.totalItemsCount) return CompletionListSpacing()
    val spareHeight = info.viewportSize.height - items.sumOf { it.size }
    return completionSpacingPx(spareHeight, rowCount, maxStep)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompletedDoseList(
    dose: CompletedDose,
    list: LazyListState,
    constraints: Constraints,
    heroSize: Dp,
    visible: Boolean,
    onReset: () -> Unit
) {
    val density = LocalDensity.current
    // 补服后仍将新记录放在前面，整个时段共用一份清单。
    val medications = remember(dose) {
        if (dose.previouslyTakenIds.isEmpty()) dose.medications
        else dose.newlyTakenMedications + dose.previouslyTakenMedications
    }
    var spacing by remember(dose, constraints, density.density, density.fontScale) {
        mutableStateOf<CompletionListSpacing?>(null)
    }
    val rowPadding = with(density) { (spacing?.rowPadding ?: 0).toDp() }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) reveal.animateTo(1f, tween(260, easing = LinearOutSlowInEasing))
    }
    val semantics = if (visible) Modifier else Modifier.clearAndSetSemantics { }
    Column(Modifier.fillMaxSize().then(semantics).graphicsLayer {
        alpha = reveal.value
        translationY = (1f - reveal.value) * 8.dp.toPx()
    }) {
        // 顶部点赞图标 + 居中标题与副标题固定不动，长列表仅在中部视口内滑动，避免滚动时错位。
        Spacer(Modifier.height(heroSize))
        Spacer(Modifier.height(8.dp))
        CompletionTitle(dose)
        Spacer(Modifier.height(4.dp))
        val subtitleText = if (medications.isEmpty()) "本次用药已核对" else "给认真照顾自己的你点个赞！"
        Text(
            text = subtitleText,
            modifier = Modifier.fillMaxWidth(),
            fontSize = 15.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Center,
            color = Color(0xFF52647B)
        )
        Spacer(Modifier.height(18.dp))

        Box(Modifier.fillMaxWidth().weight(1f)) {
            CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize().onGloballyPositioned {
                        if (spacing == null) {
                            val maxStep = with(density) { 10.dp.roundToPx() }
                            spacing = list.measureSpacing(medications.size, maxStep)
                        }
                    },
                    contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
                    userScrollEnabled = visible
                ) {
                    itemsIndexed(medications, key = { _, med -> med.id }) { index, med ->
                        TakenMedicationRow(
                            med,
                            first = index == 0,
                            last = index == medications.lastIndex,
                            extra = rowPadding
                        )
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(AppColors.PageBg, AppColors.PageBg.copy(alpha = 0f))))
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(AppColors.PageBg.copy(alpha = 0f), AppColors.PageBg)))
            )
        }
        Spacer(Modifier.height(16.dp))
        if (visible) {
            PrimaryActionButton(
                text = "好的", onClick = onReset, modifier = Modifier.fillMaxWidth(),
                height = ConfirmHeight, cornerRadius = 17.dp, fontSize = 17.sp
            )
        } else {
            Spacer(Modifier.height(ConfirmHeight))
        }
        // 与外层 10.dp 留白合计 24.dp，保持开场点赞的居中位置不变。
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun CompletionTitle(dose: CompletedDose) {
    val label = dose.slot.displayLabel().removeSuffix("用药")
    val status = if (dose.medications.isEmpty()) "本次无需服用" else "${label}用药已完成"
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = Color(0xFF1758C9), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)) {
                    append(dose.slot.formattedTime())
                }
                append("  ")
                append(status)
            },
            modifier = Modifier.semantics { heading() },
            fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, color = AppColors.InkDark
        )
    }
}

@Composable
private fun TakenMedicationRow(
    medication: Medication,
    first: Boolean,
    last: Boolean,
    extra: Dp
) {
    val top = if (first) 18.dp else 0.dp
    val bottom = if (last) 18.dp else 0.dp

    Row(
        modifier = Modifier.fillMaxWidth()
            .background(AppColors.CardBg, RoundedCornerShape(top, top, bottom, bottom))
            .padding(horizontal = 12.dp)
            .drawBehind {
                if (!first) drawLine(AppColors.CardBorder, Offset.Zero, Offset(size.width, 0f), 0.6.dp.toPx())
            }
            .padding(
                top = (if (first) 9.dp else 5.dp) + extra,
                bottom = (if (last) 9.dp else 5.dp) + extra
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MedicationPackageIcon(medication, size = 30.dp)
        Spacer(Modifier.width(9.dp))
        Text(
            text = medication.name, modifier = Modifier.weight(1f),
            fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium,
            color = AppColors.InkDark
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = medication.formattedDosage(), fontSize = 15.sp, lineHeight = 21.sp,
            fontWeight = FontWeight.SemiBold, color = Color(0xFF36557F)
        )
        Spacer(Modifier.width(7.dp))
        Icon(
            imageVector = Icons.Default.Check, contentDescription = null, tint = Color.White,
            modifier = Modifier.size(16.dp).background(Color(0xFF16805D), CircleShape).padding(2.dp)
        )
    }
}
