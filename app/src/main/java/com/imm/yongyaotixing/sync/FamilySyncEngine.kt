package com.imm.yongyaotixing.sync

import com.google.gson.Gson
import com.imm.yongyaotixing.data.model.BackupLog
import com.imm.yongyaotixing.data.model.BackupMedication
import com.imm.yongyaotixing.data.model.BackupSlot
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.repository.LocalStorage

/**
 * 同步读写本地数据的轻量适配器，方便生产环境对接 LocalStorage 以及单元测试注入内存实现。
 */
interface FamilySyncLocalData {
    fun todayIso(): String
    fun getSlotConfigs(): List<SlotConfig>
    fun saveSlotConfigs(configs: List<SlotConfig>)
    fun getMedications(): List<Medication>
    fun saveMedications(medications: List<Medication>)
    fun applyPlan(oldSlots: List<SlotConfig>, oldMeds: List<Medication>, slots: List<SlotConfig>, meds: List<Medication>): Boolean {
        if (getSlotConfigs().sortedBy { it.totalMinutes() } != oldSlots || getMedications().sortedBy { it.sortOrder } != oldMeds) return false
        saveSlotConfigs(slots)
        saveMedications(meds)
        return true
    }
    fun getReminderLogs(): List<ReminderLogEntry>
    fun getTodayDoses(todayIso: String): Map<String, Pair<Set<String>, Set<String>>>
}

data class ReminderLogEntry(
    val id: String,
    val dateIso: String,
    val timeStr: String,
    val slotCode: String,
    val slotLabel: String,
    val totalCount: Int,
    val hasPrnTaken: Boolean,
    val summary: String,
    val timestamp: Long
)

class LocalStorageSyncAdapter(private val storage: LocalStorage) : FamilySyncLocalData {
    override fun todayIso(): String = storage.todayKey()
    override fun getSlotConfigs(): List<SlotConfig> = storage.getSlotConfigs(strict = true)
    override fun saveSlotConfigs(configs: List<SlotConfig>) = storage.saveSlotConfigs(configs)
    override fun getMedications(): List<Medication> = storage.getMedications(strict = true)
    override fun saveMedications(medications: List<Medication>) = storage.saveMedications(medications)
    override fun getReminderLogs(): List<ReminderLogEntry> = storage.getReminderLogs().map { log ->
        ReminderLogEntry(
            id = log.id,
            dateIso = log.resolvedDateIso(),
            timeStr = log.timeStr,
            slotCode = log.slotCode,
            slotLabel = log.slotLabel,
            totalCount = log.totalCount,
            hasPrnTaken = log.hasPrnTaken,
            summary = log.summary,
            timestamp = log.timestamp
        )
    }

    override fun getTodayDoses(todayIso: String) = storage.syncDoses(todayIso)
    override fun applyPlan(
        oldSlots: List<SlotConfig>, oldMeds: List<Medication>, slots: List<SlotConfig>, meds: List<Medication>
    ) = storage.applyFamilyPlan(oldSlots, oldMeds, slots, meds)
}

