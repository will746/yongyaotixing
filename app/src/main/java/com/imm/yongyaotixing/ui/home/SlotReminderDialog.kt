package com.imm.yongyaotixing.ui.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.ui.components.AnimatedBottomSheetDialog
import com.imm.yongyaotixing.ui.components.BoldCloseButton
import com.imm.yongyaotixing.ui.components.BorderedActionButton
import com.imm.yongyaotixing.ui.components.DialogGrayBg
import com.imm.yongyaotixing.ui.components.PrimaryActionButton
import com.imm.yongyaotixing.ui.components.SmoothBasicTextField
import com.imm.yongyaotixing.ui.components.SlotColorfulSvgIcon
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun inferSlotLabelForHour(hour: Int): String = when (hour) {
    in 5..9 -> "早晨"
    in 10..13 -> "中午"
    in 14..16 -> "下午"
    in 17..20 -> "晚上"
    else -> "睡前"
}

/**
 * 底部滑出式服药时间与提醒方式配置弹窗（防下滑误触关闭）：
 * 1. 首先选时间：206dp 全高双列大号滚轮（时 / 分），按小时自动推导时段名称
 * 2. 接着选提醒方式：全屏提醒 / 闹钟提醒 / 静默提醒
 * 3. 可选提前 1 至 60 分钟通知（默认开启）
 */
