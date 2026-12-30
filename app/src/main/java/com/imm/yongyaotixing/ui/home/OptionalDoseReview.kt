package com.imm.yongyaotixing.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.TakingProgress
import com.imm.yongyaotixing.ui.components.BoldCloseButton
import com.imm.yongyaotixing.ui.components.MedicationPackageIcon
import com.imm.yongyaotixing.ui.components.PrimaryActionButton
import com.imm.yongyaotixing.ui.components.bouncyClickable
import com.imm.yongyaotixing.ui.theme.AppColors
import com.imm.yongyaotixing.ui.theme.Springs
import kotlinx.coroutines.delay

private val ReviewSecondary = Color(0xFF5C6C80)
private val PackageSize = 44.dp

@Composable
internal fun OptionalDoseReview(
    medications: List<Medication>,
    progress: TakingProgress,
    onBack: (() -> Unit)?,
    onClose: () -> Unit,
    onPreview: (Medication) -> Unit,
    onTake: (Medication) -> Unit,
    onRequestUnmark: (Medication) -> Unit,
    onFinish: (Set<String>) -> Unit
) {
    val checked = medications.count { it.id in progress.taken }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (ready) return@LaunchedEffect
        // 避免上一步连续点击直接完成整张清单。
        delay(400)
        ready = true
    }
    ReviewHeader(checked, medications.size, onBack, onClose)
    Text(
        text = "仅勾选本次实际服用的按需药，未勾选默认本次不服",
        fontSize = 12.5.sp,
        color = AppColors.MutedSlate,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 12.dp)
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fontScale = LocalDensity.current.fontScale
        val compact = maxHeight.value / fontScale < 600f || medications.size > 3
        val narrow = maxWidth.value / fontScale < 320f
        val textInset = if (narrow) 0.dp else PackageSize + (if (compact) 10.dp else 12.dp)
        val rowPadding = if (compact) 14.dp else 16.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                medications.forEach { med ->
                    key(med.id) {
                        val taken = med.id in progress.taken
                        OptionalDoseCard(
                            med = med,
                            taken = taken,
                            compact = compact,
                            textInset = textInset,
                            contentPadding = rowPadding,
                            onPreview = { onPreview(med) },
                            onRecord = { if (taken) onRequestUnmark(med) else onTake(med) }
                        )
                    }
                }
            }
            // 短清单底部对齐，长清单完整显示说明后再出现完成按钮。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (compact) 12.dp else 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PrimaryActionButton(
                    text = "服用完成",
                    modifier = Modifier.fillMaxWidth(),
                    height = if (compact) 52.dp else 56.dp,
                    cornerRadius = 17.dp,
                    fontSize = 18.sp,
                    enabled = ready,
                    onClick = {
                        ready = false
                        onFinish(medications.filter { progress.isPending(it) }.map { it.id }.toSet())
                    }
                )
            }
        }
    }
}

@Composable
private fun ReviewHeader(checked: Int, total: Int, onBack: (() -> Unit)?, onClose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .bouncyClickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回必吃药",
                    modifier = Modifier
                        .size(38.dp)
                        .background(AppColors.CardBg, CircleShape)
                        .border(0.6.dp, AppColors.DialogBorder, CircleShape)
                        .padding(8.dp),
                    tint = AppColors.OnSecondaryAction
                )
            }
        } else {
            Spacer(Modifier.width(48.dp))
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "按需服用清单",
                modifier = Modifier.weight(1f, fill = false),
                fontSize = 19.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.InkDark
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (checked > 0) AppColors.SoftBlueBg else Color(0xFFECEFF5))
                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
                    .semantics { contentDescription = "共 $total 种，已服用 $checked 种" }
            ) {
                Text(
                    text = "$checked / $total",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (checked > 0) AppColors.PrimaryBlue else ReviewSecondary,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
        BoldCloseButton(
            onClick = onClose,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = "关闭" },
            size = 38.dp
        )
    }
}

@Composable
private fun OptionalDoseCard(
    med: Medication,
    taken: Boolean,
    compact: Boolean,
    textInset: Dp,
    contentPadding: Dp,
    onPreview: () -> Unit,
    onRecord: () -> Unit
) {
    val cardBg by animateColorAsState(
        targetValue = if (taken) Color(0xFFF3F8FF) else Color.White,
        animationSpec = Springs.snap(),
        label = "optionalCardBg"
    )
    val cardBorder by animateColorAsState(
        targetValue = if (taken) AppColors.PrimaryBlue.copy(alpha = 0.55f) else Color(0xFFE6ECF5),
        animationSpec = Springs.snap(),
        label = "optionalCardBorder"
    )
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBg)
            .border(if (taken) 1.1.dp else 0.8.dp, cardBorder, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "查看药品详情",
                onClick = onPreview
            )
            .padding(
                horizontal = contentPadding,
                vertical = if (compact) 12.dp else 15.dp
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (textInset > 0.dp) {
                Box(Modifier.width(textInset)) {
                    MedicationPackageIcon(med, size = PackageSize)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = med.name,
                    fontSize = 16.5.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.InkDark,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(lineBreak = LineBreak.Heading)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(AppColors.SoftBlueBg)
                        .padding(horizontal = 8.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = "每次 ${med.formattedDosage()}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.PrimaryBlue,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            OptionalRecordButton(med, taken, onRecord)
        }
        if (med.notes.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (taken) Color(0xFFEAF3FF) else Color(0xFFF5F8FC))
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .width(3.dp)
                        .height(11.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(AppColors.PrimaryBlue)
                )
                Text(
                    text = med.notes.trim(),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = ReviewSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun OptionalRecordButton(med: Medication, taken: Boolean, onRecord: () -> Unit) {
    val fill by animateColorAsState(
        targetValue = if (taken) AppColors.PrimaryBlue else Color.White,
        animationSpec = Springs.snap(),
        label = "optionalCheckFill"
    )
    val borderColor by animateColorAsState(
        targetValue = if (taken) AppColors.PrimaryBlue else Color(0xFFB8C7DC),
        animationSpec = Springs.snap(),
        label = "optionalCheckBorder"
    )
    val scale by animateFloatAsState(
        targetValue = if (taken) 1.06f else 1f,
        animationSpec = Springs.pop(),
        label = "optionalCheckScale"
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .toggleable(
                value = taken,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Checkbox,
                onValueChange = { onRecord() }
            )
            .semantics { contentDescription = if (taken) "${med.name}已服用，点击更正" else "记录${med.name}已服用" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .background(fill, CircleShape)
                .border(1.8.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (taken) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = Color.White
                )
            }
        }
    }
}