class FamilySyncEngine(
    private val localData: FamilySyncLocalData,
    private val stateStore: FamilySyncStateStore,
    private val transport: FamilySyncTransport,
    private val gson: Gson = Gson(),
    private val deviceNameProvider: () -> String = { "Android" },
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val onRemoteConfigApplied: (List<SlotConfig>, List<Medication>) -> Unit = { _, _ -> }
) {
    constructor(
        storage: LocalStorage,
        stateStore: FamilySyncStateStore,
        transport: FamilySyncTransport,
        gson: Gson = Gson(),
        deviceNameProvider: () -> String = { "Android" },
        nowProvider: () -> Long = { System.currentTimeMillis() },
        onRemoteConfigApplied: (List<SlotConfig>, List<Medication>) -> Unit = { _, _ -> }
    ) : this(
        localData = LocalStorageSyncAdapter(storage),
        stateStore = stateStore,
        transport = transport,
        gson = gson,
        deviceNameProvider = deviceNameProvider,
        nowProvider = nowProvider,
        onRemoteConfigApplied = onRemoteConfigApplied
    )

    fun hasLocalChanges(): Boolean {
        if (stateStore.isLocalConfigDirty() || stateStore.isFamilyNameDirty() || stateStore.pendingDates().isNotEmpty()) return true
        val lastStateMd5 = stateStore.getLastSyncedStateMd5()
        if (lastStateMd5.isBlank()) return true
        val todayIso = localData.todayIso()
        val backupSlots = localData.getSlotConfigs().sortedBy { it.totalMinutes() }.map(::toBackupSlot)
        val localMeds = localData.getMedications().sortedBy { it.sortOrder }
        val backupMeds = localMeds.map(::toBackupMedication)
        val logs = localData.getReminderLogs().sortedByDescending { it.timestamp }.take(MAX_UPLOAD_LOGS)
        val doses = localData.getTodayDoses(todayIso)
        val cfgMd5 = FamilySyncMd5.computeConfigMd5(gson, backupSlots, backupMeds)
        val currentStateMd5 = FamilySyncMd5.computeStateMd5(
            configMd5 = cfgMd5,
            familyName = stateStore.getFamilyName(),
            todayIso = todayIso,
            todayDoses = doses,
            logs = logs,
            todayPausedIds = pausedIds(localMeds, todayIso)
        )
        return currentStateMd5 != lastStateMd5
    }

    private fun pausedIds(meds: List<Medication>, date: String) =
        meds.filter { it.pausedOnDateIso == date }.map { it.id }.sorted()

    private fun failure(message: String): FamilySyncOutcome {
        stateStore.setLastSyncError(message)
        return FamilySyncOutcome(success = false, message = message)
    }

    // 前台、后台任务和生成绑定码共用同一个队列。只有实际应用了新方案才追加一次回执。
    fun sync(forceNetwork: Boolean = true): FamilySyncOutcome = synchronized(syncLock) {
        val first = safeSync(forceNetwork)
        if (!first.remoteConfigApplied) return@synchronized first
        val receipt = safeSync(true)
        if (receipt.resetVersion != null) return@synchronized receipt.copy(remoteConfigApplied = true)
        if (!receipt.success || receipt.remoteConfigApplied) {
            stateStore.setLastSyncedStateMd5("")
            return@synchronized failure("方案已更新，等待重新同步服药记录").copy(
                remoteConfigApplied = true, configVersion = stateStore.getSyncedConfigVersion()
            )
        }
        stateStore.setLastSyncMessage(first.message)
        first.copy(configVersion = receipt.configVersion, recordControl = receipt.recordControl)
    }

    private fun safeSync(forceNetwork: Boolean) = try {
        syncOnce(forceNetwork)
    } catch (_: Exception) {
        failure("同步失败，请检查本地用药方案后重试")
    }

    private fun syncOnce(forceNetwork: Boolean): FamilySyncOutcome {
        val settings = stateStore.getSettings()
        if (!settings.isConfigured()) {
            return FamilySyncOutcome(success = true, message = "家庭同步配置不完整")
        }

        val now = nowProvider()
        val todayIso = localData.todayIso()
        val localSlots = localData.getSlotConfigs().sortedBy { it.totalMinutes() }
        val localMeds = localData.getMedications().sortedBy { it.sortOrder }
        val localLogs = localData.getReminderLogs()
            .sortedByDescending { it.timestamp }
            .take(MAX_UPLOAD_LOGS)
        val todayDoseMap = localData.getTodayDoses(todayIso)

        val backupSlots = localSlots.map(::toBackupSlot)
        val backupMeds = localMeds.map(::toBackupMedication)
        val currentConfigMd5 = FamilySyncMd5.computeConfigMd5(gson, backupSlots, backupMeds)
        val currentFamilyName = stateStore.getFamilyName().ifBlank { FamilySyncMd5.DEFAULT_FAMILY_NAME }
        val currentStateMd5 = FamilySyncMd5.computeStateMd5(
            configMd5 = currentConfigMd5,
            familyName = currentFamilyName,
            todayIso = todayIso,
            todayDoses = todayDoseMap,
            logs = localLogs,
            todayPausedIds = pausedIds(localMeds, todayIso)
        )

        val lastSyncedConfigMd5 = stateStore.getLastSyncedConfigMd5()
        val lastSyncedStateMd5 = stateStore.getLastSyncedStateMd5()
        val configMd5Changed =
            (lastSyncedConfigMd5.isNotBlank() && currentConfigMd5 != lastSyncedConfigMd5) ||
                (lastSyncedConfigMd5.isBlank() && stateStore.getSyncedConfigVersion() == 0 &&
                    (backupSlots.isNotEmpty() || backupMeds.isNotEmpty()))
        val localConfigDirty = stateStore.isLocalConfigDirty() || configMd5Changed
        val familyNameDirty = stateStore.isFamilyNameDirty()

        val pendingDates = stateStore.pendingDates()
        if (!forceNetwork && !localConfigDirty && !familyNameDirty && pendingDates.isEmpty() &&
            lastSyncedStateMd5.isNotBlank() && currentStateMd5 == lastSyncedStateMd5
        ) {
            return FamilySyncOutcome(
                success = true,
                remoteConfigApplied = false,
                configVersion = stateStore.getSyncedConfigVersion(),
                message = "配置与打卡均未变化，无需同步"
            )
        }

        val request = AppSyncRequest(
            action = "appSync",
            recordVersion = stateStore.recordVersion(),
            recordKey = stateStore.recordKey(),
            familyCode = settings.normalizedFamilyCode(),
            familyName = currentFamilyName,
            familyNameUpdated = familyNameDirty,
            localConfigVersion = stateStore.getSyncedConfigVersion(),
            localConfigDirty = localConfigDirty,
            configMd5 = currentConfigMd5,
            slotConfigs = backupSlots,
            medications = backupMeds,
            // 无变更的前台/后台拉取不再重复上传 150 条历史摘要。
            reminderLogs = if (lastSyncedStateMd5 == currentStateMd5 && pendingDates.isEmpty()) {
                emptyList()
            } else localLogs.map(::toBackupLog),
            previousDays = pendingDates.filter { it < todayIso }.take(3).mapNotNull(stateStore::pendingDay),
            todayIso = todayIso,
            todayDoses = todayDoseMap.mapValues { (_, pair) ->
                RemoteDoseProgress(
                    taken = pair.first.sorted(),
                    skipped = pair.second.sorted(),
                    updatedAt = now
                )
            },
            todayPausedIds = pausedIds(localMeds, todayIso),
            deviceName = deviceNameProvider().ifBlank { "Android" }
        )

        // 错误时留下当天最后一次快照，跨午夜重试仍使用原计划日期和剂量。
        fun defer(message: String): FamilySyncOutcome {
            // 启动拉取失败时，已回传过的打卡不应重新进入后台上传队列。
            if (currentStateMd5 != lastSyncedStateMd5 && settings == stateStore.getSettings() &&
                (request.todayDoses.isNotEmpty() || request.todayPausedIds.isNotEmpty())
            ) {
                stateStore.savePendingDay(PendingDoseDay(
                    todayIso, backupSlots, backupMeds, request.todayDoses, request.todayPausedIds,
                    localLogs.filter { it.dateIso == todayIso }.map(::toBackupLog)
                ))
            }
            return failure(message)
        }

        val rawResponse = transport.postJson(
            url = settings.normalizedEndpointUrl(),
            jsonBody = gson.toJson(request),
            syncSecret = settings.normalizedSecret()
        ).getOrElse { return defer(friendlyError(it.message)) }
        val response = runCatching {
            gson.fromJson(rawResponse, AppSyncResponse::class.java)
        }.getOrNull() ?: return defer("云端返回格式异常")
        if (!response.ok) {
            // 云端已经重置。只接受原设备、同一家庭的明确版本，拒绝重新排队上传旧打卡。
            if (response.error == "RECORDS_CHANGED" && response.recordControl != null &&
                response.familyCode == request.familyCode && request.recordKey != null &&
                settings == stateStore.getSettings() && request.recordVersion == stateStore.recordVersion() &&
                response.recordVersion != request.recordVersion &&
                response.recordVersion?.matches(Regex("[a-f0-9]{32}")) == true
            ) {
                return FamilySyncOutcome(false, recordControl = response.recordControl, resetVersion = response.recordVersion)
            }
            return defer(response.message?.takeIf { it.isNotBlank() } ?: "同步失败，请稍后重试")
        }
        if (settings != stateStore.getSettings() ||
            (response.familyCode != null && response.familyCode != request.familyCode) ||
            response.configVersion < request.localConfigVersion
        ) return defer("同步信息不匹配，请刷新后重试")

        val syncTime = response.serverTime.takeIf { it > 0L } ?: now
        val syncedFamilyName = response.familyName?.takeIf { it.isNotBlank() } ?: currentFamilyName
        val remoteApplied = response.configAction == AppSyncResponse.ACTION_APPLY_REMOTE
        var syncedMd5 = currentConfigMd5
        val summaryMessage = when (response.configAction) {
            AppSyncResponse.ACTION_ACCEPTED_LOCAL -> "用药方案已同步"
            AppSyncResponse.ACTION_UP_TO_DATE -> "服药记录已同步"
            AppSyncResponse.ACTION_APPLY_REMOTE -> {
                if (response.configVersion <= request.localConfigVersion || !validRemotePlan(response)) {
                    return failure("收到的用药方案不完整或存在冲突，已保留本地方案")
                }
                val remoteSlots = response.slotConfigs!!.map(::fromBackupSlot).sortedBy { it.totalMinutes() }
                val localTodayPaused = localMeds.filter { it.pausedOnDateIso == todayIso }.associateBy { it.id }
                val remoteMeds = response.medications!!.mapIndexed { index, med ->
                    fromBackupMedication(med, index + 1, localTodayPaused[med.id], todayIso)
                }.sortedBy { it.sortOrder }
                syncedMd5 = FamilySyncMd5.computeConfigMd5(
                    gson, remoteSlots.map(::toBackupSlot), remoteMeds.map(::toBackupMedication)
                )
                if (!localData.applyPlan(localSlots, localMeds, remoteSlots, remoteMeds)) {
                    return failure("本地方案有更新，请重新同步")
                }
                onRemoteConfigApplied(remoteSlots, remoteMeds)
                "已应用家属更新的用药方案"
            }
            else -> return failure("无法确认同步结果，请重试")
        }
        if (stateStore.getFamilyName().ifBlank { FamilySyncMd5.DEFAULT_FAMILY_NAME } == currentFamilyName) {
            stateStore.setFamilyName(syncedFamilyName)
            stateStore.setFamilyNameDirty(false)
        }
        stateStore.setSyncedConfigVersion(response.configVersion)
        stateStore.setLocalConfigDirty(false)
        stateStore.setLastSyncedConfigMd5(syncedMd5)
        // 应用后必须重新读取本地结果，成功回传后才把新状态标为已同步。
        stateStore.setLastSyncedStateMd5(when {
            remoteApplied -> ""
            syncedFamilyName == currentFamilyName -> currentStateMd5
            else -> FamilySyncMd5.computeStateMd5(
                syncedMd5, syncedFamilyName, todayIso, todayDoseMap, localLogs, request.todayPausedIds
            )
        })

        if (pendingDates.isNotEmpty()) {
            val received = response.receivedDays.orEmpty().toSet()
            stateStore.removePendingDays(pendingDates.filter { it == todayIso ||
                (it in received && request.previousDays.any { day -> day.todayIso == it })
            }.toSet())
        }
        stateStore.setLastSyncAt(syncTime)
        stateStore.setLastSyncError("")
        stateStore.setLastSyncMessage(summaryMessage)
        return FamilySyncOutcome(
            success = true,
            remoteConfigApplied = remoteApplied,
            configVersion = response.configVersion,
            message = summaryMessage,
            recordControl = response.recordControl
        )
    }

    private fun validRemotePlan(response: AppSyncResponse): Boolean {
        val slots = response.slotConfigs ?: return false
        val meds = response.medications ?: return false
        val codes = slots.map { it.code }.toSet()
        if (codes.size != slots.size || slots.any {
                it.code.isBlank() || it.label.isBlank() || it.hour !in 0..23 || it.minute !in 0..59 ||
                    it.earlyReminderMinutes !in 1..60
            }) return false
        val configs = slots.map(::fromBackupSlot)
        if (configs.any { it.findReminderConflict(configs) != null }) return false
        return meds.map { it.id }.toSet().size == meds.size && meds.all { med ->
            med.id.isNotBlank() && med.name.isNotBlank() && med.category.isNotBlank() &&
                med.dosageValue.isFinite() && med.dosageValue > 0 && med.dosageUnit.isNotBlank() &&
                med.slots.all { it in codes } && med.slots.distinct().size == med.slots.size &&
                med.weekdays?.let { days -> days.isNotEmpty() && days.all { it in 1..7 } } != false
        }
    }

    fun createPairCode(familyName: String = stateStore.getFamilyName()): PairCodeOutcome = synchronized(syncLock) {
        try {
            createPairCodeOnce(familyName)
        } catch (_: Exception) {
            PairCodeOutcome(false, message = "无法生成绑定码，请检查本地用药方案后重试")
        }
    }

    private fun createPairCodeOnce(familyName: String): PairCodeOutcome {
        val settings = stateStore.getSettings()
        if (!settings.hasEndpoint()) {
            return PairCodeOutcome(success = false, message = "同步服务地址未就绪")
        }

        val now = nowProvider()
        val todayIso = localData.todayIso()
        val localSlots = localData.getSlotConfigs().sortedBy { it.totalMinutes() }
        val localMeds = localData.getMedications().sortedBy { it.sortOrder }
        val localLogs = localData.getReminderLogs()
            .sortedByDescending { it.timestamp }
            .take(MAX_UPLOAD_LOGS)
        val todayDoseMap = localData.getTodayDoses(todayIso)
        val backupSlots = localSlots.map(::toBackupSlot)
        val backupMeds = localMeds.map(::toBackupMedication)
        val resolvedName = familyName.trim().ifBlank { FamilySyncMd5.DEFAULT_FAMILY_NAME }

        val request = CreatePairCodeRequest(
            action = "createPairCode",
            recordVersion = stateStore.recordVersion(),
            familyCode = settings.normalizedFamilyCode(),
            familyName = resolvedName,
            slotConfigs = backupSlots,
            medications = backupMeds,
            reminderLogs = localLogs.map(::toBackupLog),
            todayIso = todayIso,
            todayDoses = todayDoseMap.mapValues { (_, pair) ->
                RemoteDoseProgress(
                    taken = pair.first.sorted(),
                    skipped = pair.second.sorted(),
                    updatedAt = now
                )
            },
            todayPausedIds = pausedIds(localMeds, todayIso),
            deviceName = deviceNameProvider().ifBlank { "Android" }
        )

        val rawResponse = transport.postJson(
            url = settings.normalizedEndpointUrl(),
            jsonBody = gson.toJson(request),
            syncSecret = settings.normalizedSecret()
        ).getOrElse { error ->
            val msg = friendlyError(error.message)
            return PairCodeOutcome(success = false, message = msg)
        }

        val response = runCatching {
            gson.fromJson(rawResponse, CreatePairCodeResponse::class.java)
        }.getOrNull()

        if (response == null) {
            val msg = "云端返回格式异常"
            return PairCodeOutcome(success = false, message = msg)
        }

        val pairCode = response.pairCode.orEmpty().trim()
        val familyCode = response.familyCode.orEmpty().trim().uppercase()
        if (!response.ok || pairCode.length != 6 || pairCode.any { it !in '0'..'9' } || familyCode.length < 4) {
            val msg = response.message?.takeIf { it.isNotBlank() }
                ?: "生成绑定码失败，请重试"
            // 微信刚重置后，先同步记录版本，否则每次重新生成都会提交旧版本。
            return PairCodeOutcome(success = false, needsSync = response.error == "RECORDS_CHANGED", message = msg)
        }

        if (settings != stateStore.getSettings() ||
            (settings.normalizedFamilyCode().isNotEmpty() && settings.normalizedFamilyCode() != familyCode)
        ) return PairCodeOutcome(false, message = "绑定信息不匹配，请重新生成")

        // 用请求往返的中点估算手机与云端的时差，分享文案仍使用云端的失效时间。
        val midpoint = now + (nowProvider() - now) / 2
        val issuedAt = response.serverTime.takeIf { it > 0L } ?: midpoint
        val ttl = response.ttlSeconds.takeIf { it > 0 } ?: 300
        val expiresAt = response.expiresAt.takeIf { it > 0L } ?: (issuedAt + ttl * 1000L)
        val finalFamilyName = response.familyName?.takeIf { it.isNotBlank() } ?: resolvedName
        stateStore.saveSettings(settings.copy(familyCode = familyCode))
        stateStore.setFamilyName(finalFamilyName)
        // 只有不带家庭码创建新空间时，云端才保证以本地药单初始化。
        // 已有空间的绑定码响应没有回传药单，不能提前确认云端版本或清空待上传的修改。
        if (settings.normalizedFamilyCode().isEmpty()) {
            stateStore.setSyncedConfigVersion(response.configVersion)
        }

        return PairCodeOutcome(
            success = true,
            needsSync = response.configVersion != stateStore.getSyncedConfigVersion() ||
                stateStore.isLocalConfigDirty() || stateStore.isFamilyNameDirty() ||
                stateStore.getLastSyncAt() == 0L || stateStore.getLastSyncError().isNotEmpty(),
            activePairCode = ActivePairCode(
                pairCode = pairCode,
                familyCode = familyCode,
                expiresAt = expiresAt,
                ttlSeconds = ttl,
                serverOffsetMs = issuedAt - midpoint
            ),
            message = "绑定码已生成，5 分钟内有效"
        )
    }

    private fun friendlyError(raw: String?): String {
        val text = raw.orEmpty().trim()
        return when {
            text.isEmpty() -> "网络连接失败，请稍后重试"
            text.contains("Unable to resolve host", ignoreCase = true) -> "无法连接同步地址，请检查网络或地址"
            text.contains("timeout", ignoreCase = true) -> "同步超时，请稍后重试"
            text.contains("HTTP 401", ignoreCase = true) || text.contains("HTTP 403", ignoreCase = true) ->
                "同步密钥错误或无权访问"
            else -> "同步失败，请检查网络后重试"
        }
    }

    companion object {
        internal val syncLock = Any()
        const val MAX_UPLOAD_LOGS = 150

        fun toBackupSlot(cfg: SlotConfig): BackupSlot = BackupSlot(
            code = cfg.code,
            label = cfg.displayLabel(),
            hour = cfg.hour,
            minute = cfg.minute,
            reminderType = cfg.effectiveReminderType().takeUnless { it == SlotReminderType.OFF }
                ?: SlotReminderType.FULL_SCREEN,
            earlyReminderEnabled = cfg.earlyReminderEnabled,
            earlyReminderMinutes = cfg.resolvedEarlyMinutes()
        )

        fun toBackupMedication(med: Medication): BackupMedication = BackupMedication(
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
            pauseReason = if (!med.enabled && med.pausedOnDateIso == null) {
                med.pauseReason.trim().takeIf { it.isNotEmpty() }
            } else null,
            sortOrder = med.sortOrder,
            color = med.color,
            notes = med.notes.trim().takeIf { it.isNotEmpty() },
            manufacturer = med.manufacturer?.trim()?.takeIf { it.isNotEmpty() },
            weekdays = med.weekdays
        )

        fun toBackupLog(log: ReminderLogEntry): BackupLog = BackupLog(
            id = log.id,
            dateIso = log.dateIso,
            timeStr = log.timeStr,
            slotCode = log.slotCode,
            slotLabel = log.slotLabel,
            totalCount = log.totalCount,
            hasPrnTaken = if (log.hasPrnTaken) true else null,
            summary = log.summary,
            timestamp = log.timestamp
        )

        fun fromBackupSlot(s: BackupSlot): SlotConfig {
            @Suppress("DEPRECATION")
            val rawType = s.reminderType as SlotReminderType?
            @Suppress("DEPRECATION")
            val safeType = when (rawType) {
                null, SlotReminderType.OFF -> SlotReminderType.FULL_SCREEN
                SlotReminderType.FLOATING -> SlotReminderType.ALARM
                else -> rawType
            }
            return SlotConfig(
                code = s.code,
                hour = s.hour.coerceIn(0, 23),
                minute = s.minute.coerceIn(0, 59),
                reminderEnabled = true,
                earlyReminderEnabled = s.earlyReminderEnabled,
                label = s.label,
                reminderType = safeType,
                earlyReminderMinutes = SlotConfig.validEarlyMinutes(s.earlyReminderMinutes)
            )
        }

        fun fromBackupMedication(
            backup: BackupMedication,
            fallbackOrder: Int,
            localTodayPaused: Medication?,
            todayIso: String
        ): Medication {
            val keepTodayPause = backup.enabled && localTodayPaused?.pausedOnDateIso == todayIso
            val resolvedEnabled = if (keepTodayPause) false else backup.enabled
            val resolvedPauseReason = when {
                keepTodayPause -> localTodayPaused.pauseReason
                backup.enabled -> ""
                else -> backup.pauseReason.orEmpty()
            }
            val resolvedPausedDate = if (keepTodayPause) todayIso else null
            return Medication(
                id = backup.id,
                name = backup.name,
                category = backup.category,
                purpose = backup.purpose.orEmpty(),
                packageType = backup.packageType,
                pillType = backup.packageType,
                dosageValue = backup.dosageValue,
                dosageUnit = backup.dosageUnit,
                isConditional = backup.isConditional,
                timesPerDay = backup.slots.size,
                slots = backup.slots,
                enabled = resolvedEnabled,
                pauseReason = resolvedPauseReason,
                sortOrder = if (backup.sortOrder > 0) backup.sortOrder else fallbackOrder,
                color = backup.color,
                notes = backup.notes.orEmpty(),
                manufacturer = backup.manufacturer,
                pausedOnDateIso = resolvedPausedDate,
                weekdays = backup.weekdays,
                dosagePerTime = backup.dosageValue,
                unit = backup.dosageUnit
            )
        }
    }
}
