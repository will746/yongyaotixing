package com.imm.yongyaotixing.data.model

import com.google.gson.Gson
import com.google.gson.JsonParser

/**
 * 精简版离线备份模型（version = 2）：
 * 仅保留换机恢复所需的业务核心字段，彻底裁剪历史兼容冗余字段与空值，显著减小备份体积，
 * 同时向后 100% 兼容导入旧版 version = 1 备份文件。
 */
data class CompactBackupV2(
    val version: Int = CURRENT_VERSION,
    val exportedAt: Long = System.currentTimeMillis(),
    val homeLayoutMode: HomeLayoutMode = HomeLayoutMode.GRID,
    val slotConfigs: List<BackupSlot> = emptyList(),
    val medications: List<BackupMedication> = emptyList(),
    val reviews: List<BackupReview> = emptyList(),
    val reminderLogs: List<BackupLog> = emptyList()
) {
    companion object {
        const val CURRENT_VERSION = 2
    }
}

data class BackupSlot(
    val code: String,
    val label: String,
    val hour: Int,
    val minute: Int,
    val reminderType: SlotReminderType = SlotReminderType.FULL_SCREEN,
    val earlyReminderEnabled: Boolean = true,
    val earlyReminderMinutes: Int = SlotConfig.DEFAULT_EARLY_REMINDER_MINUTES
)

data class BackupMedication(
    val id: String,
    val name: String,
    val category: String,
    val purpose: String? = null,
    val packageType: String = "small_box",
    val dosageValue: Float = 1f,
    val dosageUnit: String = "片",
    val isConditional: Boolean = false,
    val slots: List<String> = emptyList(),
    val enabled: Boolean = true,
    val pauseReason: String? = null,
    val sortOrder: Int = 0,
    val color: String = "#1677FF",
    val notes: String? = null,
    val manufacturer: String? = null,
    val weekdays: List<Int>? = null
)

data class BackupReview(
    val id: String,
    val date: String,
    val hospital: String? = null,
    val department: String? = null,
    val doctor: String? = null,
    val items: List<BackupReviewItem>? = null,
    val notes: String? = null
)

data class BackupReviewItem(
    val name: String,
    val value: String,
    val unit: String? = null,
    val referenceRange: String? = null
)

data class BackupLog(
    val id: String,
    val dateIso: String,
    val timeStr: String,
    val slotCode: String,
    val slotLabel: String,
    val totalCount: Int,
    val hasPrnTaken: Boolean? = null,
    val summary: String,
    val timestamp: Long,
    val dayComplete: Boolean? = null,
    val slotComplete: Boolean? = null
)

data class RestoredBackupBundle(
    val slotConfigs: List<SlotConfig>,
    val medications: List<Medication>,
    val reminderSettings: ReminderSettings,
    val homeLayoutMode: HomeLayoutMode,
    val reviews: List<Review>,
    val reminderLogs: List<ReminderLog>
)

object BackupCodec {

    fun encodeCompact(
        gson: Gson,
        slotConfigs: List<SlotConfig>,
        medications: List<Medication>,
        homeLayoutMode: HomeLayoutMode,
        reviews: List<Review>,
        reminderLogs: List<ReminderLog>,
        exportedAt: Long = System.currentTimeMillis()
    ): String {
        val compact = CompactBackupV2(
            version = CompactBackupV2.CURRENT_VERSION,
            exportedAt = exportedAt,
            homeLayoutMode = homeLayoutMode,
            slotConfigs = slotConfigs.sortedBy { it.totalMinutes() }.map { cfg ->
                BackupSlot(
                    code = cfg.code,
                    label = cfg.displayLabel(),
                    hour = cfg.hour,
                    minute = cfg.minute,
                    reminderType = cfg.effectiveReminderType().takeUnless { it == SlotReminderType.OFF }
                        ?: SlotReminderType.FULL_SCREEN,
                    earlyReminderEnabled = cfg.earlyReminderEnabled,
                    earlyReminderMinutes = cfg.resolvedEarlyMinutes()
                )
            },
            medications = medications.sortedBy { it.sortOrder }.map { med ->
                BackupMedication(
                    id = med.id,
                    name = med.name,
                    category = med.category,
                    purpose = med.purpose.trim().takeIf { it.isNotEmpty() },
                    packageType = med.packageType.ifBlank { med.pillType.ifBlank { "small_box" } },
                    dosageValue = med.dosageValue,
                    dosageUnit = med.dosageUnit,
                    isConditional = med.isConditional,
                    slots = med.slots,
                    enabled = med.enabled || med.pausedOnDateIso != null,
                    pauseReason = if (!med.enabled && med.pausedOnDateIso == null) med.pauseReason.trim().takeIf { it.isNotEmpty() } else null,
                    sortOrder = med.sortOrder,
                    color = med.color,
                    notes = med.notes.trim().takeIf { it.isNotEmpty() },
                    manufacturer = med.manufacturer?.trim()?.takeIf { it.isNotEmpty() },
                    weekdays = med.weekdays
                )
            },
            reviews = reviews.map { rev ->
                val cleanItems = rev.items.map { item ->
                    BackupReviewItem(
                        name = item.name,
                        value = item.value,
                        unit = item.unit.trim().takeIf { it.isNotEmpty() },
                        referenceRange = item.referenceRange.trim().takeIf { it.isNotEmpty() }
                    )
                }.takeIf { it.isNotEmpty() }
                BackupReview(
                    id = rev.id,
                    date = rev.date,
                    hospital = rev.hospital.trim().takeIf { it.isNotEmpty() },
                    department = rev.department.trim().takeIf { it.isNotEmpty() },
                    doctor = rev.doctor.trim().takeIf { it.isNotEmpty() },
                    items = cleanItems,
                    notes = rev.notes.trim().takeIf { it.isNotEmpty() }
                )
            },
            reminderLogs = reminderLogs.map { log ->
                BackupLog(
                    id = log.id,
                    dateIso = log.resolvedDateIso(),
                    timeStr = log.timeStr,
                    slotCode = log.slotCode,
                    slotLabel = log.slotLabel,
                    totalCount = log.totalCount,
                    hasPrnTaken = if (log.hasPrnTaken) true else null,
                    summary = log.summary,
                    timestamp = log.timestamp,
                    dayComplete = log.dayComplete,
                    slotComplete = log.slotComplete
                )
            }
        )
        return gson.toJson(compact)
    }

