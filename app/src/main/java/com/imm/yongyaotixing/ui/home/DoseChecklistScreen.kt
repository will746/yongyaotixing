package com.imm.yongyaotixing.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imm.yongyaotixing.data.model.ChecklistSection
import com.imm.yongyaotixing.data.model.DailyChecklist
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.TakingProgress
import com.imm.yongyaotixing.ui.components.SlotCompletionSmileIcon
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.launch

private val TableLine = Color(0xFFE1E7F0)
private val TableMuted = Color(0xFF596880)
private val TableStatusGray = Color(0xFF8C95A6)
private val TableBlue = Color(0xFF1758C9)
private val TableGreen = Color(0xFF167556)
private val TableAmber = Color(0xFF844D13)

@Composable
internal fun ChecklistIcon() {
    Canvas(Modifier.size(17.dp)) {
        val d = size.width / 18f
        drawRoundRect(AppColors.PrimaryBlue, Offset(d, d), Size(16 * d, 16 * d), CornerRadius(4 * d))
        for (i in 0..2) {
            val y = (5 + 4 * i) * d
            drawCircle(Color.White, d, Offset(5 * d, y))
            drawLine(Color.White, Offset(8 * d, y), Offset(13 * d, y), 1.4f * d, StrokeCap.Round)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DoseChecklistScreen(
    checklist: DailyChecklist,
    initialSlotCode: String,
    isTomorrow: Boolean,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val sections = checklist.sections
    Surface(Modifier.fillMaxSize(), color = AppColors.PageBg) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(bottom = 12.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 18.dp).heightIn(min = 54.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回首页", tint = AppColors.InkDark)
                }
                Text(if (isTomorrow) "明天服药清单" else "服药清单", Modifier.weight(1f).semantics { heading() },
                    fontWeight = FontWeight.SemiBold, fontSize = 19.sp, color = AppColors.InkDark)
            }
            if (sections.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无服药计划", color = TableMuted)
                }
            } else {
                // 只在进入清单时读取首页时段，左右翻页不改变首页选择。
                val pager = rememberPagerState(
                    initialPage = sections.indexOfFirst { it.slot.code == initialSlotCode }.coerceAtLeast(0)
                ) { sections.size }
                ChecklistTabs(sections, pager)
                HorizontalPager(
                    state = pager,
                    key = { sections[it].slot.code },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalAlignment = Alignment.Top
                ) { index ->
                    ChecklistPage(sections[index])
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChecklistTabs(sections: List<ChecklistSection>, pager: PagerState) {
    val scope = rememberCoroutineScope()
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
    ) {
        val density = LocalDensity.current
        val current = pager.currentPage
        val minTabWidth = 82.dp * density.fontScale.coerceAtLeast(1f)
        val minWidth = minTabWidth * sections.size
        val overflow = minWidth > maxWidth
        val tabWidthPx = with(density) { minTabWidth.roundToPx() }
        val target = (current * tabWidthPx - (constraints.maxWidth - tabWidthPx) / 2).coerceAtLeast(0)
        val scroll = rememberScrollState(initial = target)
        val track = if (overflow) {
            LaunchedEffect(target, sections.size) {
                scroll.animateScrollTo(target.coerceAtMost(scroll.maxValue))
            }
            Modifier.horizontalScroll(scroll).width(minWidth)
        } else Modifier.fillMaxWidth()
        // 翻页时只移动描边。翻页和标签居中都结束后，底色、文字和缩放同步过渡。
        val settled = !pager.isScrollInProgress && pager.settledPage == current &&
            (!overflow || !scroll.isScrollInProgress)
        val emphasis = animateFloatAsState(
            targetValue = if (settled) 1f else 0f,
            animationSpec = if (settled) tween(200) else snap(),
            label = "checklistTabSelection"
        )
        Row(
            modifier = track.selectableGroup().drawBehind {
                val divider = 1.dp.toPx()
                drawRect(AppColors.DisabledAction, Offset(0f, size.height - divider), Size(size.width, divider))

                val page = (pager.currentPage + pager.currentPageOffsetFraction)
                    .coerceIn(0f, sections.lastIndex.toFloat())
                val position = if (layoutDirection == LayoutDirection.Rtl) sections.lastIndex - page else page
                val tabWidth = size.width / sections.size
                val center = (position + 0.5f) * tabWidth
                val width = minOf(tabWidth - 6.dp.toPx(), 54.dp.toPx() * fontScale + 26.dp.toPx())
                val origin = Offset(center - width / 2f, 7.dp.toPx())
                val bounds = Size(width, size.height - 16.dp.toPx())
                val radius = CornerRadius(10.dp.toPx())
                if (settled) {
                    drawRoundRect(AppColors.PrimaryBlue, origin, bounds, radius, alpha = emphasis.value)
                }
                drawRoundRect(
                    AppColors.PrimaryBlue, origin, bounds, radius,
                    style = Stroke(width = 1.25.dp.toPx())
                )
            }
        ) {
            sections.forEachIndexed { index, section ->
                val selected = current == index
                val time = section.slot.formattedTime()
                val isDone = section.allTaken
                val partial = section.takenCount > 0 && !isDone
                val timeColor = if (isDone) Color(0xFF805017) else TableMuted
                Box(
                    modifier = Modifier.weight(1f)
                        .selectable(
                            selected = selected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab
                        ) {
                            if (selected && !pager.isScrollInProgress) return@selectable
                            scope.launch {
                                pager.animateScrollToPage(index, animationSpec = spring(dampingRatio = 0.90f, stiffness = 480f))
                            }
                        }
                        .semantics {
                            contentDescription = "${section.slot.displayLabel()} $time"
                            if (isDone) stateDescription = "已完成"
                            else if (partial) stateDescription = "部分服用"
                        }
                        .heightIn(min = 48.dp).padding(top = 8.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val active = selected && settled
                    Row(
                        modifier = Modifier.graphicsLayer {
                            val scale = if (active) 1f + 0.08f * emphasis.value else 1f
                            scaleX = scale
                            scaleY = scale
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = time, maxLines = 1, fontSize = 15.sp,
                            fontWeight = if (active || isDone) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) lerp(timeColor, AppColors.OnPrimaryAction, emphasis.value) else timeColor,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        if (isDone || partial) {
                            Spacer(Modifier.width(3.dp))
                            SlotCompletionSmileIcon(size = 24.dp, partial = partial)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChecklistPage(section: ChecklistSection) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Text(
            text = buildAnnotatedString {
                append("当前已服用 ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = TableGreen, fontSize = 16.sp)) {
                    append(section.takenCount.toString())
                }
                append(" 种")
            },
            modifier = Modifier.padding(start = 2.dp, top = 10.dp, bottom = 10.dp),
            fontSize = 14.sp, lineHeight = 20.sp, color = TableMuted
        )
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val groupCount = listOf(section.regular, section.optional, section.stopped).count { it.isNotEmpty() }
            val headerHeight = 34.dp
            val gap = 12.dp
            val rowHeight = with(LocalDensity.current) {
                val available = constraints.maxHeight - headerHeight.roundToPx() * groupCount -
                    gap.roundToPx() * (groupCount - 1)
                val rowCount = section.queue.size + section.stopped.size
                (available / rowCount.coerceAtLeast(1)).toDp().coerceIn(34.dp, 50.dp)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                checklistGrid("长期服用", section.regular, section.progress, headerHeight, rowHeight, isOptional = false)
                if (section.regular.isNotEmpty() && section.optional.isNotEmpty()) item { Spacer(Modifier.height(gap)) }
                checklistGrid("按需服用", section.optional, section.progress, headerHeight, rowHeight, isOptional = true)
                if (section.stopped.isNotEmpty()) {
                    if (section.queue.isNotEmpty()) item { Spacer(Modifier.height(gap)) }
                    val title = when {
                        section.stopped.all { it.pausedOnDateIso != null } -> "今日暂停"
                        section.stopped.any { it.pausedOnDateIso != null } -> "暂停与停用"
                        else -> "已停用"
                    }
                    checklistGrid(title, section.stopped, section.progress, headerHeight, rowHeight,
                        isOptional = false, stopped = true)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.checklistGrid(
    title: String,
    medications: List<Medication>,
    progress: TakingProgress,
    headerHeight: Dp,
    rowHeight: Dp,
    isOptional: Boolean,
    stopped: Boolean = false
) {
    if (medications.isEmpty()) return
    stickyHeader {
        Box(Modifier.fillMaxWidth().background(AppColors.PageBg)) {
            ChecklistRow(title, null, progress, headerHeight, isOptional = isOptional, stopped = stopped)
        }
    }
    itemsIndexed(medications, key = { _, med -> med.id }) { index, med ->
        ChecklistRow(
            title = title,
            med = med,
            progress = progress,
            minHeight = rowHeight,
            alternate = index % 2 == 1,
            last = index == medications.lastIndex,
            isOptional = isOptional, stopped = stopped
        )
    }
}

@Composable
private fun ChecklistRow(
    title: String,
    med: Medication?,
    progress: TakingProgress,
    minHeight: Dp,
    alternate: Boolean = false,
    last: Boolean = false,
    isOptional: Boolean = false,
    stopped: Boolean = false
) {
    val header = med == null
    val isTaken = med != null && !stopped && med.id in progress.taken
    val (status, statusColor) = when {
        med == null -> "状态" to TableMuted
        stopped && med.pausedOnDateIso != null -> "今日暂停" to TableStatusGray
        stopped -> "已停用" to TableStatusGray
        isTaken -> "已服用" to TableGreen
        !progress.isPending(med) -> "无需服用" to TableStatusGray
        med.isConditional -> "待确认" to TableStatusGray
        else -> "待服用" to TableStatusGray
    }
    val fill = when {
        header && stopped -> Color(0xFFF1F3F7)
        header -> if (isOptional) Color(0xFFFFF4E5) else AppColors.SoftBlueBg
        alternate -> Color(0xFFFAFBFD)
        else -> AppColors.CardBg
    }
    val top = if (header) 14.dp else 0.dp
    val bottom = if (last) 14.dp else 0.dp
    Row(
        Modifier.fillMaxWidth().heightIn(min = minHeight)
            .background(fill, RoundedCornerShape(top, top, bottom, bottom))
            .drawBehind {
                val stroke = 0.6.dp.toPx()
                if (!header) drawLine(AppColors.CardBorder, Offset.Zero, Offset(size.width, 0f), stroke)
                fun divide(fraction: Float) {
                    val x = size.width * fraction
                    drawLine(TableLine, Offset(x, 0f), Offset(x, size.height), stroke)
                }
                divide(0.54f)
                divide(0.75f)
            }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (header) {
            Row(
                modifier = Modifier.weight(54f).padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(15.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (stopped) Color(0xFF909CAF) else if (isOptional) Color(0xFFF59E0B) else AppColors.PrimaryBlue)
                )
                Text(
                    text = title,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (stopped) TableMuted else if (isOptional) TableAmber else TableBlue
                )
            }
        } else {
            Text(
                if (stopped && med.id in progress.taken) "${med.name}（本次已服）" else med.name,
                Modifier.weight(54f).padding(start = 10.dp, end = 4.dp),
                fontSize = 13.sp, lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = AppColors.InkDark
            )
        }
        Text(
            med?.formattedDosage() ?: "每次剂量", Modifier.weight(21f).padding(horizontal = 2.dp),
            textAlign = TextAlign.Center, fontSize = 13.sp, lineHeight = 17.sp,
            fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
            color = if (header) TableMuted else AppColors.InkDark, style = TextStyle(fontFeatureSettings = "tnum")
        )
        Text(
            status, Modifier.weight(25f), textAlign = TextAlign.Center, fontSize = 12.sp, lineHeight = 16.sp,
            fontWeight = if (isTaken) FontWeight.SemiBold else FontWeight.Normal, color = statusColor
        )
    }
}
