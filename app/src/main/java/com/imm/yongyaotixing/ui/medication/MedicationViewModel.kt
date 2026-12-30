package com.imm.yongyaotixing.ui.medication

import android.app.Application
import android.os.Build
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.imm.yongyaotixing.alarm.AlarmScheduler
import com.imm.yongyaotixing.alarm.ReminderDelivery
import com.imm.yongyaotixing.alarm.ReminderPlan
import com.imm.yongyaotixing.sync.FamilySyncEngine
import com.imm.yongyaotixing.sync.FamilySyncMd5
import com.imm.yongyaotixing.sync.FamilySyncPreferences
import com.imm.yongyaotixing.sync.FamilySyncScheduler
import com.imm.yongyaotixing.sync.FamilySyncStatus
import com.imm.yongyaotixing.sync.HttpFamilySyncTransport
import com.imm.yongyaotixing.sync.PairCodeOutcome
import com.imm.yongyaotixing.sync.SyncPhase
import com.imm.yongyaotixing.sync.RecordControl
import com.imm.yongyaotixing.sync.RecordReset
import com.imm.yongyaotixing.sync.needsUploadRetry
import com.imm.yongyaotixing.data.model.DailyChecklist
import com.imm.yongyaotixing.data.model.DoseKey
import com.imm.yongyaotixing.data.model.BackupImportSummary
import com.imm.yongyaotixing.data.model.CompletedDose
import com.imm.yongyaotixing.data.model.DiscomfortPausePrompt
import com.imm.yongyaotixing.data.model.DiscomfortStreak
import com.imm.yongyaotixing.data.model.DiscomfortStreakPolicy
import com.imm.yongyaotixing.data.model.DoseAnswer
import com.imm.yongyaotixing.data.model.HomeLayoutMode
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.MedicationNameSorter
import com.imm.yongyaotixing.data.model.RecommendedSlotPreset
import com.imm.yongyaotixing.data.model.ReminderLog
import com.imm.yongyaotixing.data.model.ReminderMode
import com.imm.yongyaotixing.data.model.ReminderSettings
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.model.SupplementalDosePolicy
import com.imm.yongyaotixing.data.model.SupplementalDosePrompt
import com.imm.yongyaotixing.data.model.TakingProgress
import com.imm.yongyaotixing.data.repository.LocalStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime

class MedicationViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = LocalStorage(application)

    private val _medications = MutableStateFlow<List<Medication>>(emptyList())
    val medications: StateFlow<List<Medication>> = _medications.asStateFlow()

    private val _slotConfigs = MutableStateFlow<List<SlotConfig>>(emptyList())
    val slotConfigs: StateFlow<List<SlotConfig>> = _slotConfigs.asStateFlow()

    private val _reminderSettings = MutableStateFlow(ReminderSettings())
    val reminderSettings: StateFlow<ReminderSettings> = _reminderSettings.asStateFlow()

    private val _homeLayoutMode = MutableStateFlow(HomeLayoutMode.GRID)
    val homeLayoutMode: StateFlow<HomeLayoutMode> = _homeLayoutMode.asStateFlow()

    private val _pinnedCategories = MutableStateFlow(LocalStorage.DEFAULT_PINNED_CATEGORIES)
    val pinnedCategories: StateFlow<List<String>> = _pinnedCategories.asStateFlow()

    private val _customCategories = MutableStateFlow<List<String>>(emptyList())
    val customCategories: StateFlow<List<String>> = _customCategories.asStateFlow()

    private val _isCustomMedicationOrder = MutableStateFlow(false)
    val isCustomMedicationOrder: StateFlow<Boolean> = _isCustomMedicationOrder.asStateFlow()

    /** 首页 Tab 展示所有已配置时间段；是否有药品只影响时段内容与提醒。 */
    val activeSlots: StateFlow<List<SlotConfig>> = slotConfigs

    private val _progressByDose = MutableStateFlow<Map<DoseKey, TakingProgress>>(emptyMap())
    internal val progressByDose = _progressByDose.asStateFlow()
    private val doseLogMutex = Mutex()
    private val _loadedDateIso = MutableStateFlow<String?>(null)
    val loadedDateIso = _loadedDateIso.asStateFlow()

    private val _reminderLogs = MutableStateFlow<List<ReminderLog>>(emptyList())
    val reminderLogs: StateFlow<List<ReminderLog>> = _reminderLogs.asStateFlow()

    private val _completedDose = MutableStateFlow<CompletedDose?>(null)
    internal val completedDose = _completedDose.asStateFlow()

    private val _selectedSlot = MutableStateFlow(SlotConfig(code = "", hour = 8, minute = 0, label = ""))
    val selectedSlot: StateFlow<SlotConfig> = _selectedSlot.asStateFlow()

    private val _completedSlots = MutableStateFlow<Set<String>>(emptySet())
    val completedSlots: StateFlow<Set<String>> = _completedSlots.asStateFlow()

    private val _discomfortPausePrompt = MutableStateFlow<DiscomfortPausePrompt?>(null)
    val discomfortPausePrompt: StateFlow<DiscomfortPausePrompt?> = _discomfortPausePrompt.asStateFlow()

    private val _supplementalDosePrompt = MutableStateFlow<SupplementalDosePrompt?>(null)
    val supplementalDosePrompt: StateFlow<SupplementalDosePrompt?> = _supplementalDosePrompt.asStateFlow()

    private val _requestedGuideDose = MutableStateFlow<DoseKey?>(null)
    internal val requestedGuideDose: StateFlow<DoseKey?> = _requestedGuideDose.asStateFlow()

    @Volatile private var pendingSupplementalCheck = false
    @Volatile private var pendingSupplementalCheckOnReset = false

    private var skipStreaks: Map<String, DiscomfortStreak> = emptyMap()

    private val syncPrefs = FamilySyncPreferences(application)
    private val syncMutex = Mutex()
    private val _recordVersion = MutableStateFlow(syncPrefs.recordVersion())
    internal val recordVersion = _recordVersion.asStateFlow()
    private val records = RecordReset(syncPrefs, HttpFamilySyncTransport())
    private val _recordControl = MutableStateFlow<RecordControl?>(null)
    val recordControl = _recordControl.asStateFlow()
    private val _resetting = MutableStateFlow(false)
    val resetting = _resetting.asStateFlow()
    private var bindingJob: Job? = null
    @Volatile private var syncRerunRequested = false
    private var forceSyncRerun = false

    private val syncConfigured get() = syncPrefs.getSettings().isConfigured()

    private val _syncStatus = MutableStateFlow(syncPrefs.readStatusSnapshot())
    val syncStatus: StateFlow<FamilySyncStatus> = _syncStatus.asStateFlow()

    private var pairCodeJob: Job? = null
    private val _pairCodeResult = MutableStateFlow<PairCodeOutcome?>(null)
    val pairCodeResult = _pairCodeResult.asStateFlow()

    private val syncEngine = FamilySyncEngine(
        storage = storage,
        stateStore = syncPrefs,
        transport = HttpFamilySyncTransport(),
        deviceNameProvider = { "${Build.MANUFACTURER} ${Build.MODEL}".trim() },
        onRemoteConfigApplied = { slots, meds ->
            AlarmScheduler.scheduleAll(
                context = getApplication(),
                medications = meds,
                slotConfigs = slots,
                reminderSettings = storage.getReminderSettings()
            )
            AlarmScheduler.refreshAllWidgets(getApplication())
        }
    )

    init {
        // 只在主界面 ViewModel 首次创建时拉取，切页、恢复前台和旋转屏幕都不重复请求。
        FamilySyncScheduler.cancelPeriodic(application)
        pendingSupplementalCheck = true
        loadData(autoAdvanceSlot = true, checkSupplementalAfterLoad = !syncConfigured)
        if (syncConfigured) syncNow(forceNetwork = true)
    }

    // 首屏加载已在 init 开始。恢复前台只读本机，包含锁屏打卡和离线补传的结果。
    fun refreshLocalOnResume() {
        if (_loadedDateIso.value == null || _resetting.value) return
        if (!_syncStatus.value.busy) _syncStatus.value = syncPrefs.readStatusSnapshot()
        loadData(autoAdvanceSlot = false, checkSupplementalAfterLoad = !_syncStatus.value.busy)
    }

    fun loadData(
        autoAdvanceSlot: Boolean = false,
        checkSupplementalAfterLoad: Boolean = false
    ) {
        viewModelScope.launch {
            val initialVersion = syncPrefs.recordVersion()
            val initialProgress = _progressByDose.value
            val initialSlot = _selectedSlot.value
            val snapshot = withContext(Dispatchers.IO) {
                storage.clearLegacyReviewsCache()
                val meds = storage.getMedications()
                val configs = storage.getSlotConfigs().sortedBy { it.totalMinutes() }
                val remSettings = storage.getReminderSettings()
                val layoutMode = storage.getHomeLayoutMode()
                val todayIso = storage.todayKey()
                val (progress, logs) = doseLogMutex.withLock {
                    val records = storage.getDoseProgress(todayIso)
                    val history = if (records.keys.any { it.dateIso == todayIso }) {
                        storage.refreshDayCompletion(DailyChecklist(todayIso, configs, meds, records))
                    } else storage.getReminderLogs()
                    records to history
                }
                val pinnedCats = storage.getPinnedCategories()
                val customCats = storage.getCustomCategories()
                val customOrder = storage.isCustomMedicationOrderEnabled()
                val rawStreaks = storage.getDiscomfortStreaks()
                val prunedStreaks = DiscomfortStreakPolicy.pruneBroken(
                    rawStreaks,
                    todayIso,
                    meds.map { it.id }.toSet()
                )
                if (prunedStreaks != rawStreaks) {
                    storage.saveDiscomfortStreaks(prunedStreaks)
                }
                LoadedSnapshot(
                    meds, configs, remSettings, layoutMode, progress, logs, todayIso,
                    pinnedCats, customCats, customOrder, prunedStreaks
                )
            }

            if (initialVersion != syncPrefs.recordVersion()) return@launch
            // 加载期间可能刚打卡，不能用较早的快照覆盖刚保存的决定。
            val progress = if (_progressByDose.value === initialProgress) {
                snapshot.progress
            } else {
                storage.getDoseProgress(snapshot.todayIso)
            }
            _medications.value = snapshot.medications
            _slotConfigs.value = snapshot.slotConfigs
            _reminderSettings.value = snapshot.reminderSettings
            _homeLayoutMode.value = snapshot.homeLayoutMode
            _progressByDose.value = progress
            if (progress === snapshot.progress) _reminderLogs.value = snapshot.logs
            _pinnedCategories.value = snapshot.pinnedCategories
            _customCategories.value = snapshot.customCategories
            _isCustomMedicationOrder.value = snapshot.isCustomMedicationOrder
            skipStreaks = snapshot.skipStreaks

            _completedSlots.value = snapshot.slotConfigs.filter { slot ->
                progress[DoseKey(snapshot.todayIso, slot.code)]?.isComplete(getTakingQueue(slot, snapshot.todayIso)) == true
            }.map { it.code }.toSet()

            val retained = snapshot.slotConfigs.find { it.code == _selectedSlot.value.code }
            val selected = if (retained != null && (!autoAdvanceSlot || initialSlot != _selectedSlot.value)) {
                retained
            } else {
                homeTarget()?.slot ?: retained ?: snapshot.slotConfigs.firstOrNull()
            }
            if (selected != null) {
                _selectedSlot.value = selected
            }
            _loadedDateIso.value = snapshot.todayIso

            withContext(Dispatchers.IO) {
                AlarmScheduler.scheduleAll(
                    getApplication(),
                    snapshot.medications,
                    snapshot.slotConfigs,
                    snapshot.reminderSettings
                )
            }
            refreshWidgets()
            if (checkSupplementalAfterLoad || (pendingSupplementalCheck && !_syncStatus.value.busy)) {
                pendingSupplementalCheck = false
                evaluateSupplementalPromptIfNeeded()
            }
        }
    }

    private data class LoadedSnapshot(
        val medications: List<Medication>,
        val slotConfigs: List<SlotConfig>,
        val reminderSettings: ReminderSettings,
        val homeLayoutMode: HomeLayoutMode,
        val progress: Map<DoseKey, TakingProgress>,
        val logs: List<ReminderLog>,
        val todayIso: String,
        val pinnedCategories: List<String>,
        val customCategories: List<String>,
        val isCustomMedicationOrder: Boolean,
        val skipStreaks: Map<String, DiscomfortStreak>
    )

    private suspend fun refreshWidgets() = withContext(Dispatchers.IO) {
        AlarmScheduler.refreshAllWidgets(getApplication())
    }

    fun setMasterReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val updated = _reminderSettings.value.copy(masterEnabled = enabled)
            _reminderSettings.value = updated
            if (!enabled) _supplementalDosePrompt.value = null
            withContext(Dispatchers.IO) {
                storage.saveReminderSettings(updated)
                AlarmScheduler.scheduleAll(getApplication(), _medications.value, _slotConfigs.value, updated)
            }
            refreshWidgets()
        }
    }

    fun setReminderMode(mode: ReminderMode) {
        viewModelScope.launch {
            val updated = _reminderSettings.value.copy(mode = mode)
            _reminderSettings.value = updated
            withContext(Dispatchers.IO) {
                storage.saveReminderSettings(updated)
                AlarmScheduler.scheduleAll(getApplication(), _medications.value, _slotConfigs.value, updated)
            }
        }
    }

    fun setHomeLayoutMode(mode: HomeLayoutMode) {
        _homeLayoutMode.value = mode
        viewModelScope.launch(Dispatchers.IO) {
            storage.saveHomeLayoutMode(mode)
        }
    }

    fun selectSlot(slot: SlotConfig) {
        _selectedSlot.value = slot
    }

    fun getSlotConfig(code: String): SlotConfig {
        return _slotConfigs.value.find { it.code == code }
            ?: SlotConfig(code = code, hour = 8, minute = 0, label = SlotConfig.resolveLabel(code, _slotConfigs.value))
    }

    /**
     * 设置全局默认提醒方式，并可选择是否一键统一覆盖所有已配置时段
     */
    fun setDefaultReminderType(type: SlotReminderType, applyToAllSlots: Boolean = false) {
        viewModelScope.launch {
            val updatedSettings = _reminderSettings.value.copy(
                masterEnabled = type != SlotReminderType.OFF,
                mode = ReminderMode.STRONG,
                defaultReminderType = type
            )
            _reminderSettings.value = updatedSettings

            val updatedSlots = if (applyToAllSlots) {
                _slotConfigs.value.map { cfg ->
                    cfg.copy(
                        reminderEnabled = type != SlotReminderType.OFF,
                        reminderType = type
                    )
                }
            } else {
                _slotConfigs.value
            }
            if (applyToAllSlots) {
                _slotConfigs.value = updatedSlots
            }

            withContext(Dispatchers.IO) {
                storage.saveReminderSettings(updatedSettings)
                if (applyToAllSlots) {
                    storage.saveSlotConfigs(updatedSlots)
                }
                AlarmScheduler.scheduleAll(getApplication(), _medications.value, updatedSlots, updatedSettings)
            }
            refreshWidgets()
        }
    }

    /**
     * 批量应用推荐服药频次（一天一次 / 两次 / 三次）：
     * - 与用户已有时间段重叠（落在对应早/中/晚窗口内且非起床前/睡前等特殊时段）时，默认直接复用用户的时段；
     * - 不重叠时，自动按 App 推荐时间（09:00 / 13:30 / 20:30，默认提前 30 分钟通知）原子补建并落盘。
     */
    fun ensurePresetSlots(presets: List<RecommendedSlotPreset>): List<String> {
        val currentList = _slotConfigs.value.toMutableList()
        val resolvedType = _reminderSettings.value.resolvedDefaultType()
            .takeUnless { it == SlotReminderType.OFF } ?: SlotReminderType.FULL_SCREEN
        val baseTs = System.currentTimeMillis()
        val resultCodes = mutableListOf<String>()
        val pickedSet = mutableSetOf<String>()
        var changed = false

        presets.forEachIndexed { idx, preset ->
            val overlapping = preset.findOverlappingSlot(currentList, pickedSet)
            if (overlapping != null) {
                resultCodes.add(overlapping.code)
                pickedSet.add(overlapping.code)
            } else {
                val created = SlotConfig(
                    code = "slot_${baseTs}_$idx",
                    hour = preset.defaultHour,
                    minute = preset.defaultMinute,
                    reminderEnabled = true,
                    earlyReminderEnabled = true,
                    label = preset.defaultLabel,
                    reminderType = resolvedType,
                    earlyReminderMinutes = SlotConfig.DEFAULT_EARLY_REMINDER_MINUTES
                )
                if (created.findReminderConflict(currentList, resolvedType) != null) return emptyList()
                currentList.add(created)
                resultCodes.add(created.code)
                pickedSet.add(created.code)
                changed = true
            }
        }

        if (changed) {
            val finalConfigs = currentList.sortedBy { it.totalMinutes() }
            _slotConfigs.value = finalConfigs
            viewModelScope.launch(Dispatchers.IO) {
                storage.saveSlotConfigs(finalConfigs)
                AlarmScheduler.scheduleAll(getApplication(), _medications.value, finalConfigs, _reminderSettings.value)
                refreshWidgets()
                markLocalConfigDirtyAndSync()
            }
        }
        return resultCodes
    }

    fun saveSlotConfig(config: SlotConfig) {
        val current = _slotConfigs.value
        if (config.findReminderConflict(current, _reminderSettings.value.resolvedDefaultType()) != null) return

        val finalConfigs = (current.filterNot { it.code == config.code } + config)
            .sortedBy { it.totalMinutes() }
        _slotConfigs.value = finalConfigs
        if (_selectedSlot.value.code == config.code || finalConfigs.size == 1) {
            _selectedSlot.value = config
        }
        viewModelScope.launch(Dispatchers.IO) {
            storage.saveSlotConfigs(finalConfigs)
            AlarmScheduler.cancelSnooze(getApplication(), config.code)
            AlarmScheduler.scheduleAll(getApplication(), _medications.value, finalConfigs, _reminderSettings.value)
            refreshWidgets()
            markLocalConfigDirtyAndSync()
        }
    }

    fun deleteSlotConfig(code: String) {
        viewModelScope.launch {
            val currentConfigs = _slotConfigs.value
            val finalConfigs = currentConfigs.filter { it.code != code }.sortedBy { it.totalMinutes() }
            _slotConfigs.value = finalConfigs

            val fallbackCode = finalConfigs.firstOrNull()?.code
            val updatedMeds = _medications.value.map { med ->
                if (med.slots.contains(code)) {
                    val remain = med.slots.filter { it != code }
                    val newSlots = when {
                        remain.isNotEmpty() -> remain
                        fallbackCode != null -> listOf(fallbackCode)
                        else -> emptyList()
                    }
                    med.copy(slots = newSlots, timesPerDay = newSlots.size)
                } else med
            }
            _medications.value = updatedMeds
            if (_selectedSlot.value.code == code && finalConfigs.isNotEmpty()) {
                _selectedSlot.value = finalConfigs.first()
            }
            withContext(Dispatchers.IO) {
                storage.saveSlotConfigs(finalConfigs)
                storage.saveMedications(updatedMeds)
                AlarmScheduler.scheduleAll(
                    context = getApplication(),
                    medications = updatedMeds,
                    slotConfigs = finalConfigs,
                    reminderSettings = _reminderSettings.value,
                    extraCancelCodes = setOf(code)
                )
            }
            refreshWidgets()
            markLocalConfigDirtyAndSync()
        }
    }

    fun getTakingQueue(slot: SlotConfig, date: String): List<Medication> =
        TakingProgress.queueForSlot(
            _medications.value, slot.code, _slotConfigs.value.firstOrNull()?.code, date
        )

    fun answerDose(slot: SlotConfig, med: Medication, answer: DoseAnswer, date: String) {
        val queue = getTakingQueue(slot, date)
        updateDoseProgress(slot, date, queue) { previous ->
            val current = queue.find { it.id == med.id } ?: return@updateDoseProgress previous
            previous.answer(current, answer)
        }
    }

    private fun updateDoseProgress(
        slot: SlotConfig,
        date: String,
        queue: List<Medication>,
        update: (TakingProgress) -> TakingProgress?
    ): TakingProgress? {
        val now = System.currentTimeMillis()
        val today = ReminderLog.formatIsoDate(now)
        if (_resetting.value || _loadedDateIso.value != today) return null
        if (date != today) {
            val plan = ReminderPlan.resolve(
                slot, LocalDate.parse(date), _slotConfigs.value.firstOrNull()?.code,
                _medications.value, _reminderSettings.value, emptySet(),
                skipped = _progressByDose.value[DoseKey(date, slot.code)]?.skipped.orEmpty()
            )
            if (plan?.inCountdown(now) != true) return null
        }
        val dose = DoseKey(date, slot.code)
        val previous = _progressByDose.value[dose] ?: TakingProgress()
        val updated = update(previous) ?: return null
        if (updated == previous) return updated

        _progressByDose.value = _progressByDose.value + (dose to updated)
        if (date == today) {
            _completedSlots.value = if (updated.isComplete(queue)) {
                _completedSlots.value + slot.code
            } else {
                _completedSlots.value - slot.code
            }
        }

        storage.saveDoseProgress(dose, updated)
        if (updated.taken.size < previous.taken.size) {
            viewModelScope.launch(Dispatchers.IO) {
                storage.retainCompletedTakenSnapshot(date, slot.code, updated.taken)
            }
        } else if (date == today && ReminderDelivery.guidedDose.value != dose && updated.isComplete(queue)) {
            viewModelScope.launch(Dispatchers.IO) {
                storage.saveCompletedTakenSnapshot(date, slot.code, updated.taken)
            }
        }
        // 仅确认按需药无需服用时，已服集合不变，但该时段可能刚刚完成。
        if (date == today) viewModelScope.launch { refreshWidgets() }
        val wasPending = queue.any { previous.isPending(it) }
        val stillPending = queue.any { updated.isPending(it) }
        if (wasPending != stillPending) {
            if (!stillPending) {
                val dueAt = ReminderPlan.dueTime(slot, LocalDate.parse(date))
                ReminderDelivery.clear(getApplication(), slot.code, dueAt)
            }
            // 本时段全部药品（含按需药）处理完毕后立即清铃并重排；撤销打卡时恢复原提醒。
            viewModelScope.launch(Dispatchers.IO) {
                if (!stillPending) AlarmScheduler.cancelSnooze(getApplication(), slot.code)
                AlarmScheduler.scheduleAll(getApplication(), _medications.value, _slotConfigs.value, _reminderSettings.value)
            }
        }
        val newlyTaken = updated.taken - previous.taken
        val newlySkipped = updated.skipped - previous.skipped
        val newlyUnSkipped = (previous.skipped - updated.skipped) - updated.taken
        if (newlyTaken.isNotEmpty() || newlySkipped.isNotEmpty() || newlyUnSkipped.isNotEmpty()) {
            val nextStreaks = skipStreaks.toMutableMap()
            val allDoses = _progressByDose.value
            for (id in newlyTaken) {
                nextStreaks.remove(id)
            }
            for (id in newlySkipped) {
                val med = queue.find { it.id == id } ?: _medications.value.find { it.id == id }
                val takenAnySlotOnDate = allDoses.any { (k, p) -> k.dateIso == date && id in p.taken }
                if (med != null && !med.isConditional && !takenAnySlotOnDate) {
                    nextStreaks[id] = DiscomfortStreakPolicy.recordSkipDay(nextStreaks[id], date)
                }
            }
            for (id in newlyUnSkipped) {
                val stillSkippedOnDate = allDoses.any { (k, p) -> k.dateIso == date && id in p.skipped }
                if (!stillSkippedOnDate) {
                    val rolledBack = DiscomfortStreakPolicy.unrecordSkipDay(nextStreaks[id], date)
                    if (rolledBack == null) nextStreaks.remove(id) else nextStreaks[id] = rolledBack
                }
            }
            if (nextStreaks != skipStreaks) {
                skipStreaks = nextStreaks
                viewModelScope.launch(Dispatchers.IO) {
                    storage.saveDiscomfortStreaks(nextStreaks)
                }
            }
        }
        val records = _progressByDose.value
        val configs = _slotConfigs.value
        val medications = _medications.value
        val taken = updated.takenFrom(queue)
        viewModelScope.launch {
            doseLogMutex.withLock {
                _reminderLogs.value = withContext(Dispatchers.IO) {
                    val checklist = DailyChecklist(date, configs, medications, records)
                    if (updated.taken == previous.taken) storage.refreshDayCompletion(checklist)
                    else storage.updateDoseLog(slot, taken, now, checklist)
                }
            }
            syncIfChanged()
        }
        return updated
    }

    fun homeTarget(now: LocalDateTime = LocalDateTime.now()): SlotSelectionPolicy.Target? =
        SlotSelectionPolicy.forSchedule(
            configs = activeSlots.value,
            medications = _medications.value,
            completedCodes = _completedSlots.value,
            now = now,
            defaultType = _reminderSettings.value.resolvedDefaultType()
        )

    /** 仅在用户点完成时确认清单上未勾选的按需药，不补记任何已服用记录。 */
    fun finishTaking(slot: SlotConfig, uncheckedIds: Set<String>, date: String): Boolean {
        val queue = getTakingQueue(slot, date)
        val priorTaken = storage.getCompletedTakenSnapshot(date)[slot.code].orEmpty()
        val finished = updateDoseProgress(slot, date, queue) { previous ->
            previous.finishReview(queue, uncheckedIds)
        } ?: return false
        _completedDose.value = CompletedDose(
            slot = slot,
            medications = finished.takenFrom(queue),
            previouslyTakenIds = priorTaken
        )
        viewModelScope.launch(Dispatchers.IO) {
            storage.saveCompletedTakenSnapshot(date, slot.code, finished.taken)
        }
        return true
    }

    fun resetCompleted() {
        _completedDose.value = null
        if (pendingSupplementalCheckOnReset) {
            pendingSupplementalCheckOnReset = false
            viewModelScope.launch { evaluateSupplementalPromptIfNeeded() }
        }
    }

    fun dismissSupplementalPrompt() {
        _supplementalDosePrompt.value = null
    }

    fun acceptSupplementalPrompt() {
        val prompt = _supplementalDosePrompt.value ?: return
        _supplementalDosePrompt.value = null
        _selectedSlot.value = prompt.slot
        _requestedGuideDose.value = DoseKey(prompt.dateIso, prompt.slot.code)
    }

    internal fun consumeRequestedGuideDose() {
        _requestedGuideDose.value = null
    }

    private suspend fun evaluateSupplementalPromptIfNeeded() {
        if (_completedDose.value != null) {
            pendingSupplementalCheckOnReset = true
            return
        }
        if (!_reminderSettings.value.masterEnabled) return
        if (_supplementalDosePrompt.value != null) return
        val todayIso = withContext(Dispatchers.IO) { storage.todayKey() }
        if (_loadedDateIso.value != todayIso) return

        val (completedSnapshot, remindedSlots) = withContext(Dispatchers.IO) {
            storage.getCompletedTakenSnapshot(todayIso) to storage.getSupplementalRemindedSlots(todayIso)
        }
        val defaultType = if (_reminderSettings.value.masterEnabled) {
            _reminderSettings.value.resolvedDefaultType()
        } else {
            SlotReminderType.OFF
        }
        val prompt = SupplementalDosePolicy.evaluate(
            slotConfigs = _slotConfigs.value,
            medications = _medications.value,
            progressByDose = _progressByDose.value,
            completedSnapshotBySlot = completedSnapshot,
            remindedSlots = remindedSlots,
            now = LocalDateTime.now(),
            defaultReminderType = defaultType
        )
        if (prompt != null && _supplementalDosePrompt.value == null) {
            withContext(Dispatchers.IO) {
                storage.markSupplementalRemindedSlot(todayIso, prompt.slot.code)
            }
            _supplementalDosePrompt.value = prompt
        }
    }

    fun checkSkipStreakPrompt(med: Medication, dateIso: String) {
        if (med.isConditional || !med.enabled) return
        if (_discomfortPausePrompt.value != null) return
        val streak = skipStreaks[med.id] ?: return
        if (DiscomfortStreakPolicy.shouldPromptOnTaking(streak, dateIso)) {
            val marked = DiscomfortStreakPolicy.markPrompted(streak, dateIso)
            val nextMap = skipStreaks + (med.id to marked)
            skipStreaks = nextMap
            viewModelScope.launch(Dispatchers.IO) {
                storage.saveDiscomfortStreaks(nextMap)
            }
            _discomfortPausePrompt.value = DiscomfortPausePrompt(med, streak.consecutiveDays)
        }
    }

    /** 启用/完全停用药物；确认因身体不适停用时彻底停止该药，并清空连续跳过记录。 */
    fun toggleEnabled(id: String) {
        val current = _medications.value.find { it.id == id } ?: return
        if (current.enabled) {
            stopMedication(id, "身体不适，已停止服用")
        } else {
            restoreMedication(current)
        }
    }

    private fun restoreMedication(medication: Medication) {
        if (medication.enabled || _medications.value.none { it == medication }) return
        viewModelScope.launch {
            val restored = medication.copy(enabled = true, pauseReason = "", pausedOnDateIso = null)
            skipStreaks = skipStreaks - medication.id
            withContext(Dispatchers.IO) {
                storage.updateMedication(restored)
                storage.clearDiscomfortStreak(medication.id)
            }
            markLocalConfigDirtyAndSync()
            loadData()
        }
    }

    fun stopMedication(id: String, reason: String = "身体不适，已停止服用") {
        if (_discomfortPausePrompt.value?.medication?.id == id) {
            _discomfortPausePrompt.value = null
        }
        viewModelScope.launch {
            val current = _medications.value.find { it.id == id }
            skipStreaks = skipStreaks - id
            if (current != null) {
                val stopped = current.copy(
                    enabled = false,
                    pausedOnDateIso = null,
                    pauseReason = reason
                )
                withContext(Dispatchers.IO) {
                    storage.updateMedication(stopped)
                    storage.clearDiscomfortStreak(id)
                }
                markLocalConfigDirtyAndSync()
                loadData()
            } else {
                withContext(Dispatchers.IO) { storage.clearDiscomfortStreak(id) }
            }
        }
    }

    fun pauseMedicationLongTerm(id: String, consecutiveDays: Int) {
        stopMedication(id, "连续 ${consecutiveDays} 天不需要服，已停止服用")
    }

    fun dismissDiscomfortPrompt() {
        _discomfortPausePrompt.value = null
    }

    /**
     * 长按拖动完成后一次性持久化最新服药顺位
     */
    fun reorderMedications(orderedIds: List<String>) {
        viewModelScope.launch {
            val currentMap = _medications.value.associateBy { it.id }
            val reordered = orderedIds.mapNotNull { currentMap[it] } +
                _medications.value.filterNot { orderedIds.contains(it.id) }
            val reindexed = reordered.mapIndexed { index, med -> med.copy(sortOrder = index + 1) }
            _medications.value = reindexed
            _isCustomMedicationOrder.value = true
            withContext(Dispatchers.IO) {
                storage.setCustomMedicationOrderEnabled(true)
                storage.saveMedications(reindexed)
                AlarmScheduler.scheduleAll(getApplication(), reindexed, _slotConfigs.value, _reminderSettings.value)
            }
            markLocalConfigDirtyAndSync()
        }
    }

    /**
     * 恢复按药品名称拼音 / 英文首字母 A–Z 默认排序
     */
    fun resetMedicationOrderToPinyin() {
        viewModelScope.launch {
            val reindexed = MedicationNameSorter.sortDefault(_medications.value)
                .mapIndexed { index, med -> med.copy(sortOrder = index + 1) }
            _medications.value = reindexed
            _isCustomMedicationOrder.value = false
            withContext(Dispatchers.IO) {
                storage.setCustomMedicationOrderEnabled(false)
                storage.saveMedications(reindexed)
                AlarmScheduler.scheduleAll(getApplication(), reindexed, _slotConfigs.value, _reminderSettings.value)
            }
            markLocalConfigDirtyAndSync()
        }
    }

    /**
     * 调整服药推荐顺序 (direction: -1 上移 / +1 下移)
     */
    fun moveMedicationOrder(id: String, direction: Int) {
        viewModelScope.launch {
            val reindexed = withContext(Dispatchers.IO) {
                val list = storage.getMedications().sortedBy { it.sortOrder }.toMutableList()
                val idx = list.indexOfFirst { it.id == id }
                if (idx < 0) return@withContext null
                val targetIdx = idx + direction
                if (targetIdx !in list.indices) return@withContext null

                val moved = list.removeAt(idx)
                list.add(targetIdx, moved)

                val result = list.mapIndexed { index, med -> med.copy(sortOrder = index + 1) }
                storage.setCustomMedicationOrderEnabled(true)
                storage.saveMedications(result)
                AlarmScheduler.scheduleAll(getApplication(), result, _slotConfigs.value, _reminderSettings.value)
                result
            } ?: return@launch

            _isCustomMedicationOrder.value = true
            _medications.value = reindexed
            markLocalConfigDirtyAndSync()
        }
    }

    fun saveMedication(
        medication: Medication,
        isEdit: Boolean,
        newDraftSlots: List<SlotConfig> = emptyList()
    ): Boolean {
        val current = _slotConfigs.value
        val usedDrafts = newDraftSlots.filter { draft ->
            draft.code in medication.slots && current.none { it.code == draft.code }
        }
        val mergedSlots = (current + usedDrafts).distinctBy { it.code }.sortedBy { it.totalMinutes() }
        val defaultType = _reminderSettings.value.resolvedDefaultType()
        if (usedDrafts.any { it.findReminderConflict(mergedSlots, defaultType) != null }) return false

        viewModelScope.launch {
            if (usedDrafts.isNotEmpty()) {
                _slotConfigs.value = mergedSlots
                withContext(Dispatchers.IO) {
                    storage.saveSlotConfigs(mergedSlots)
                }
            }
            withContext(Dispatchers.IO) {
                if (isEdit) storage.updateMedication(medication)
                else storage.addMedication(medication)
                if (medication.enabled || medication.pausedOnDateIso == null) {
                    skipStreaks = skipStreaks - medication.id
                    storage.clearDiscomfortStreak(medication.id)
                }
            }
            if (medication.pausedOnDateIso == null) {
                markLocalConfigDirtyAndSync()
            } else {
                syncIfChanged()
            }
            loadData()
        }
        return true
    }

    fun addMedication(medication: Medication) {
        saveMedication(medication, isEdit = false)
    }

    fun updateMedication(medication: Medication) {
        saveMedication(medication, isEdit = true)
    }

    fun deleteMedication(id: String) {
        viewModelScope.launch {
            skipStreaks = skipStreaks - id
            withContext(Dispatchers.IO) {
                storage.deleteMedication(id)
                storage.clearDiscomfortStreak(id)
            }
            markLocalConfigDirtyAndSync()
            loadData()
        }
    }

    fun updatePinnedCategories(ordered: List<String>) {
        val clean = ordered
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_PINNED_CATEGORIES)
        if (clean.isEmpty()) return
        _pinnedCategories.value = clean
        viewModelScope.launch(Dispatchers.IO) {
            storage.savePinnedCategories(clean)
        }
    }

    fun pinCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val current = _pinnedCategories.value
        if (current.contains(trimmed) || current.size >= MAX_PINNED_CATEGORIES) return
        updatePinnedCategories(current + trimmed)
    }

    fun unpinCategory(name: String) {
        val current = _pinnedCategories.value
        if (current.size <= MIN_PINNED_CATEGORIES) return
        val next = current.filter { it != name }
        if (next.isEmpty()) return
        updatePinnedCategories(next)
    }

    fun addCustomCategory(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        val currentPinned = _pinnedCategories.value
        val alreadyPinned = currentPinned.contains(trimmed)
        if (alreadyPinned) return false
        val nextCustom = (_customCategories.value + trimmed).distinct()
        val canPinMore = currentPinned.size < MAX_PINNED_CATEGORIES
        val nextPinned = if (canPinMore) (currentPinned + trimmed).distinct() else currentPinned
        _customCategories.value = nextCustom
        _pinnedCategories.value = nextPinned
        viewModelScope.launch(Dispatchers.IO) {
            storage.saveCustomCategories(nextCustom)
            if (canPinMore) storage.savePinnedCategories(nextPinned)
        }
        return canPinMore
    }

    companion object {
        const val MIN_PINNED_CATEGORIES = 1
        const val MAX_PINNED_CATEGORIES = 10
    }

    fun refreshBinding() {
        if (bindingJob?.isActive == true || _syncStatus.value.busy || _resetting.value) return
        bindingJob = viewModelScope.launch {
            val before = _recordControl.value
            val result = withContext(Dispatchers.IO) { runCatching { records.binding() } }
            if (!_syncStatus.value.busy && !_resetting.value && before === _recordControl.value) {
                _recordControl.value = result.getOrNull()
            }
        }
    }

    fun confirmRecordReset(control: RecordControl, version: String, onResult: (String) -> Unit) {
        if (_resetting.value) return
        viewModelScope.launch {
            // 不把清空操作排在同步或另一次重置之后，旧弹窗也不能清空新记录。
            if (!syncMutex.tryLock()) {
                onResult("同步中，请稍后重试")
                return@launch
            }
            val result = try {
                if (control.bound || control != _recordControl.value || version != _recordVersion.value) {
                    onResult("记录或绑定状态已更新")
                    return@launch
                }
                applyRecordReset(version)
            } finally {
                syncMutex.unlock()
            }
            onResult(if (result.isSuccess) "已重置" else result.exceptionOrNull()?.message ?: "重置失败")
            syncNow()
        }
    }

    // 微信已重置时直接切换版本。只有未绑定设备的本机按钮需要发起请求。
    private suspend fun applyRecordReset(version: String, remoteVersion: String? = null): Result<Unit> {
        _resetting.value = true
        try {
            val result = runCatching {
                doseLogMutex.withLock {
                    withContext(Dispatchers.IO) {
                        synchronized(FamilySyncEngine.syncLock) {
                            syncPrefs.activateRecords(remoteVersion ?: records.resetUnbound(version))
                        }
                    }
                }
            }
            if (result.isSuccess) {
                _recordVersion.value = syncPrefs.recordVersion()
                _progressByDose.value = emptyMap()
                _completedSlots.value = emptySet()
                _reminderLogs.value = emptyList()
                _completedDose.value = null
                _supplementalDosePrompt.value = null
                _discomfortPausePrompt.value = null
                _requestedGuideDose.value = null
                skipStreaks = emptyMap()
                pendingSupplementalCheck = false
                pendingSupplementalCheckOnReset = false
                loadData(autoAdvanceSlot = true)
            }
            return result
        } finally {
            _resetting.value = false
        }
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        storage.exportBackupJson()
    }

    fun importBackupJson(json: String, onResult: (Result<BackupImportSummary>) -> Unit) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { storage.importBackupJson(json) }
            if (res.isSuccess) {
                markLocalConfigDirtyAndSync()
                loadData(autoAdvanceSlot = true)
            }
            onResult(res)
        }
    }

    // ── 家庭云同步（微信小程序体验版 + 微信云开发，MD5 主动检测 + 被动动态绑定码）──
    private fun markLocalConfigDirtyAndSync() {
        syncPrefs.setLocalConfigDirty(true)
        syncIfChanged()
    }

    private fun syncIfChanged() {
        syncNow(forceNetwork = false)
    }

    fun renameFamilySpace(newName: String) {
        val name = newName.trim().ifEmpty { FamilySyncMd5.DEFAULT_FAMILY_NAME }
        viewModelScope.launch {
            // 避免进行中的同步响应覆盖刚保存的名称。
            syncMutex.withLock {
                if (name == syncPrefs.getFamilyName()) return@launch
                syncPrefs.setFamilyName(name)
                syncPrefs.setFamilyNameDirty(true)
                _syncStatus.value = syncPrefs.readStatusSnapshot()
            }
            syncIfChanged()
        }
    }

    fun syncNow(forceNetwork: Boolean = true) {
        if (!syncConfigured) {
            _syncStatus.value = syncPrefs.readStatusSnapshot(SyncPhase.ERROR)
                .copy(message = "家庭同步配置不完整")
            return
        }
        viewModelScope.launch {
            if (!syncMutex.tryLock()) {
                syncRerunRequested = true
                forceSyncRerun = forceSyncRerun || forceNetwork
                return@launch
            }
            try {
                var force = forceNetwork
                do {
                    syncRerunRequested = false
                    forceSyncRerun = false
                    // 引擎已经比较过今日状态，避免再读一遍全量药单和日志。
                    val backgroundUpdated = _syncStatus.value.syncedConfigVersion != syncPrefs.getSyncedConfigVersion()
                    // 保留上次同步结果，仅首页展示加载进度。
                    _syncStatus.value = syncPrefs.readStatusSnapshot().copy(busy = true)
                    val finalOutcome = withContext(Dispatchers.IO) { syncEngine.sync(forceNetwork = force) }
                    if (force || finalOutcome.recordControl != null) {
                        _recordControl.value = finalOutcome.recordControl
                    }
                    val reset = finalOutcome.resetVersion?.let { applyRecordReset(_recordVersion.value, it) }
                    if (reset?.isSuccess == true) {
                        syncRerunRequested = true
                        forceSyncRerun = true
                        Toast.makeText(getApplication(), "服药记录已重置", Toast.LENGTH_SHORT).show()
                    } else if (reset != null) {
                        syncPrefs.setLastSyncError("重置失败，请重试")
                    }
                    // 仅本地比对时不覆盖上一次失败，也不把检查时间当成成功时间。
                    _syncStatus.value = syncPrefs.readStatusSnapshot()
                    FamilySyncScheduler.updateSchedule(getApplication(), syncPrefs.needsUploadRetry())
                    if (reset?.isSuccess != true && (finalOutcome.remoteConfigApplied || backgroundUpdated)) {
                        val shouldCheckSupplemental = pendingSupplementalCheck
                        pendingSupplementalCheck = false
                        loadData(
                            autoAdvanceSlot = false,
                            checkSupplementalAfterLoad = shouldCheckSupplemental
                        )
                    } else if (pendingSupplementalCheck && _loadedDateIso.value != null) {
                        pendingSupplementalCheck = false
                        evaluateSupplementalPromptIfNeeded()
                    }
                    force = forceSyncRerun
                } while (syncRerunRequested && syncConfigured)
            } finally {
                syncMutex.unlock()
            }
        }
    }

    fun requestDynamicPairCode(refresh: Boolean = false) {
        if (pairCodeJob?.isActive == true) return
        val currentCode = _pairCodeResult.value?.activePairCode
        if (!refresh && currentCode != null && currentCode.remainingSeconds(System.currentTimeMillis()) > 0) return

        _pairCodeResult.value = null
        pairCodeJob = viewModelScope.launch {
            // 绑定码也会上传药单，与前台同步串行执行。生成失败只在弹窗内提示。
            val result = syncMutex.withLock {
                withContext(Dispatchers.IO) { syncEngine.createPairCode() }
            }
            if (result.success) {
                FamilySyncScheduler.updateSchedule(getApplication(), syncPrefs.needsUploadRetry())
                _syncStatus.value = syncPrefs.readStatusSnapshot()
            }
            _pairCodeResult.value = result
            if (result.needsSync || syncRerunRequested) syncNow()
        }
    }

}
