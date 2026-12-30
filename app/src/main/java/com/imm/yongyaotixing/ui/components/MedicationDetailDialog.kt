package com.imm.yongyaotixing.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.TimeSlot
import com.imm.yongyaotixing.ui.theme.AppColors
import kotlinx.coroutines.launch

internal enum class MedicationConfirmAction {
    MARK_TAKEN,
    UNMARK_TAKEN,
    PAUSE
}

/**
 * 首页药品详情弹窗（oil-ui 处方展台架构）：
 * - 三段固定骨架：顶部时段/关闭栏固定 + 中部处方与长备忘独立流畅滚动 + 底部「已服用 / 暂停」主操作栏常驻不丢失
 * - 核心服用指令（每次用量 | 每日频次）超大号双列直读，功效与长备忘全宽左对齐并按分号/换行自动分条，多条备忘清晰好读
 * - 复用 Activity Edge-to-Edge 全屏叠层，零状态栏截断与弹窗抖动
 */
@Composable
fun MedicationDetailDialog(
    medication: Medication,
    slotConfigs: List<SlotConfig> = emptyList(),
    currentSlot: SlotConfig? = null,
    isTaken: Boolean = false,
    isSkipped: Boolean = false,
    onToggleTaken: (() -> Unit)? = null,
    onNotNeeded: (() -> Unit)? = null,
    onRestorePending: (() -> Unit)? = null,
    onTogglePause: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var isDismissing by remember { mutableStateOf(false) }
    var pendingConfirm by remember(medication.id, currentSlot?.code, isTaken, isSkipped) {
        mutableStateOf<MedicationConfirmAction?>(null)
    }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing)
        )
    }

    val dismissWithAnim: ((() -> Unit)?) -> Unit = remember(onDismiss) {
        { afterExit ->
            if (!isDismissing) {
                isDismissing = true
                scope.launch {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing)
                    )
                    afterExit?.invoke()
                    onDismiss()
                }
            }
        }
    }

    BackHandler(enabled = pendingConfirm == null) { dismissWithAnim(null) }

    val isPrn = medication.isConditional
    val primaryBlue = AppColors.PrimaryBlue
    val badgeColor = when {
        !medication.enabled -> AppColors.MutedSlate
        isPrn -> AppColors.CoralRed
        else -> primaryBlue
    }
    val badgeBg = when {
        !medication.enabled -> Color(0xFFE8ECF2)
        isPrn -> AppColors.SoftRedBg
        else -> AppColors.SoftBlueBg
    }
    val themeColor = remember(medication.color) {
        runCatching {
            Color(android.graphics.Color.parseColor(medication.color))
        }.getOrDefault(primaryBlue)
    }
    val cleanStyle = remember {
        TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
    }

    // 超大号「每次服用」数值 + 单位真基线排版
    val doseNumStr = remember(medication.dosageValue) {
        val v = medication.dosageValue
        if (v % 1f == 0f) v.toInt().toString() else v.toString()
    }
    val doseUnitStr = medication.dosageUnit.ifBlank { "片" }
    val heroDoseText = remember(doseNumStr, doseUnitStr) {
        buildAnnotatedString {
            withStyle(
                SpanStyle(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryBlue
                )
            ) {
                append(doseNumStr)
            }
            withStyle(
                SpanStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryBlue.copy(alpha = 0.85f)
                )
            ) {
                append(" $doseUnitStr")
            }
        }
    }

    // 超大号「每日频次」真基线排版
    val timesPerDay = medication.slots.size
    val heroFreqText = remember(timesPerDay) {
        buildAnnotatedString {
            if (timesPerDay > 0) {
                withStyle(
                    SpanStyle(
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AppColors.InkDark
                    )
                ) {
                    append(timesPerDay.toString())
                }
                withStyle(
                    SpanStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.MutedSlate
                    )
                ) {
                    append(" 次")
                }
            } else {
                withStyle(
                    SpanStyle(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AppColors.InkDark
                    )
                ) {
                    append("按需")
                }
            }
        }
    }

    // 当前点开所属的服药时间，仅显示时间，不重复时段名称。
    val currentSlotText = remember(currentSlot, medication.slots, slotConfigs) {
        if (currentSlot != null) {
            currentSlot.formattedTime()
        } else {
            val firstCode = medication.slots.firstOrNull()
            val cfg = firstCode?.let { code -> slotConfigs.firstOrNull { it.code == code } }
            when {
                cfg != null -> cfg.formattedTime()
                firstCode != null -> TimeSlot.entries.firstOrNull { it.code == firstCode }?.timeDesc.orEmpty()
                else -> ""
            }
        }
    }

    val scrollState = rememberScrollState()
    val hasFooter = (!medication.enabled && onTogglePause != null) ||
        (isTaken && onToggleTaken != null) ||
        (isSkipped && (onRestorePending != null || onToggleTaken != null || onTogglePause != null)) ||
        (medication.enabled && !isTaken && !isSkipped && (onNotNeeded != null || onToggleTaken != null || onTogglePause != null))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
            .drawBehind {
                val a = (0.40f * progress.value).coerceIn(0f, 0.40f)
                if (a > 0.001f) drawRect(Color.Black.copy(alpha = a))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { dismissWithAnim(null) }
            )
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 358.dp)
                .fillMaxWidth()
                .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.84f).dp)
                .graphicsLayer {
                    val p = progress.value
                    val s = 0.94f + 0.06f * p
                    scaleX = s
                    scaleY = s
                    alpha = p.coerceIn(0f, 1f)
                }
                .shadow(
                    elevation = 22.dp,
                    shape = RoundedCornerShape(28.dp),
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.14f)
                )
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            // ── 1. 顶部固定栏：厂家 + 用药状态 + 关闭钮 ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(themeColor.copy(alpha = 0.06f))
                    .padding(start = 18.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    medication.manufacturer?.takeIf { it.isNotBlank() }?.let { maker ->
                        Text(
                            text = "厂家：$maker",
                            fontSize = 11.5.sp,
                            color = AppColors.MutedSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(badgeBg)
                            .padding(horizontal = 9.dp, vertical = 4.5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when {
                                !medication.enabled -> if (medication.pausedOnDateIso != null) "暂停使用" else "已停用"
                                isPrn -> "按情况服用"
                                else -> "必吃"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                            style = cleanStyle
                        )
                    }
                }

                BoldCloseButton(onClick = { dismissWithAnim(null) })
            }

            // ── 2. 中部独立可滚动内容区（药盒展台 + 药名 + 大字用量频次 + 全宽长备忘卡片）──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState)
            ) {
                // 立体药盒展台
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(themeColor.copy(alpha = 0.06f))
                        .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.alpha(if (isTaken) 0.42f else 1f)) {
                        MedicationPackageVisual(
                            name = medication.name,
                            manufacturer = medication.manufacturer,
                            packageType = medication.packageType.ifEmpty { medication.pillType },
                            themeColor = themeColor,
                            size = 184.dp,
                            largeWidth = 320.dp,
                            largeHeight = 184.dp
                        )
                    }

                    TakenStampBadge(
                        visible = isTaken,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 8.dp, bottom = 0.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 药名 + 功效轻辅
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        MedicationTitle(
                            name = medication.name,
                            fontSize = 19.sp,
                            color = AppColors.InkDark
                        )
                        if (medication.purpose.isNotBlank()) {
                            Text(
                                text = medication.purpose,
                                fontSize = 13.sp,
                                color = AppColors.MutedSlate,
                                style = TextStyle(
                                    lineHeight = 18.sp,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 核心服用指令卡（当前服用时间 + 每日频次 + 每次用量）
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFFF2F7FF))
                            .border(0.8.dp, primaryBlue.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    ) {
                        if (currentSlotText.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(primaryBlue.copy(alpha = 0.09f))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Start,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "当前服用阶段：$currentSlotText",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryBlue,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    maxLines = 1
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp, horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 左侧：每日频次
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "每日频次",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.MutedSlate,
                                    style = cleanStyle
                                )
                                Text(
                                    text = heroFreqText,
                                    style = TextStyle(
                                        fontFeatureSettings = "tnum",
                                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(38.dp)
                                    .background(primaryBlue.copy(alpha = 0.16f))
                            )

                            // 右侧：每次用量
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "每次用量",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.MutedSlate,
                                    style = cleanStyle
                                )
                                Text(
                                    text = heroDoseText,
                                    style = TextStyle(
                                        fontFeatureSettings = "tnum",
                                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // 停用说明（仅停用时展示）
                    if (!medication.enabled) {
                        val effectivePauseDesc = medication.pauseReason.ifBlank { "当前阶段已暂停服用" }
                        DetailNoteSectionCard(
                            label = "停用说明",
                            content = effectivePauseDesc,
                            bgColor = Color(0xFFF3F5F8),
                            accentBarColor = AppColors.MutedSlate,
                            dotColor = AppColors.MutedSlate
                        )
                    }

                    val mergedMemo = medication.notes.trim()
                    if (mergedMemo.isNotBlank()) {
                        DetailNoteSectionCard(
                            label = "服用备忘",
                            content = mergedMemo,
                            bgColor = if (isPrn) AppColors.SoftRedBg.copy(alpha = 0.65f) else Color(0xFFF4F7FC),
                            accentBarColor = if (isPrn) AppColors.CoralRed else primaryBlue,
                            labelColor = if (isPrn) AppColors.CoralRed else primaryBlue,
                            dotColor = if (isPrn) AppColors.CoralRed else primaryBlue
                        )
                    }
                }
            }

            // ── 3. 底部固定操作栏（长备忘滚动时主按钮永远常驻可见）──
            if (hasFooter) {
                HorizontalDivider(
                    color = if (scrollState.canScrollForward) Color(0xFFE9EDF5) else Color.Transparent,
                    thickness = 0.7.dp
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp)
                ) {
                    if (!medication.enabled) {
                        PrimaryActionButton(
                            text = "恢复服用",
                            onClick = {
                                dismissWithAnim { onTogglePause?.invoke() }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            height = 46.dp,
                            cornerRadius = 14.dp
                        )
                    } else if (isTaken) {
                        if (onToggleTaken != null) {
                            BorderedActionButton(
                                text = "记错了？未服用",
                                onClick = { pendingConfirm = MedicationConfirmAction.UNMARK_TAKEN },
                                modifier = Modifier.fillMaxWidth(),
                                height = 46.dp,
                                cornerRadius = 14.dp
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (onTogglePause != null) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { pendingConfirm = MedicationConfirmAction.PAUSE }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "身体不适？",
                                        fontSize = 12.5.sp,
                                        color = AppColors.MutedSlate
                                    )
                                    Text(
                                        text = "停止服用「${medication.name}」",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AppColors.PrimaryBlue,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isSkipped) {
                                    if (onRestorePending != null) {
                                        BorderedActionButton(
                                            text = "恢复待服",
                                            onClick = { dismissWithAnim(onRestorePending) },
                                            modifier = Modifier.weight(0.95f),
                                            height = 46.dp,
                                            cornerRadius = 14.dp
                                        )
                                    }
                                } else if (onNotNeeded != null) {
                                    BorderedActionButton(
                                        text = "不需要服",
                                        onClick = { dismissWithAnim(onNotNeeded) },
                                        modifier = Modifier.weight(0.92f),
                                        height = 46.dp,
                                        cornerRadius = 14.dp
                                    )
                                }

                                if (onToggleTaken != null) {
                                    PrimaryActionButton(
                                        text = "已服用",
                                        leadingIcon = Icons.Default.Check,
                                        onClick = { pendingConfirm = MedicationConfirmAction.MARK_TAKEN },
                                        modifier = Modifier.weight(1.18f),
                                        height = 46.dp,
                                        cornerRadius = 14.dp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingConfirm?.let { action ->
        MedicationActionConfirmation(
            medication = medication,
            slot = currentSlot,
            action = action,
            onCancel = { pendingConfirm = null },
            onConfirm = {
                pendingConfirm = null
                dismissWithAnim {
                    when (action) {
                        MedicationConfirmAction.MARK_TAKEN,
                        MedicationConfirmAction.UNMARK_TAKEN -> onToggleTaken?.invoke()
                        MedicationConfirmAction.PAUSE -> onTogglePause?.invoke()
                    }
                }
            }
        )
    }
}

@Composable
internal fun MedicationActionConfirmation(
    medication: Medication,
    slot: SlotConfig?,
    action: MedicationConfirmAction,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    BackHandler(onBack = onCancel)
    val (title, confirmText) = when (action) {
        MedicationConfirmAction.MARK_TAKEN -> "确认已服用？" to "确认已服用"
        MedicationConfirmAction.UNMARK_TAKEN -> "改为未服用？" to "确认改回"
        MedicationConfirmAction.PAUSE -> "停止服用「${medication.name}」？" to "确认停用"
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(150f)
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCancel
            )
            .systemBarsPadding()
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 344.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppColors.InkDark)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFF4F7FC))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MedicationPackageIcon(medication, size = 68.dp)
                    MedicationTitle(medication.name, 20.sp, AppColors.InkDark, centered = true)
                    if (action != MedicationConfirmAction.PAUSE && slot != null) {
                        HorizontalDivider(color = Color(0xFFDFE6F0))
                        Text(
                            text = "${slot.displayLabel()}  ${slot.formattedTime()}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppColors.PrimaryBlue,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = "每次 ${medication.formattedDosage()}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.InkDark
                        )
                    }
                }
                if (action != MedicationConfirmAction.MARK_TAKEN) {
                    Text(
                        text = if (action == MedicationConfirmAction.UNMARK_TAKEN) {
                            "确认后，这款药在本时段会显示为「未服用」。"
                        } else {
                            "确认完全停止服用「${medication.name}」吗？停用后将不再触发服药提醒，可随时在用药方案中重新开启。"
                        },
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = Color(0xFF535F72)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BorderedActionButton(
                        text = "取消",
                        onClick = onCancel,
                        modifier = Modifier.weight(0.8f),
                        height = 46.dp,
                        cornerRadius = 13.dp
                    )
                    PrimaryActionButton(
                        text = confirmText,
                        onClick = onConfirm,
                        modifier = Modifier.weight(1.2f),
                        height = 46.dp,
                        cornerRadius = 13.dp,
                    )
                }
            }
        }
    }
}

/**
 * 全宽左对齐长文本说明卡（用于服用备忘 / 适用情况 / 停用说明）：
 * - 左侧轻色竖标区分语义，正文采用 13.5sp / 21sp 宽松行高；
 * - 备忘含多个要点（分号或换行分隔）时自动转为清晰圆点分条列表。
 */
@Composable
private fun DetailNoteSectionCard(
    label: String,
    content: String,
    bgColor: Color,
    accentBarColor: Color,
    labelColor: Color = AppColors.MutedSlate,
    dotColor: Color = AppColors.PrimaryBlue
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(accentBarColor)
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = labelColor,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
            )
        }
        StructuredRuleLines(
            rawText = content,
            textColor = AppColors.InkDark,
            dotColor = dotColor,
            fontSize = 13.5.sp,
            lineHeight = 20.5.sp
        )
    }
}