@Composable
fun SlotReminderDialog(
    config: SlotConfig?,
    existingSlots: List<SlotConfig>,
    canDelete: Boolean = false,
    defaultReminderType: SlotReminderType = SlotReminderType.FULL_SCREEN,
    onSave: (SlotConfig) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val isNew = config == null
    val code = remember(config?.code) { config?.code ?: "slot_${System.currentTimeMillis()}" }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val (initialHour, initialMinute) = remember(config?.code, existingSlots, defaultReminderType) {
        if (config != null) {
            config.hour.coerceIn(0, 23) to config.minute.coerceIn(0, 59)
        } else {
            SlotConfig.suggestInitialTime(existingSlots, defaultReminderType)
        }
    }
    var hour by remember { mutableIntStateOf(initialHour) }
    var minute by remember { mutableIntStateOf(initialMinute) }

    val initialAutoLabel = inferSlotLabelForHour(hour)
    val initialLabel = (config?.displayLabel()?.takeIf { it.isNotBlank() } ?: initialAutoLabel).take(4)
    var customLabel by remember { mutableStateOf(initialLabel) }
    var userManuallyEditedLabel by remember {
        mutableStateOf(config != null && initialLabel != initialAutoLabel)
    }

    @Suppress("DEPRECATION")
    val fallbackType = defaultReminderType
        .takeUnless { it == SlotReminderType.OFF || it == SlotReminderType.FLOATING }
        ?: SlotReminderType.FULL_SCREEN
    var selectedType by remember {
        @Suppress("DEPRECATION")
        val current = config?.effectiveReminderType(fallbackType) ?: fallbackType
        mutableStateOf(
            when (current) {
                SlotReminderType.OFF -> fallbackType
                SlotReminderType.FLOATING -> SlotReminderType.ALARM
                else -> current
            }
        )
    }
    var earlyEnabled by remember { mutableStateOf(config?.earlyReminderEnabled ?: true) }
    var earlyMinutes by remember { mutableIntStateOf(config?.resolvedEarlyMinutes() ?: SlotConfig.DEFAULT_EARLY_REMINDER_MINUTES) }

    var editingLead by remember { mutableStateOf(false) }

    val hourListState = rememberLazyListState(initialFirstVisibleItemIndex = hour)
    val minuteListState = rememberLazyListState(initialFirstVisibleItemIndex = minute)

    val activeHourCenter by remember { derivedStateOf { centeredIndex(hourListState, 24) } }
    val activeMinuteCenter by remember { derivedStateOf { centeredIndex(minuteListState, 60) } }

    LaunchedEffect(activeHourCenter, hourListState.isScrollInProgress) {
        if (!hourListState.isScrollInProgress && activeHourCenter != hour) {
            hour = activeHourCenter
            if (!userManuallyEditedLabel) {
                customLabel = inferSlotLabelForHour(activeHourCenter)
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    LaunchedEffect(activeMinuteCenter, minuteListState.isScrollInProgress) {
        if (!minuteListState.isScrollInProgress && activeMinuteCenter != minute) {
            minute = activeMinuteCenter
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val resolvedLabel = customLabel.trim().take(4).ifBlank { inferSlotLabelForHour(hour) }
    val draft = SlotConfig(
        code = code,
        hour = hour,
        minute = minute,
        label = resolvedLabel,
        reminderType = selectedType,
        reminderEnabled = selectedType != SlotReminderType.OFF,
        earlyReminderEnabled = earlyEnabled && selectedType != SlotReminderType.OFF,
        earlyReminderMinutes = earlyMinutes
    )
    val conflict = draft.findReminderConflict(existingSlots, defaultReminderType)
    val wheelsSettled = !hourListState.isScrollInProgress && !minuteListState.isScrollInProgress &&
        hour == activeHourCenter && minute == activeMinuteCenter

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    AnimatedBottomSheetDialog(
        onDismiss = onDismiss,
        lightNavigationBars = true
    ) { dismissWithAnimation ->
        Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 20.dp)
                        .imePadding()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    color = DialogGrayBg
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // 1. 顶部固定标题栏（不随表单滚动）
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (isNew) "添加服药时间" else "编辑服药时间",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AppColors.InkDark
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SlotColorfulSvgIcon(slot = draft, size = 15.dp)
                                    Text(
                                        text = "${draft.formattedTime()} $resolvedLabel",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selectedType == SlotReminderType.OFF) AppColors.MutedSlate else AppColors.PrimaryBlue,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                            BoldCloseButton(onClick = { dismissWithAnimation(null) })
                        }
                        HorizontalDivider(color = AppColors.Hairline)

                        // 2. 中间可滚动表单内容区
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {

                        // 1. 206dp 全高双列大号时间滚轮
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(206.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(AppColors.SoftBlueBg)
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                WheelPickerColumn(
                                    items = (0..23).map { "${it.toString().padStart(2, '0')} 时" },
                                    listState = hourListState,
                                    activeIndex = activeHourCenter,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    onItemClick = { index ->
                                        coroutineScope.launch { hourListState.animateScrollToItem(index) }
                                    }
                                )

                                Text(
                                    text = ":",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AppColors.PrimaryBlue,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )

                                WheelPickerColumn(
                                    items = (0..59).map { "${it.toString().padStart(2, '0')} 分" },
                                    listState = minuteListState,
                                    activeIndex = activeMinuteCenter,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    onItemClick = { index ->
                                        coroutineScope.launch { minuteListState.animateScrollToItem(index) }
                                    }
                                )
                            }
                        }

                        // 2. 提醒名称（随小时自动推导，可按需修改；首页 Tab 只显示时间）
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "提醒名称",
                                fontSize = 13.sp,
                                color = AppColors.MutedSlate,
                                fontWeight = FontWeight.Medium
                            )
                            SmoothBasicTextField(
                                value = customLabel,
                                onValueChange = { input ->
                                    customLabel = input.take(4)
                                    userManuallyEditedLabel = input.isNotBlank()
                                },
                                singleLine = true,
                                maxLength = 4,
                                textStyle = TextStyle(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.InkDark
                                ),
                                cursorBrush = SolidColor(AppColors.PrimaryBlue),
                                modifier = Modifier.weight(1f),
                                placeholder = {
                                    Text(
                                        text = "最多4字，默认「${inferSlotLabelForHour(hour)}」",
                                        color = AppColors.SubtleText,
                                        fontSize = 14.sp
                                    )
                                }
                            )
                            Text(
                                text = "${customLabel.length}/4",
                                fontSize = 11.5.sp,
                                color = AppColors.SubtleText,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }

                        // 3. 提醒方式（双列清爽选卡：全屏提醒 / 闹钟提醒 + 提前提醒）
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "提醒方式",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.InkDark
                            )

                            val reminderOptions = listOf(
                                SlotReminderType.FULL_SCREEN,
                                SlotReminderType.ALARM
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                reminderOptions.forEach { option ->
                                    val isSelected = selectedType == option
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) AppColors.SoftBlueBg else AppColors.SoftFieldBg)
                                            .border(
                                                width = if (isSelected) 1.dp else 0.dp,
                                                color = if (isSelected) AppColors.PrimaryBlue else Color.Transparent,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { selectedType = option }
                                            .padding(horizontal = 8.dp, vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = option.title,
                                            fontSize = 13.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isSelected) AppColors.PrimaryBlue else AppColors.InkDark,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = when (option) {
                                                SlotReminderType.FULL_SCREEN -> "亮屏+响铃"
                                                SlotReminderType.ALARM -> "响铃和弹窗"
                                                else -> ""
                                            },
                                            fontSize = 10.5.sp,
                                            color = AppColors.MutedSlate,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = AppColors.Hairline)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("提前提醒", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = AppColors.InkDark)
                                        if (earlyEnabled) {
                                            Text(
                                                "${earlyMinutes.leadLabel()}前 · ${draft.startLabel(earlyMinutes)} 开始",
                                                fontSize = 13.sp, lineHeight = 20.sp, color = AppColors.MutedSlate,
                                                style = TextStyle(fontFeatureSettings = "tnum")
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = earlyEnabled,
                                        onCheckedChange = { earlyEnabled = it },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = AppColors.PrimaryBlue,
                                            uncheckedThumbColor = Color.White,
                                            uncheckedTrackColor = Color(0xFFD0D5DD),
                                            uncheckedBorderColor = Color.Transparent
                                        )
                                    )
                                }

                                if (earlyEnabled) {
                                    LeadChoices(
                                        minutes = earlyMinutes,
                                        onPreset = { earlyMinutes = it },
                                        onCustom = { editingLead = true }
                                    )
                                }
                            }
                        }

                        }

                        // 3. 底部固定操作栏（避让系统底部导航栏，冲突改 Toast 弹窗避免高度跳动）
                        HorizontalDivider(color = AppColors.Hairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(DialogGrayBg)
                                .padding(
                                    start = 20.dp,
                                    end = 20.dp,
                                    top = 12.dp,
                                    bottom = navBottom + 20.dp
                                ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (canDelete && onDelete != null && !isNew) {
                                BorderedActionButton(
                                    text = "删除",
                                    onClick = {
                                        dismissWithAnimation { onDelete() }
                                    },
                                    modifier = Modifier.weight(0.55f),
                                    height = 48.dp,
                                    cornerRadius = 14.dp
                                )
                            }

                            PrimaryActionButton(
                                text = if (isNew) "添加" else "保存",
                                enabled = wheelsSettled,
                                onClick = {
                                    if (conflict != null) {
                                        Toast.makeText(
                                            context,
                                            "${draft.windowText(defaultReminderType)} 与「${conflict.displayLabel()}」" +
                                                "${conflict.windowText(defaultReminderType)} 重叠，请调整服药时间或提前通知",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        dismissWithAnimation { onSave(draft) }
                                    }
                                },
                                modifier = Modifier.weight(1.15f),
                                height = 48.dp,
                                cornerRadius = 14.dp
                            )
                        }
                    }
                }
    }
    if (editingLead) {
        LeadPicker(
            slot = draft, minutes = earlyMinutes,
            onCancel = { editingLead = false },
            onConfirm = { earlyMinutes = it; editingLead = false }
        )
    }
}

