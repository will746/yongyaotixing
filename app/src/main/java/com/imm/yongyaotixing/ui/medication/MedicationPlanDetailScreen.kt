package com.imm.yongyaotixing.ui.medication

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.TimeSlot
import com.imm.yongyaotixing.ui.components.LightPageTopBar
import com.imm.yongyaotixing.ui.components.MedicationPackageVisual
import com.imm.yongyaotixing.ui.theme.AppColors

/** 用药方案的只读核对页；名称、剂量和周期优先在首屏呈现。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedicationPlanDetailScreen(
    medication: Medication,
    slotConfigs: List<SlotConfig>,
    onBack: () -> Unit
) {
    val packageColor = runCatching {
        Color(android.graphics.Color.parseColor(medication.color))
    }.getOrDefault(AppColors.PrimaryBlue)
    val sortedSlots = medication.slots.sortedBy { code ->
        slotConfigs.firstOrNull { it.code == code }?.totalMinutes()
            ?: TimeSlot.entries.firstOrNull { it.code == code }?.let { it.defaultHour * 60 + it.defaultMinute }
            ?: Int.MAX_VALUE
    }
    val weekdays = medication.weekdays?.filter { it in 1..7 }?.distinct()?.sorted().orEmpty()
    val daysText = if (weekdays.isEmpty() || weekdays.size == 7) "每天" else
        "每周" + weekdays.joinToString("、") { listOf("一", "二", "三", "四", "五", "六", "日")[it - 1] }
    val frequencyText = when {
        medication.isConditional -> "按需服用"
        sortedSlots.isEmpty() -> "$daysText · 未设置时间"
        else -> "$daysText · ${sortedSlots.size} 次/天"
    }
    val statusLabel = when {
        medication.enabled -> "服用中"
        medication.pausedOnDateIso != null -> "今天暂停"
        else -> "已停用"
    }

    Column(modifier = Modifier.fillMaxSize().background(AppColors.PageBg)) {
        LightPageTopBar(title = "用药清单", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DetailCard {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(packageColor.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        MedicationPackageVisual(
                            name = "",
                            packageType = medication.packageType.ifBlank { medication.pillType },
                            themeColor = packageColor,
                            size = 38.dp,
                            showPackageShape = true
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            medication.name,
                            color = AppColors.InkDark,
                            fontSize = 21.sp,
                            lineHeight = 27.sp,
                            fontWeight = FontWeight.Bold
                        )
                        medication.manufacturer?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(4.dp))
                            Text(it, color = AppColors.MutedSlate, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        statusLabel,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (medication.enabled) AppColors.SoftBlueBg else Color(0xFFF0F1F4))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        color = if (medication.enabled) AppColors.PrimaryBlue else AppColors.MutedSlate,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (medication.categoryList().isNotEmpty()) {
                    Text(
                        medication.categoryList().joinToString(" · "),
                        color = AppColors.MutedSlate,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            DetailCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(modifier = Modifier.weight(1f)) {
                        DetailLabel("服用频率")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            frequencyText,
                            color = AppColors.InkDark,
                            fontSize = 17.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(0.72f)) {
                        DetailLabel("每次服用")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            medication.formattedDosage(),
                            color = AppColors.PrimaryBlue,
                            fontSize = 21.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            DetailCard {
                Text("服药时间", color = AppColors.InkDark, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (sortedSlots.isEmpty()) {
                    Text("未设置", color = AppColors.MutedSlate, fontSize = 14.sp)
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        sortedSlots.forEach { code ->
                            val config = slotConfigs.firstOrNull { it.code == code }
                            val time = config?.formattedTime()
                                ?: TimeSlot.entries.firstOrNull { it.code == code }?.timeDesc
                                ?: "时间未设置"
                            Text(
                                "$time  ${SlotConfig.resolveLabel(code, slotConfigs)}",
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(AppColors.SoftBlueBg)
                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                color = AppColors.InkDark,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            DetailCard {
                Text("功效与备忘", color = AppColors.InkDark, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (medication.purpose.isNotBlank()) DetailTextRow("功效", medication.purpose)
                if (medication.notes.isNotBlank()) DetailTextRow("备忘", medication.notes)
                if (!medication.enabled && medication.pausedOnDateIso == null && medication.pauseReason.isNotBlank()) {
                    DetailTextRow("停用说明", medication.pauseReason)
                }
                if (medication.purpose.isBlank() && medication.notes.isBlank() && medication.pauseReason.isBlank()) {
                    Text("暂无补充说明", color = AppColors.MutedSlate, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun DetailCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
private fun DetailTextRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, modifier = Modifier.width(56.dp), color = AppColors.MutedSlate, fontSize = 12.sp, lineHeight = 20.sp)
        Text(value, modifier = Modifier.weight(1f), color = AppColors.InkDark, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun DetailLabel(text: String) {
    Text(text, color = AppColors.MutedSlate, fontSize = 12.sp, fontWeight = FontWeight.Medium)
}