@Composable
internal fun DiscomfortLongTermPauseDialog(
    medication: Medication,
    consecutiveDays: Int,
    onKeepTodayOnly: () -> Unit,
    onPauseLongTerm: () -> Unit
) {
    BackHandler(onBack = onKeepTodayOnly)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(200f)
            .background(Color.Black.copy(alpha = 0.40f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onKeepTodayOnly
            )
            .systemBarsPadding()
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 348.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            shadowElevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "已连续 ${consecutiveDays} 天不需要服",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.InkDark
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFF4F7FC))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MedicationPackageIcon(medication, size = 64.dp)
                    MedicationTitle(medication.name, 19.sp, AppColors.InkDark, centered = true)
                }
                Text(
                    text = "您已连续 ${consecutiveDays} 天将「${medication.name}」标记为不需要服，是否停止服用「${medication.name}」？停用后将不再提醒，可随时在用药方案中重新开启。",
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = Color(0xFF535F72)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BorderedActionButton(
                        text = "继续保留",
                        onClick = onKeepTodayOnly,
                        modifier = Modifier.weight(0.92f),
                        height = 46.dp,
                        cornerRadius = 13.dp
                    )
                    PrimaryActionButton(
                        text = "停止服用",
                        onClick = onPauseLongTerm,
                        modifier = Modifier.weight(1.18f),
                        height = 46.dp,
                        cornerRadius = 13.dp
                    )
                }
            }
        }
    }
}