private fun Int.leadLabel() = if (this == 60) "1 小时" else "$this 分钟"

private fun SlotConfig.startLabel(lead: Int): String {
    val start = totalMinutes() - lead
    val minuteOfDay = Math.floorMod(start, SlotConfig.MINUTES_PER_DAY)
    val prefix = if (start < 0) "前一天 " else ""
    return prefix + "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)
}

@Composable
private fun LeadChoices(minutes: Int, onPreset: (Int) -> Unit, onCustom: () -> Unit) {
    val presets = SlotConfig.EARLY_REMINDER_OPTIONS
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 252.dp * LocalDensity.current.fontScale) 2 else 4
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (presets + listOf<Int?>(null)).chunked(columns).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.forEach { value ->
                        val chosen = if (value == null) minutes !in presets else value == minutes
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                                .clip(shape)
                                .background(if (chosen) AppColors.SoftBlueBg else AppColors.SoftFieldBg)
                                .border(1.dp, if (chosen) Color(0xFFADC9FF) else Color.Transparent, shape)
                                .semantics { selected = chosen }
                                .clickable { if (value == null) onCustom() else onPreset(value) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                value?.leadLabel() ?: "自定义", fontSize = 14.sp,
                                color = if (chosen) Color(0xFF1758C9) else AppColors.MutedSlate,
                                fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal,
                                textAlign = TextAlign.Center, style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LeadPicker(slot: SlotConfig, minutes: Int, onCancel: () -> Unit, onConfirm: (Int) -> Unit) {
    val range = SlotConfig.EARLY_REMINDER_RANGE
    val labels = remember { range.map { "$it 分钟" } }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = minutes - range.first)
    val index by remember { derivedStateOf { centeredIndex(state, labels.size) } }
    val value = range.first + index
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(index) {
        if (state.isScrollInProgress) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    Dialog(onDismissRequest = onCancel) {
        Surface(
            modifier = Modifier.widthIn(max = 348.dp).fillMaxWidth(),
            shape = RoundedCornerShape(26.dp), color = Color.White
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("提前多久提醒", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = AppColors.InkDark)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${slot.startLabel(value)} 开始倒计时", fontSize = 15.sp, color = AppColors.MutedSlate,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(206.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().height(42.dp).background(AppColors.SoftBlueBg, RoundedCornerShape(13.dp)))
                    WheelPickerColumn(
                        items = labels, listState = state, activeIndex = index, modifier = Modifier.fillMaxSize(),
                        onItemClick = { row -> scope.launch { state.animateScrollToItem(row) } }
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BorderedActionButton(
                        "取消", onCancel, Modifier.weight(1f), height = 50.dp, fontSize = 17.sp,
                        fontWeight = FontWeight.Medium
                    )
                    PrimaryActionButton(
                        "确定", { onConfirm(value) }, Modifier.weight(1.4f), height = 50.dp,
                        enabled = !state.isScrollInProgress, fontSize = 17.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

private fun SlotConfig.windowText(defaultType: SlotReminderType): String {
    val start = reminderStartMinutes(defaultType)
    if (start == totalMinutes()) return formattedTime()
    return startLabel(resolvedEarlyMinutes()) + "–" + formattedTime()
}

@Composable
private fun WheelPickerColumn(
    items: List<String>,
    listState: LazyListState,
    activeIndex: Int,
    modifier: Modifier = Modifier,
    onItemClick: (Int) -> Unit
) {
    val snapFling = rememberSnapFlingBehavior(lazyListState = listState)
    val itemHeight = 42.dp
    // 206dp 总高 -> 上下各 82dp 留白，正好让选中行绝对居中并展示 5 行平滑梯度
    LazyColumn(
        state = listState,
        flingBehavior = snapFling,
        contentPadding = PaddingValues(vertical = 82.dp),
        modifier = modifier.fillMaxHeight()
    ) {
        items(items.size) { index ->
            val distance = abs(index - activeIndex)
            val isSelected = distance == 0
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .semantics { selected = isSelected }
                    .clickable { onItemClick(index) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = items[index],
                    fontSize = when (distance) {
                        0 -> 22.sp
                        1 -> 16.sp
                        else -> 13.5.sp
                    },
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = when (distance) {
                        0 -> AppColors.PrimaryBlue
                        1 -> Color(0xFF8C96A6)
                        else -> Color(0xFFC2C8D2)
                    },
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1
                )
            }
        }
    }
}

private fun centeredIndex(listState: LazyListState, count: Int): Int {
    if (count <= 0) return 0
    val layoutInfo = listState.layoutInfo
    if (layoutInfo.visibleItemsInfo.isEmpty()) {
        return listState.firstVisibleItemIndex.coerceIn(0, count - 1)
    }
    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    val closest = layoutInfo.visibleItemsInfo.minByOrNull { item ->
        abs((item.offset + item.size / 2) - viewportCenter)
    }
    return (closest?.index ?: listState.firstVisibleItemIndex).coerceIn(0, count - 1)
}
