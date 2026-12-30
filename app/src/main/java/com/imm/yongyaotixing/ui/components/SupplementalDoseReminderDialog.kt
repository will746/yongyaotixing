package com.imm.yongyaotixing.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SupplementalDosePrompt
import com.imm.yongyaotixing.ui.theme.AppColors

@Composable
fun SupplementalDoseReminderDialog(
    prompt: SupplementalDosePrompt,
    onTakeNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val slotLabel = prompt.slot.displayLabel().removeSuffix("用药")
    val slotTime = prompt.slot.formattedTime()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = RoundedCornerShape(26.dp),
            color = Color.White,
            shadowElevation = 14.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(AppColors.SoftBlueBg),
                        contentAlignment = Alignment.Center
                    ) {
                        SlotColorfulSvgIcon(slot = prompt.slot, size = 22.dp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${slotLabel}时段待补服提醒",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppColors.InkDark
                        )
                        Text(
                            text = "${slotLabel} · $slotTime",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.PrimaryBlue
                        )
                    }
                }

                Text(
                    text = buildAnnotatedString {
                        append("您在 ")
                        withStyle(SpanStyle(color = AppColors.PrimaryBlue, fontWeight = FontWeight.SemiBold)) {
                            append("${slotLabel}（$slotTime）")
                        }
                        append(" 还有以下 ")
                        withStyle(SpanStyle(color = AppColors.InkDark, fontWeight = FontWeight.Bold)) {
                            append("${prompt.pendingMedications.size} 种")
                        }
                        append(" 药还未服用哦，记得服用哦：")
                    },
                    fontSize = 14.5.sp,
                    lineHeight = 21.sp,
                    color = Color(0xFF475569)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFF6F8FC))
                        .border(0.75.dp, Color(0xFFE5EAF3), RoundedCornerShape(16.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    prompt.pendingMedications.forEachIndexed { index, med ->
                        PendingMedicationItemRow(
                            medication = med,
                            showDivider = index < prompt.pendingMedications.lastIndex
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color(0xFFF3F5F9))
                            .bouncyClickable(pressedScale = 0.97f, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "稍后",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.MutedSlate
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(AppColors.PrimaryAction)
                            .bouncyClickable(pressedScale = 0.97f, onClick = onTakeNow),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "去服药",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingMedicationItemRow(
    medication: Medication,
    showDivider: Boolean
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MedicationPackageIcon(medication = medication, size = 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                text = medication.name,
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.InkDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (medication.isConditional) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFFFF3E0))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "按需",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFB45309)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = medication.formattedDosage(),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF36557F)
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 38.dp)
                    .height(0.6.dp)
                    .background(Color(0xFFE6EBF3))
            )
        }
    }
}