    fun decode(gson: Gson, json: String): RestoredBackupBundle {
        val root = JsonParser.parseString(json)
        require(root != null && root.isJsonObject) { "备份文件内容为空或格式无效" }
        val version = root.asJsonObject.get("version")?.asInt ?: 1

        if (version >= CompactBackupV2.CURRENT_VERSION) {
            val v2 = gson.fromJson(root, CompactBackupV2::class.java)
                ?: throw IllegalArgumentException("备份文件内容为空或格式无效")
            val slots = v2.slotConfigs.map { s ->
                @Suppress("DEPRECATION")
                val safeType = when (s.reminderType) {
                    null, SlotReminderType.OFF -> SlotReminderType.FULL_SCREEN
                    SlotReminderType.FLOATING -> SlotReminderType.ALARM
                    else -> s.reminderType
                }
                SlotConfig(
                    code = s.code,
                    hour = s.hour.coerceIn(0, 23),
                    minute = s.minute.coerceIn(0, 59),
                    reminderEnabled = true,
                    earlyReminderEnabled = s.earlyReminderEnabled,
                    label = s.label,
                    reminderType = safeType,
                    earlyReminderMinutes = SlotConfig.validEarlyMinutes(s.earlyReminderMinutes)
                )
            }.sortedBy { it.totalMinutes() }

            val meds = v2.medications.mapIndexed { idx, m ->
                Medication(
                    id = m.id,
                    name = m.name,
                    category = m.category,
                    purpose = m.purpose.orEmpty(),
                    packageType = m.packageType,
                    pillType = m.packageType,
                    dosageValue = m.dosageValue,
                    dosageUnit = m.dosageUnit,
                    isConditional = m.isConditional,
                    timesPerDay = m.slots.size,
                    slots = m.slots,
                    enabled = m.enabled,
                    pauseReason = m.pauseReason.orEmpty(),
                    sortOrder = if (m.sortOrder > 0) m.sortOrder else idx + 1,
                    color = m.color,
                    notes = m.notes.orEmpty(),
                    manufacturer = m.manufacturer,
                    weekdays = m.weekdays,
                    dosagePerTime = m.dosageValue,
                    unit = m.dosageUnit
                )
            }

            val reviews = v2.reviews.map { r ->
                Review(
                    id = r.id,
                    date = r.date,
                    hospital = r.hospital.orEmpty(),
                    department = r.department.orEmpty(),
                    doctor = r.doctor.orEmpty(),
                    items = r.items.orEmpty().map { item ->
                        ReviewItem(
                            name = item.name,
                            value = item.value,
                            unit = item.unit.orEmpty(),
                            referenceRange = item.referenceRange.orEmpty()
                        )
                    },
                    notes = r.notes.orEmpty()
                )
            }

            val logs = v2.reminderLogs.map { l ->
                ReminderLog(
                    id = l.id,
                    date = "",
                    dateIso = l.dateIso,
                    timeStr = l.timeStr,
                    slotCode = l.slotCode,
                    slotLabel = l.slotLabel,
                    totalCount = l.totalCount,
                    hasPrnTaken = l.hasPrnTaken == true,
                    summary = l.summary,
                    timestamp = l.timestamp,
                    dayComplete = l.dayComplete,
                    slotComplete = l.slotComplete
                )
            }

            val defaultType = slots.firstOrNull()?.effectiveReminderType() ?: SlotReminderType.FULL_SCREEN
            return RestoredBackupBundle(
                slotConfigs = slots,
                medications = meds,
                reminderSettings = ReminderSettings(
                    masterEnabled = true,
                    mode = ReminderMode.STRONG,
                    defaultReminderType = defaultType
                ),
                homeLayoutMode = v2.homeLayoutMode,
                reviews = reviews,
                reminderLogs = logs
            )
        }

        // 兼容旧版 version = 1 备份文件
        val v1 = gson.fromJson(root, AppBackupData::class.java)
            ?: throw IllegalArgumentException("备份文件内容为空或格式无效")
        return RestoredBackupBundle(
            slotConfigs = v1.slotConfigs,
            medications = v1.medications,
            reminderSettings = v1.reminderSettings,
            homeLayoutMode = v1.homeLayoutMode,
            reviews = v1.reviews,
            reminderLogs = v1.reminderLogs
        )
    }
}
