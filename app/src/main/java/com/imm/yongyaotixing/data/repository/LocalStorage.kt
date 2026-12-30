package com.imm.yongyaotixing.data.repository

import android.content.Context
import com.google.gson.Gson
import com.imm.yongyaotixing.sync.FamilySyncPreferences
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.imm.yongyaotixing.data.model.BackupCodec
import com.imm.yongyaotixing.data.model.BackupImportSummary
import com.imm.yongyaotixing.data.model.DailyChecklist
import com.imm.yongyaotixing.data.model.DiscomfortStreak
import com.imm.yongyaotixing.data.model.DoseKey
import com.imm.yongyaotixing.data.model.HomeLayoutMode
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.MedicationNameSorter
import com.imm.yongyaotixing.data.model.ReminderLog
import com.imm.yongyaotixing.data.model.ReminderMode
import com.imm.yongyaotixing.data.model.ReminderSettings
import com.imm.yongyaotixing.data.model.Review
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.model.TakingProgress
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

class LocalStorage(context: Context) {
    private val appContext = context.applicationContext
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    private val medicationsFile get() = File(appContext.filesDir, "medications.json")
    private val reviewsFile get() = File(appContext.filesDir, "reviews.json")
    private val recordPrefs by lazy {
        appContext.getSharedPreferences(FamilySyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val recordSuffix get() = recordPrefs.getString(FamilySyncPreferences.RECORD_VERSION, null)
        ?.takeIf { it.isNotEmpty() }?.let { "_$it" }.orEmpty()
    private val logsFile get() = File(appContext.filesDir, "reminder_logs$recordSuffix.json")
    private val streakKey get() = KEY_DISCOMFORT_STREAKS + recordSuffix
    private val slotConfigsFile get() = File(appContext.filesDir, "slot_configs.json")

    // 按日期、时段分别保存已服和本次不需要的药品。
    private val dailyPrefs get() = appContext.getSharedPreferences("yongyaotixing_daily$recordSuffix", Context.MODE_PRIVATE)

    // 长期持久化设置（总控开关、提醒模式、排版、初始化标记、已调度时段追踪）
    private val settingsPrefs get() = appContext.getSharedPreferences("yongyaotixing_settings", Context.MODE_PRIVATE)

    companion object {
        private val fileLock = Any()

        private const val KEY_MASTER_ENABLED = "reminder_master_enabled"
        private const val KEY_REMINDER_MODE = "reminder_mode"
        private const val KEY_DEFAULT_REMINDER_TYPE = "default_reminder_type"
        private const val KEY_HOME_LAYOUT = "home_layout_mode"
        private const val KEY_LAST_BACKUP_URI = "last_backup_document_uri"
        private const val KEY_PINNED_CATEGORIES = "pinned_medication_categories"
        private const val KEY_CUSTOM_CATEGORIES = "custom_medication_categories"
        private const val KEY_CUSTOM_MED_ORDER = "medication_custom_order_enabled"
        private const val KEY_DISCOMFORT_STREAKS = "discomfort_streaks"
        private const val KEY_SCHEDULED_CODES = "scheduled_slot_codes"
        private const val KEY_TAKEN_DATE = "taken_date"
        private const val KEY_TAKEN_MAP = "taken_map"
        private const val KEY_SKIPPED_MAP = "skipped_map"
        private const val KEY_COMPLETED_SNAPSHOT_MAP = "completed_taken_snapshot"
        private const val KEY_SUPPLEMENTAL_REMINDED = "supplemental_reminded"

        // 首次默认固定在用药配置页展示的 1~2 排常见推荐分类
        val DEFAULT_PINNED_CATEGORIES: List<String> = listOf(
            "高血压", "糖尿病", "心脏病", "高血脂", "胃肠消化", "维生素"
        )

        // 内置完整疾病 / 用药分类推荐池（支持长名称完整展示）
        val ALL_BUILTIN_CATEGORIES: List<String> = listOf(
            "高血压", "糖尿病", "心脏病", "高血脂", "胃肠消化", "维生素",
            "心脑血管", "类风湿性关节炎", "甲状腺疾病", "痛风及高尿酸",
            "骨骼关节", "慢性支气管炎", "哮喘与呼吸", "慢性肾病",
            "肝胆护肝", "神经与睡眠", "皮肤过敏", "眼科用药",
            "妇科内分泌", "感冒发烧", "止痛消炎", "基础疾病"
        )
    }

    private fun writeTextAtomic(target: File, content: String) {
        synchronized(fileLock) {
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, "${target.name}.tmp")
            temp.writeText(content)
            if (!temp.renameTo(target)) {
                target.writeText(content)
                runCatching { temp.delete() }
            }
        }
    }

    private fun readTextSafe(target: File): String? = synchronized(fileLock) {
        if (!target.exists()) null else runCatching { target.readText() }.getOrNull()
    }

    fun getMedications(): List<Medication> = getMedications(strict = false)

    internal fun getMedications(strict: Boolean): List<Medication> {
        val raw = readTextSafe(medicationsFile) ?: run {
            check(!strict || !medicationsFile.exists()) { "无法读取本地用药方案" }
            return emptyList()
        }
        return try {
            val type = object : TypeToken<List<Medication>>() {}.type
            val list: List<Medication>? = gson.fromJson(raw, type)
            check(!strict || list != null)
            if (list.isNullOrEmpty()) {
                emptyList()
            } else {
                var changed = JsonParser.parseString(raw).asJsonArray.any { item ->
                    item.isJsonObject && item.asJsonObject.has("conditionRule")
                }
                val normalized = list.mapIndexed { idx, med ->
                    var current = med
                    @Suppress("USELESS_ELVIS")
                    val safePauseReason = (current.pauseReason as String?) ?: ""
                    @Suppress("USELESS_ELVIS")
                    val safeImagePath = (current.imagePath as String?) ?: ""
                    @Suppress("USELESS_ELVIS")
                    val safeNotes = (current.notes as String?) ?: ""
                    @Suppress("USELESS_ELVIS")
                    val safeSlots = (current.slots as List<String>?) ?: emptyList()
                    if (safePauseReason != current.pauseReason ||
                        safeImagePath != current.imagePath ||
                        safeNotes != current.notes ||
                        safeSlots != current.slots
                    ) {
                        changed = true
                        current = current.copy(
                            pauseReason = safePauseReason,
                            imagePath = safeImagePath,
                            notes = safeNotes,
                            slots = safeSlots
                        )
                    }
                    if (current.sortOrder == 0 && idx > 0 && list.all { it.sortOrder == 0 }) {
                        changed = true
                        current = current.copy(sortOrder = idx + 1)
                    }
                    if (current.pausedOnDateIso != null && current.pausedOnDateIso != todayKey()) {
                        changed = true
                        current = current.copy(enabled = true, pauseReason = "", pausedOnDateIso = null)
                    }
                    current
                }
                if (changed) saveMedications(normalized)
                if (isCustomMedicationOrderEnabled()) {
                    normalized.sortedBy { it.sortOrder }
                } else {
                    MedicationNameSorter.sortDefault(normalized).mapIndexed { index, med ->
                        med.copy(sortOrder = index + 1)
                    }
                }
            }
        } catch (error: Exception) {
            if (strict) throw error
            emptyList()
        }
    }

    fun saveMedications(medications: List<Medication>) {
        writeTextAtomic(medicationsFile, gson.toJson(medications))
    }

    fun addMedication(medication: Medication) {
        val list = getMedications().toMutableList()
        val nextOrder = (list.maxOfOrNull { it.sortOrder } ?: 0) + 1
        val item = if (medication.sortOrder == 0) medication.copy(sortOrder = nextOrder) else medication
        list.add(item)
        val finalList = if (isCustomMedicationOrderEnabled()) {
            list
        } else {
            MedicationNameSorter.sortDefault(list).mapIndexed { index, med ->
                med.copy(sortOrder = index + 1)
            }
        }
        saveMedications(finalList)
    }

    fun updateMedication(medication: Medication) {
        val list = getMedications().toMutableList()
        val index = list.indexOfFirst { it.id == medication.id }
        if (index >= 0) list[index] = medication
        val finalList = if (isCustomMedicationOrderEnabled()) {
            list
        } else {
            MedicationNameSorter.sortDefault(list).mapIndexed { idx, med ->
                med.copy(sortOrder = idx + 1)
            }
        }
        saveMedications(finalList)
    }

    fun deleteMedication(id: String) {
        val list = getMedications().filter { it.id != id }
        saveMedications(list)
    }

    // ── 板块提醒时间配置（纯净空起始，无默认填充数据）──
    fun getSlotConfigs(): List<SlotConfig> = getSlotConfigs(strict = false)

    internal fun getSlotConfigs(strict: Boolean): List<SlotConfig> {
        val raw = readTextSafe(slotConfigsFile) ?: run {
            check(!strict || !slotConfigsFile.exists()) { "无法读取本地用药方案" }
            return emptyList()
        }
        return try {
            val type = object : TypeToken<List<SlotConfig>>() {}.type
            val list: List<SlotConfig>? = gson.fromJson(raw, type)
            check(!strict || list != null)
            if (list.isNullOrEmpty()) {
                emptyList()
            } else {
                list.map { cfg ->
                    val safeLabel = cfg.displayLabel()
                    @Suppress("USELESS_ELVIS")
                    val rawLabel = (cfg.label as String?) ?: ""
                    if (rawLabel.isBlank()) cfg.copy(label = safeLabel) else cfg
                }.sortedBy { it.totalMinutes() }
            }
        } catch (error: Exception) {
            if (strict) throw error
            emptyList()
        }
    }

    fun saveSlotConfigs(configs: List<SlotConfig>) {
        writeTextAtomic(slotConfigsFile, gson.toJson(configs.sortedBy { it.totalMinutes() }))
    }

    /** 在同一把文件锁下复核发出请求时的版本，防止慢响应覆盖刚保存的编辑。 */
    internal fun applyFamilyPlan(
        oldSlots: List<SlotConfig>, oldMeds: List<Medication>,
        slots: List<SlotConfig>, meds: List<Medication>
    ): Boolean = synchronized(fileLock) {
        if (getSlotConfigs(true) != oldSlots || getMedications(true) != oldMeds) return@synchronized false
        val customOrder = isCustomMedicationOrderEnabled()
        try {
            saveSlotConfigs(slots)
            saveMedications(meds)
            if (!customOrder && MedicationNameSorter.sortDefault(meds) != meds) {
                setCustomMedicationOrderEnabled(true)
            }
        } catch (error: Exception) {
            saveSlotConfigs(oldSlots)
            saveMedications(oldMeds)
            throw error
        }
        true
    }

    // ── 已调度时段追踪（用于安全取消已删除的自定义时段闹钟，避免幽灵闹钟）──
    fun getScheduledSlotCodes(): Set<String> =
        settingsPrefs.getStringSet(KEY_SCHEDULED_CODES, emptySet())?.toSet() ?: emptySet()

    fun saveScheduledSlotCodes(codes: Set<String>) {
        settingsPrefs.edit().putStringSet(KEY_SCHEDULED_CODES, codes).apply()
    }

    // ── 全局默认提醒方案配置（存放在 settingsPrefs，彻底隔离每日打卡清空）──
    fun getReminderSettings(): ReminderSettings {
        // 兼容一次性旧版本迁移
        if (!settingsPrefs.contains(KEY_MASTER_ENABLED) && dailyPrefs.contains(KEY_MASTER_ENABLED)) {
            val legacyEnabled = dailyPrefs.getBoolean(KEY_MASTER_ENABLED, true)
            val legacyMode = dailyPrefs.getString(KEY_REMINDER_MODE, ReminderMode.STRONG.name)
                ?: ReminderMode.STRONG.name
            settingsPrefs.edit()
                .putBoolean(KEY_MASTER_ENABLED, legacyEnabled)
                .putString(KEY_REMINDER_MODE, legacyMode)
                .apply()
            dailyPrefs.edit()
                .remove(KEY_MASTER_ENABLED)
                .remove(KEY_REMINDER_MODE)
                .apply()
        }
        val enabled = settingsPrefs.getBoolean(KEY_MASTER_ENABLED, true)
        val modeName = settingsPrefs.getString(KEY_REMINDER_MODE, ReminderMode.STRONG.name)
        val mode = runCatching { ReminderMode.valueOf(modeName ?: ReminderMode.STRONG.name) }
            .getOrDefault(ReminderMode.STRONG)
        val defaultTypeName = settingsPrefs.getString(KEY_DEFAULT_REMINDER_TYPE, null)
        @Suppress("DEPRECATION")
        val parsed = defaultTypeName?.let { raw ->
            runCatching { SlotReminderType.valueOf(raw) }.getOrNull()
        }
        val defaultType = when {
            parsed == SlotReminderType.FLOATING -> SlotReminderType.ALARM
            parsed != null -> parsed
            mode == ReminderMode.WEAK -> SlotReminderType.ALARM
            else -> SlotReminderType.FULL_SCREEN
        }
        return ReminderSettings(
            masterEnabled = enabled,
            mode = mode,
            defaultReminderType = defaultType
        )
    }

    fun saveReminderSettings(settings: ReminderSettings) {
        val resolvedType = settings.resolvedDefaultType()
        settingsPrefs.edit()
            .putBoolean(KEY_MASTER_ENABLED, settings.masterEnabled)
            .putString(KEY_REMINDER_MODE, ReminderMode.STRONG.name)
            .putString(KEY_DEFAULT_REMINDER_TYPE, resolvedType.name)
            .apply()
    }

    // ── 首页显示排版模式 ──
    fun getHomeLayoutMode(): HomeLayoutMode {
        val raw = settingsPrefs.getString(KEY_HOME_LAYOUT, HomeLayoutMode.GRID.name)
        return runCatching { HomeLayoutMode.valueOf(raw ?: HomeLayoutMode.GRID.name) }
            .getOrDefault(HomeLayoutMode.GRID)
    }

    fun saveHomeLayoutMode(mode: HomeLayoutMode) {
        settingsPrefs.edit()
            .putString(KEY_HOME_LAYOUT, mode.name)
            .apply()
    }

    // ── 今日各时段逐个服药打卡进度（按日期自动隔离，不调用 clear() 避免误删其他键）──
    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun getTodayTakenMedIds() = getTakenMedIds(todayKey())

    internal fun getTakenMedIds(dateIso: String) = readIds(KEY_TAKEN_MAP, dateIso)

    internal fun getSkippedMedIds(dateIso: String) = readIds(KEY_SKIPPED_MAP, dateIso)

    private fun readIds(key: String, dateIso: String, strict: Boolean = false): Map<String, Set<String>> {
        // 升级前的当天进度继续可读，之后只写按计划日期区分的记录。
        val json = dailyPrefs.getString("$key:$dateIso", null)
            ?: dailyPrefs.getString(key, null)?.takeIf { dailyPrefs.getString(KEY_TAKEN_DATE, "") == dateIso }
            ?: return emptyMap()
        return try {
            val type = object : TypeToken<Map<String, Set<String>>>() {}.type
            gson.fromJson(json, type) ?: emptyMap()
        } catch (error: Exception) {
            if (strict) throw error
            emptyMap()
        }
    }

    internal fun syncDoses(dateIso: String) = synchronized(fileLock) {
        val taken = readIds(KEY_TAKEN_MAP, dateIso, strict = true)
        val skipped = readIds(KEY_SKIPPED_MAP, dateIso, strict = true)
        (taken.keys + skipped.keys).associateWith { code ->
            taken[code].orEmpty() to skipped[code].orEmpty()
        }
    }

    internal fun getDoseProgress(todayIso: String): Map<DoseKey, TakingProgress> = synchronized(fileLock) {
        buildMap {
            for (date in listOf(todayIso, LocalDate.parse(todayIso).plusDays(1).toString())) {
                val taken = getTakenMedIds(date)
                val skipped = readIds(KEY_SKIPPED_MAP, date)
                for (code in taken.keys + skipped.keys) {
                    put(DoseKey(date, code), TakingProgress(taken[code].orEmpty(), skipped[code].orEmpty()))
                }
            }
        }
    }

    internal fun saveDoseProgress(dose: DoseKey, progress: TakingProgress) = synchronized(fileLock) {
        val (date, code) = dose
        val taken = getTakenMedIds(date) + (code to progress.taken)
        val skipped = readIds(KEY_SKIPPED_MAP, date) + (code to progress.skipped)
        val edit = dailyPrefs.edit()
        val today = todayKey()
        dailyPrefs.all.keys.filter {
            (it.startsWith("$KEY_TAKEN_MAP:") ||
                it.startsWith("$KEY_SKIPPED_MAP:") ||
                it.startsWith("$KEY_COMPLETED_SNAPSHOT_MAP:") ||
                it.startsWith("$KEY_SUPPLEMENTAL_REMINDED:")) &&
                it.substringAfter(':') < today
        }.forEach { edit.remove(it) }
        edit.putString("$KEY_TAKEN_MAP:$date", gson.toJson(taken))
            .putString("$KEY_SKIPPED_MAP:$date", gson.toJson(skipped))
            .apply()
    }

    /** 读取指定日期各时段上一次完成服药时的已服药品快照（用于二次补服区分“已吃过”与“刚吃的”及补服弹窗判断）。 */
    fun getCompletedTakenSnapshot(dateIso: String): Map<String, Set<String>> = synchronized(fileLock) {
        val json = dailyPrefs.getString("$KEY_COMPLETED_SNAPSHOT_MAP:$dateIso", null) ?: return emptyMap()
        return try {
            val type = object : TypeToken<Map<String, Set<String>>>() {}.type
            gson.fromJson<Map<String, Set<String>>>(json, type)
                ?.filterValues { it.isNotEmpty() }
                ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** 记录指定日期与时段完成服药后的已服药品 ID 快照。 */
    fun saveCompletedTakenSnapshot(dateIso: String, slotCode: String, takenIds: Set<String>) = synchronized(fileLock) {
        val current = getCompletedTakenSnapshot(dateIso).toMutableMap()
        if (takenIds.isEmpty()) {
            current.remove(slotCode)
        } else {
            current[slotCode] = takenIds
        }
        val edit = dailyPrefs.edit()
        val today = todayKey()
        dailyPrefs.all.keys.filter {
            it.startsWith("$KEY_COMPLETED_SNAPSHOT_MAP:") && it.substringAfter(':') < today
        }.forEach { edit.remove(it) }
        if (current.isEmpty()) {
            edit.remove("$KEY_COMPLETED_SNAPSHOT_MAP:$dateIso")
        } else {
            edit.putString("$KEY_COMPLETED_SNAPSHOT_MAP:$dateIso", gson.toJson(current))
        }
        edit.apply()
    }

    /** 当用户撤销某颗药的已服状态时，同步从已完成快照中剔除，避免重新打卡时误判为“之前已吃过”。 */
    fun retainCompletedTakenSnapshot(dateIso: String, slotCode: String, currentTakenIds: Set<String>) =
        synchronized(fileLock) {
            val current = getCompletedTakenSnapshot(dateIso)
            val prior = current[slotCode] ?: return@synchronized
            val retained = prior.intersect(currentTakenIds)
            if (retained != prior) {
                saveCompletedTakenSnapshot(dateIso, slotCode, retained)
            }
        }

    /** 读取当天已弹出过“当前阶段新增待服药”提醒的时段集合（每个阶段只提醒一次）。 */
    fun getSupplementalRemindedSlots(dateIso: String): Set<String> = synchronized(fileLock) {
        dailyPrefs.getStringSet("$KEY_SUPPLEMENTAL_REMINDED:$dateIso", emptySet())?.toSet() ?: emptySet()
    }

    fun markSupplementalRemindedSlot(dateIso: String, slotCode: String) = synchronized(fileLock) {
        val next = getSupplementalRemindedSlots(dateIso) + slotCode
        val edit = dailyPrefs.edit()
        val today = todayKey()
        dailyPrefs.all.keys.filter {
            it.startsWith("$KEY_SUPPLEMENTAL_REMINDED:") && it.substringAfter(':') < today
        }.forEach { edit.remove(it) }
        edit.putStringSet("$KEY_SUPPLEMENTAL_REMINDED:$dateIso", next).apply()
    }

    /**
     * 检查今日指定时段所有必吃药是否已全部服完
     */
    fun isSlotCompletedToday(slotCode: String): Boolean {
        val slotConfigs = getSlotConfigs()
        val firstCode = slotConfigs.firstOrNull()?.code
        val todayIso = todayKey()
        val regularMeds = getMedications().filter {
            it.isDueOn(todayIso) && !it.isConditional &&
                (it.slots.contains(slotCode) || (it.slots.isEmpty() && slotCode == firstCode))
        }
        if (regularMeds.isEmpty()) return false
        val takenIds = getTodayTakenMedIds()[slotCode] ?: emptySet()
        return regularMeds.all { takenIds.contains(it.id) }
    }

    // ── 门诊复查记录 ──
    fun getReviews(): List<Review> {
        val raw = readTextSafe(reviewsFile) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<Review>>() {}.type
            val list: List<Review>? = gson.fromJson(raw, type)
            list?.map { review ->
                @Suppress("USELESS_ELVIS")
                val safeItems = (review.items as List<com.imm.yongyaotixing.data.model.ReviewItem>?) ?: emptyList()
                if (safeItems != review.items) review.copy(items = safeItems) else review
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveReviews(reviews: List<Review>) {
        writeTextAtomic(reviewsFile, gson.toJson(reviews))
    }

    fun addReview(review: Review) {
        val list = getReviews().toMutableList()
        list.add(0, review)
        saveReviews(list)
    }

    fun updateReview(review: Review) {
        val list = getReviews().toMutableList()
        val index = list.indexOfFirst { it.id == review.id }
        if (index >= 0) list[index] = review
        saveReviews(list)
    }

    fun deleteReview(id: String) {
        val list = getReviews().filter { it.id != id }
        saveReviews(list)
    }

    /** 清理已弃用的历史复查记录缓存文件（不影响服药打卡日志 reminder_logs）。 */
    fun clearLegacyReviewsCache() {
        synchronized(fileLock) {
            if (reviewsFile.exists()) {
                runCatching { reviewsFile.delete() }
            }
        }
    }

    // ── 服药打卡历史日志（纯净空起始，无模拟测试日志）──
    fun getReminderLogs(): List<ReminderLog> {
        val raw = readTextSafe(logsFile) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<ReminderLog>>() {}.type
            val list: List<ReminderLog>? = gson.fromJson(raw, type)
            if (list.isNullOrEmpty()) {
                emptyList()
            } else {
                var changed = false
                val normalized = list.map { log ->
                    @Suppress("USELESS_ELVIS")
                    val currentIso = (log.dateIso as String?) ?: ""
                    val resolvedIso = log.resolvedDateIso()
                    if (currentIso != resolvedIso && resolvedIso.isNotBlank()) {
                        changed = true
                        log.copy(dateIso = resolvedIso)
                    } else {
                        log
                    }
                }
                if (changed) saveLogs(normalized)
                normalized
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // 只更新当日的完成标记。按需药确认、停用或恢复不改变原打卡时间和药名。
    internal fun refreshDayCompletion(checklist: DailyChecklist): List<ReminderLog> = synchronized(fileLock) {
        val logs = getReminderLogs()
        val updated = logs.map(checklist::withCompletion)
        if (updated != logs) saveLogs(updated)
        updated
    }

    /** 每个时段当天只更新同一份服药明细，避免必吃药和后续按需药重复计数。 */
    internal fun updateDoseLog(slot: SlotConfig, taken: List<Medication>, timestamp: Long, checklist: DailyChecklist): List<ReminderLog> =
        synchronized(fileLock) {
            val iso = checklist.dateIso
            val id = "dose_${iso}_${slot.code}"
            val logs = getReminderLogs().filterNot { it.id == id }
            val updated = if (taken.isEmpty()) logs else {
                val log = ReminderLog(
                    id = id,
                    date = LocalDate.parse(iso).let { "${it.monthValue}月${it.dayOfMonth}日" },
                    dateIso = iso,
                    timeStr = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(timestamp)),
                    slotCode = slot.code,
                    slotLabel = "${slot.displayLabel()}服药",
                    totalCount = taken.size,
                    hasPrnTaken = taken.any { it.isConditional },
                    summary = "${slot.displayLabel()} (${slot.formattedTime()}) · " +
                        taken.joinToString(" → ") { it.name },
                    timestamp = timestamp
                )
                // 日历按第一次实际服药累计，不按时段条数截断历史。
                listOf(log) + logs
            }
            updated.map(checklist::withCompletion).also(::saveLogs)
        }

    private fun saveLogs(logs: List<ReminderLog>) {
        writeTextAtomic(logsFile, gson.toJson(logs))
    }

    fun getLastBackupUri(): String? =
        settingsPrefs.getString(KEY_LAST_BACKUP_URI, null)

    fun saveLastBackupUri(uriString: String) {
        settingsPrefs.edit().putString(KEY_LAST_BACKUP_URI, uriString).apply()
    }

    // ── 用药 / 疾病分类（已固定列表 + 自定义类别持久化）──
    fun getPinnedCategories(): List<String> {
        if (!settingsPrefs.contains(KEY_PINNED_CATEGORIES)) {
            return DEFAULT_PINNED_CATEGORIES
        }
        val json = settingsPrefs.getString(KEY_PINNED_CATEGORIES, null) ?: return DEFAULT_PINNED_CATEGORIES
        return try {
            val type = object : TypeToken<List<String>>() {}.type
            val parsed: List<String>? = gson.fromJson(json, type)
            parsed?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct() ?: emptyList()
        } catch (_: Exception) {
            DEFAULT_PINNED_CATEGORIES
        }
    }

    fun savePinnedCategories(categories: List<String>) {
        val clean = categories.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        settingsPrefs.edit().putString(KEY_PINNED_CATEGORIES, gson.toJson(clean)).apply()
    }

    fun getCustomCategories(): List<String> {
        val json = settingsPrefs.getString(KEY_CUSTOM_CATEGORIES, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<String>>() {}.type
            val parsed: List<String>? = gson.fromJson(json, type)
            parsed?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveCustomCategories(categories: List<String>) {
        val clean = categories.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        settingsPrefs.edit().putString(KEY_CUSTOM_CATEGORIES, gson.toJson(clean)).apply()
    }

    fun isCustomMedicationOrderEnabled(): Boolean =
        settingsPrefs.getBoolean(KEY_CUSTOM_MED_ORDER, false)

    fun setCustomMedicationOrderEnabled(enabled: Boolean) {
        settingsPrefs.edit().putBoolean(KEY_CUSTOM_MED_ORDER, enabled).apply()
    }

    // ── 连续「不需要服」天数追踪（按药 ID 记录连续跳过日期）──
    fun getDiscomfortStreaks(): Map<String, DiscomfortStreak> = synchronized(fileLock) {
        val raw = settingsPrefs.getString(streakKey, null) ?: return emptyMap()
        return try {
            val type = object : TypeToken<Map<String, DiscomfortStreak>>() {}.type
            val parsed = gson.fromJson<Map<String, DiscomfortStreak>>(raw, type) ?: return emptyMap()
            parsed.mapValues { (_, v) ->
                @Suppress("USELESS_ELVIS")
                val safeDates = (v.dates as List<String>?).orEmpty()
                DiscomfortStreak(dates = safeDates, lastPromptedDateIso = v.lastPromptedDateIso)
            }.filterValues { it.dates.isNotEmpty() }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveDiscomfortStreaks(streaks: Map<String, DiscomfortStreak>) = synchronized(fileLock) {
        val edit = settingsPrefs.edit()
        if (streaks.isEmpty()) {
            edit.remove(streakKey)
        } else {
            edit.putString(streakKey, gson.toJson(streaks))
        }
        edit.apply()
    }

    fun clearDiscomfortStreak(medId: String) = synchronized(fileLock) {
        val current = getDiscomfortStreaks()
        if (medId in current) {
            saveDiscomfortStreaks(current - medId)
        }
    }

    // ── 纯本地离线精简备份导出与恢复（v2 裁剪冗余字段，兼容导入 v1）──
    fun exportBackupJson(): String = BackupCodec.encodeCompact(
        gson = gson,
        slotConfigs = getSlotConfigs(),
        medications = getMedications(),
        homeLayoutMode = getHomeLayoutMode(),
        reviews = emptyList(),
        reminderLogs = getReminderLogs()
    )

    fun importBackupJson(json: String): Result<BackupImportSummary> = runCatching {
        val restored = BackupCodec.decode(gson, json)
        saveSlotConfigs(restored.slotConfigs)
        saveMedications(restored.medications)
        saveReminderSettings(restored.reminderSettings)
        saveHomeLayoutMode(restored.homeLayoutMode)
        clearLegacyReviewsCache()
        saveLogs(restored.reminderLogs)
        BackupImportSummary(
            medicationCount = restored.medications.size,
            slotCount = restored.slotConfigs.size,
            reviewCount = 0,
            logCount = restored.reminderLogs.size
        )
    }
}
