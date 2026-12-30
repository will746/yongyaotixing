package com.imm.yongyaotixing

import com.google.gson.Gson
import com.imm.yongyaotixing.data.model.BackupMedication
import com.imm.yongyaotixing.data.model.BackupSlot
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.sync.ActivePairCode
import com.imm.yongyaotixing.sync.AppSyncRequest
import com.imm.yongyaotixing.sync.AppSyncResponse
import com.imm.yongyaotixing.sync.CreatePairCodeRequest
import com.imm.yongyaotixing.sync.CreatePairCodeResponse
import com.imm.yongyaotixing.sync.FamilySyncEngine
import com.imm.yongyaotixing.sync.FamilySyncLocalData
import com.imm.yongyaotixing.sync.FamilySyncSettings
import com.imm.yongyaotixing.sync.FamilySyncStateStore
import com.imm.yongyaotixing.sync.FamilySyncTransport
import com.imm.yongyaotixing.sync.PendingDoseDay
import com.imm.yongyaotixing.sync.RecordReset
import com.imm.yongyaotixing.sync.needsUploadRetry
import com.imm.yongyaotixing.sync.RecordControl
import com.imm.yongyaotixing.sync.ReminderLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilySyncEngineTest {

    private class FakeStateStore(
        private var settings: FamilySyncSettings = FamilySyncSettings(
            endpointUrl = "https://example.tcloudbase.com/familySync",
            familyCode = "ABCD1234",
            syncSecret = "sec123"
        )
    ) : FamilySyncStateStore {
        override fun recordKey() = "a".repeat(32)
        override fun recordVersion() = "b".repeat(32)
        private var version = 0
        private var dirty = false
        private var lastSyncAt = 0L
        private var familyName = ""
        private var familyNameDirty = false
        private var lastSyncedConfigMd5 = ""
        private var lastSyncedStateMd5 = ""
        private var lastMessage = ""
        private var lastError = ""

        private val pending = sortedMapOf<String, PendingDoseDay>()
        override fun pendingDates() = pending.keys.toList()
        override fun pendingDay(date: String) = pending[date]
        override fun savePendingDay(day: PendingDoseDay) { pending[day.todayIso] = day }
        override fun removePendingDays(dates: Set<String>) { pending.keys.removeAll(dates) }

        override fun getSettings() = settings
        override fun saveSettings(settings: FamilySyncSettings) {
            this.settings = settings
        }
        override fun getSyncedConfigVersion() = version
        override fun setSyncedConfigVersion(version: Int) {
            this.version = version
        }
        override fun isLocalConfigDirty() = dirty
        override fun setLocalConfigDirty(dirty: Boolean) {
            this.dirty = dirty
        }
        override fun getLastSyncAt() = lastSyncAt
        override fun setLastSyncAt(timestamp: Long) {
            this.lastSyncAt = timestamp
        }
        override fun getFamilyName() = familyName
        override fun setFamilyName(name: String) {
            this.familyName = name
        }
        override fun isFamilyNameDirty() = familyNameDirty
        override fun setFamilyNameDirty(dirty: Boolean) {
            this.familyNameDirty = dirty
        }
        override fun getLastSyncedConfigMd5() = lastSyncedConfigMd5
        override fun setLastSyncedConfigMd5(md5: String) {
            this.lastSyncedConfigMd5 = md5
        }
        override fun getLastSyncedStateMd5() = lastSyncedStateMd5
        override fun setLastSyncedStateMd5(md5: String) {
            this.lastSyncedStateMd5 = md5
        }
        override fun getLastSyncMessage() = lastMessage
        override fun setLastSyncMessage(message: String) {
            this.lastMessage = message
        }
        override fun getLastSyncError() = lastError
        override fun setLastSyncError(error: String) {
            this.lastError = error
        }
    }

    private class FakeLocalData(
        var dateIso: String = "2026-12-24",
        var slots: List<SlotConfig> = emptyList(),
        var meds: List<Medication> = emptyList(),
        var logs: List<ReminderLogEntry> = emptyList(),
        var doses: Map<String, Pair<Set<String>, Set<String>>> = emptyMap()
    ) : FamilySyncLocalData {
        override fun todayIso() = dateIso
        override fun getSlotConfigs() = slots
        override fun saveSlotConfigs(configs: List<SlotConfig>) {
            slots = configs
        }
        override fun getMedications() = meds
        override fun saveMedications(medications: List<Medication>) {
            meds = medications
        }
        override fun getReminderLogs() = logs
        override fun getTodayDoses(todayIso: String) = doses
    }

    private class FakeTransport(
        private val handler: (url: String, body: String, secret: String) -> Result<String>
    ) : FamilySyncTransport {
        var lastRequestBody: String = ""
        var lastSecret: String = ""
        override fun postJson(url: String, jsonBody: String, syncSecret: String): Result<String> {
            lastRequestBody = jsonBody
            lastSecret = syncSecret
            return handler(url, jsonBody, syncSecret)
        }
    }

    private val gson = Gson()

    @Test
    fun startupChecksCloudWithoutLocalChangesAndOnlySuccessMovesTheTimestamp() {
        val store = FakeStateStore()
        var requests = 0
        val unbound = RecordControl(false)
        val transport = FakeTransport { _, _, _ ->
            requests++
            if (requests == 2) return@FakeTransport Result.failure(IllegalStateException("offline"))
            Result.success(gson.toJson(AppSyncResponse(
                ok = true, configAction = AppSyncResponse.ACTION_UP_TO_DATE,
                serverTime = requests * 1000L, recordControl = if (requests == 1) RecordControl(true) else unbound
            )))
        }
        val local = FakeLocalData(doses = mapOf("am" to (setOf("a") to emptySet())))
        val engine = FamilySyncEngine(local, store, transport, gson)
        assertTrue(engine.sync(forceNetwork = true).success)
        assertEquals(1000L, store.getLastSyncAt())
        assertFalse(engine.hasLocalChanges())

        assertFalse(engine.sync(forceNetwork = true).success)
        assertTrue(store.getLastSyncError().isNotBlank())
        assertFalse(store.needsUploadRetry())
        assertTrue(engine.sync(forceNetwork = false).success)
        assertEquals(2, requests)
        assertEquals(1000L, store.getLastSyncAt())
        assertTrue(store.getLastSyncError().isNotBlank())

        assertEquals(unbound, engine.sync(forceNetwork = true).recordControl)
        assertEquals(3, requests)
        assertEquals(3000L, store.getLastSyncAt())
        assertEquals("", store.getLastSyncError())
    }

    @Test
    fun onlyTheCurrentFamilyCanReplaceTheDevicesRecordVersion() {
        val store = FakeStateStore()
        val next = "c".repeat(32)
        val response = AppSyncResponse(
            ok = false, error = "RECORDS_CHANGED", familyCode = store.getSettings().familyCode,
            recordControl = RecordControl(true), recordVersion = next
        )
        var reply = response
        val transport = FakeTransport { _, json, _ ->
            val request = gson.fromJson(json, AppSyncRequest::class.java)
            assertEquals(store.recordKey(), request.recordKey)
            assertEquals(store.recordVersion(), request.recordVersion)
            Result.success(gson.toJson(reply))
        }
        val engine = FamilySyncEngine(FakeLocalData(), store, transport, gson)
        assertEquals(next, engine.sync().resetVersion)
        for (invalid in listOf(response.copy(familyCode = "OTHER"), response.copy(error = "UNKNOWN"),
            response.copy(recordVersion = "bad"), response.copy(recordControl = null),
            response.copy(recordVersion = store.recordVersion()))) {
            reply = invalid
            assertNull(engine.sync().resetVersion)
        }
    }

    @Test
    fun bindingQueryDoesNotUploadDosesAndUnboundResetUsesTheDisplayedVersion() {
        val store = FakeStateStore()
        val next = "c".repeat(32)
        val actions = mutableListOf<String>()
        val service = RecordReset(store, FakeTransport { _, json, _ ->
            val request = gson.fromJson(json, Map::class.java)
            actions.add(request["action"].toString())
            assertEquals(store.recordVersion(), request["recordVersion"])
            assertEquals(store.recordKey(), request["recordKey"])
            assertEquals(setOf("action", "familyCode", "recordVersion", "recordKey"), request.keys)
            Result.success(gson.toJson(AppSyncResponse(
                ok = true, familyCode = store.getSettings().familyCode,
                recordControl = RecordControl(false), recordVersion = next
            )))
        })
        assertFalse(service.binding().bound)
        // 弹窗仍指向旧版本时不能发起任何重置请求。
        assertTrue(runCatching { service.resetUnbound("a".repeat(32)) }.isFailure)
        assertEquals(next, service.resetUnbound(store.recordVersion()))
        assertEquals(listOf("getBindingStatus", "resetAppRecords"), actions)
    }

    @Test
    fun backgroundRetryIsOnlyForPendingWrites() {
        val store = FakeStateStore()
        assertFalse(store.needsUploadRetry())
        store.setLastSyncError("offline")
        assertFalse(store.needsUploadRetry())
        store.setLocalConfigDirty(true)
        assertTrue(store.needsUploadRetry())
        store.setLocalConfigDirty(false)
        store.setFamilyNameDirty(true)
        assertTrue(store.needsUploadRetry())
        store.setFamilyNameDirty(false)
        assertFalse(store.needsUploadRetry())
    }

    @Test
    fun missingFamilyCodeDoesNotCallTransport() {
        var called = false
        val store = FakeStateStore(FamilySyncSettings())
        val local = FakeLocalData()
        val transport = FakeTransport { _, _, _ ->
            called = true
            Result.success("{}")
        }
        val engine = FamilySyncEngine(local, store, transport, gson)
        val outcome = engine.sync()

        assertTrue(outcome.success)
        assertFalse(called)
    }

    @Test
    fun defaultEndpointSyncsAsSoonAsFamilyCodeExists() {
        val unconfigured = FamilySyncSettings(endpointUrl = "", familyCode = "ABCD1234")
        assertFalse(unconfigured.isConfigured())

        val explicitUrl = "https://example.tcloudbase.com/familySync"
        val configured = FamilySyncSettings(endpointUrl = explicitUrl, familyCode = "ABCD1234")
        val transport = FakeTransport { url, _, _ ->
            assertEquals(explicitUrl, url)
            Result.success(gson.toJson(AppSyncResponse(ok = true, configAction = AppSyncResponse.ACTION_UP_TO_DATE)))
        }
        val engine = FamilySyncEngine(FakeLocalData(), FakeStateStore(configured), transport, gson)

        assertTrue(engine.sync().success)
        assertEquals("appSync", gson.fromJson(transport.lastRequestBody, AppSyncRequest::class.java).action)

        if (FamilySyncSettings.DEFAULT_ENDPOINT_URL.isNotBlank()) {
            val defaultSettings = FamilySyncSettings(familyCode = "ABCD1234")
            assertTrue(defaultSettings.hasEndpoint())
            assertEquals(FamilySyncSettings.DEFAULT_ENDPOINT_URL, defaultSettings.normalizedEndpointUrl())
        }
    }

    @Test
    fun stalePairingRequestsASyncWithoutRetryingOrdinaryFailures() {
        var error = "RECORDS_CHANGED"
        val transport = FakeTransport { _, _, _ ->
            Result.success(gson.toJson(CreatePairCodeResponse(ok = false, error = error)))
        }
        val engine = FamilySyncEngine(FakeLocalData(), FakeStateStore(), transport, gson)
        val stale = engine.createPairCode()
        assertFalse(stale.success)
        assertTrue(stale.needsSync)
        error = "INVALID_PLAN"
        assertFalse(engine.createPairCode().needsSync)
    }

    @Test
    fun bindingCodeRemainsValidUntilTheExactExpiry() {
        val code = ActivePairCode("012345", "ABCD1234", expiresAt = 300_000L)
        assertEquals(300L, code.remainingSeconds(0L))
        assertEquals(1L, code.remainingSeconds(299_999L))
        assertEquals(0L, code.remainingSeconds(300_000L))
        assertEquals(0L, code.remainingSeconds(301_000L))
    }

    @Test
    fun bindingCodeUsesServerTimeEvenWhenDeviceClockIsBehind() {
        val transport = FakeTransport { _, _, _ ->
            Result.success(gson.toJson(CreatePairCodeResponse(
                ok = true, familyCode = "ABCD1234", pairCode = "012345",
                serverTime = 900_000L, expiresAt = 1_200_000L
            )))
        }
        val engine = FamilySyncEngine(FakeLocalData(), FakeStateStore(), transport, gson, nowProvider = { 100_000L })
        val code = requireNotNull(engine.createPairCode().activePairCode)
        assertEquals("012345", code.pairCode)
        assertEquals(300L, code.remainingSeconds(100_000L))
        assertEquals(30L, code.remainingSeconds(370_000L))
        assertEquals(0L, code.remainingSeconds(400_000L))
    }

    @Test
    fun failedInvitationDoesNotOverwriteSyncStatus() {
        val store = FakeStateStore().apply { setLastSyncAt(1234L) }
        val transport = FakeTransport { _, _, _ -> Result.failure(IllegalStateException("timeout")) }
        val engine = FamilySyncEngine(FakeLocalData(), store, transport, gson)

        assertFalse(engine.createPairCode().success)
        assertEquals(1234L, store.getLastSyncAt())
        assertEquals("", store.getLastSyncError())
    }

    @Test
    fun firstUploadAcceptedLocalUpdatesVersionAndClearsDirty() {
        val store = FakeStateStore().apply { setLocalConfigDirty(true) }
        val local = FakeLocalData(
            slots = listOf(SlotConfig(code = "morning", hour = 9, minute = 0, label = "早晨")),
            meds = listOf(Medication(id = "m1", name = "氨氯地平片", slots = listOf("morning"))),
            doses = mapOf("morning" to (setOf("m1") to emptySet()))
        )
        val transport = FakeTransport { _, _, _ ->
            Result.success(
                gson.toJson(
                    AppSyncResponse(
                        ok = true,
                        configAction = AppSyncResponse.ACTION_ACCEPTED_LOCAL,
                        configVersion = 1,
                        familyName = "爸妈的药箱",
                        serverTime = 1700000001000L
                    )
                )
            )
        }
        val engine = FamilySyncEngine(local, store, transport, gson)
        val outcome = engine.sync()

        val sent = gson.fromJson(transport.lastRequestBody, AppSyncRequest::class.java)
        assertEquals("sec123", transport.lastSecret)
        assertEquals("ABCD1234", sent.familyCode)
        assertEquals(listOf("m1"), sent.todayDoses["morning"]?.taken)
        assertTrue(outcome.success)
        assertFalse(outcome.remoteConfigApplied)
        assertEquals(1, store.getSyncedConfigVersion())
        assertFalse(store.isLocalConfigDirty())
        assertEquals("爸妈的药箱", store.getFamilyName())
        assertEquals(1700000001000L, store.getLastSyncAt())
    }

    @Test
    fun applyRemoteOverridesConfigWhilePreservingLocalTodayPause() {
        var appliedCount = 0
        val store = FakeStateStore().apply {
            setSyncedConfigVersion(1)
            setLocalConfigDirty(false)
        }
        val local = FakeLocalData(
            dateIso = "2026-12-24",
            slots = listOf(SlotConfig(code = "morning", hour = 9, minute = 0, label = "早晨")),
            meds = listOf(
                Medication(
                    id = "m1",
                    name = "旧药名",
                    slots = listOf("morning"),
                    enabled = false,
                    pauseReason = "今天暂停使用，明天自动恢复服用",
                    pausedOnDateIso = "2026-12-24"
                )
            )
        )
        val requests = mutableListOf<AppSyncRequest>()
        val transport = FakeTransport { _, body, _ ->
            val req = gson.fromJson(body, AppSyncRequest::class.java)
            requests += req
            if (req.localConfigVersion == 3) {
                return@FakeTransport Result.success(gson.toJson(AppSyncResponse(
                    ok = true, configAction = AppSyncResponse.ACTION_UP_TO_DATE, configVersion = 3
                )))
            }
            Result.success(
                gson.toJson(
                    AppSyncResponse(
                        ok = true,
                        configAction = AppSyncResponse.ACTION_APPLY_REMOTE,
                        configVersion = 3,
                        familyName = "爸妈的药箱",
                        slotConfigs = listOf(
                            BackupSlot(
                                code = "morning",
                                label = "早晨",
                                hour = 8,
                                minute = 30,
                                reminderType = SlotReminderType.FULL_SCREEN,
                                earlyReminderEnabled = true,
                                earlyReminderMinutes = 20
                            ),
                            BackupSlot(
                                code = "evening",
                                label = "晚上",
                                hour = 20,
                                minute = 0,
                                reminderType = SlotReminderType.ALARM,
                                earlyReminderEnabled = false,
                                earlyReminderMinutes = 30
                            )
                        ),
                        medications = listOf(
                            BackupMedication(
                                id = "m1",
                                name = "氨氯地平片（家属改）",
                                category = "高血压",
                                slots = listOf("morning"),
                                enabled = true
                            ),
                            BackupMedication(
                                id = "m2",
                                name = "阿司匹林",
                                category = "心脑血管",
                                slots = listOf("evening"),
                                enabled = true
                            )
                        ),
                        serverTime = 1700000002000L
                    )
                )
            )
        }

        val engine = FamilySyncEngine(
            localData = local,
            stateStore = store,
            transport = transport,
            gson = gson,
            onRemoteConfigApplied = { slots, meds ->
                appliedCount++
                assertEquals(2, slots.size)
                assertEquals(2, meds.size)
            }
        )
        val outcome = engine.sync()

        assertTrue(outcome.success)
        assertTrue(outcome.remoteConfigApplied)
        assertEquals(1, appliedCount)
        assertEquals(listOf(1, 3), requests.map { it.localConfigVersion })
        assertFalse(requests.last().localConfigDirty)
        assertEquals(listOf("m1"), requests.last().todayPausedIds)
        assertEquals(8, requests.last().slotConfigs.first().hour)
        assertFalse(engine.hasLocalChanges())
        assertEquals(3, store.getSyncedConfigVersion())
        assertEquals(2, local.slots.size)
        assertEquals(8, local.slots[0].hour)
        assertEquals(30, local.slots[0].minute)
        val m1 = local.meds.first { it.id == "m1" }
        assertEquals("氨氯地平片（家属改）", m1.name)
        assertFalse(m1.enabled)
        assertEquals("2026-12-24", m1.pausedOnDateIso)
        val m2 = local.meds.first { it.id == "m2" }
        assertTrue(m2.enabled)
        assertNull(m2.pausedOnDateIso)
    }

    @Test
    fun networkFailurePreservesLocalDataAndDirtyFlag() {
        val store = FakeStateStore().apply {
            setSyncedConfigVersion(2)
            setLocalConfigDirty(true)
        }
        val local = FakeLocalData(
            meds = listOf(Medication(id = "m1", name = "保持不变", slots = listOf("morning")))
        )
        val transport = FakeTransport { _, _, _ ->
            Result.failure(RuntimeException("timeout"))
        }
        val engine = FamilySyncEngine(local, store, transport, gson)
        val outcome = engine.sync()

        assertFalse(outcome.success)
        assertEquals(2, store.getSyncedConfigVersion())
        assertTrue(store.isLocalConfigDirty())
        assertEquals("保持不变", local.meds.first().name)
        assertTrue(store.getLastSyncError().contains("超时"))
    }

    @Test
    fun createPairCodePersistsFamilyCodeAndReturnsSixDigitCode() {
        val store = FakeStateStore(
            FamilySyncSettings(
                endpointUrl = "https://example.tcloudbase.com/familySync",
                familyCode = "",
                syncSecret = "sec123"
            )
        )
        val local = FakeLocalData(
            slots = listOf(SlotConfig(code = "morning", hour = 9, minute = 0, label = "早晨")),
            meds = listOf(Medication(id = "m1", name = "氨氯地平片", slots = listOf("morning")))
        )
        val transport = FakeTransport { _, _, _ ->
            Result.success(
                gson.toJson(
                    CreatePairCodeResponse(
                        ok = true,
                        familyCode = "K7M3P9QX",
                        familyName = "爸妈的药箱",
                        pairCode = "482916",
                        expiresAt = 1700000300000L,
                        ttlSeconds = 300,
                        configVersion = 1,
                        serverTime = 1700000000000L
                    )
                )
            )
        }
        val engine = FamilySyncEngine(local, store, transport, gson)
        val outcome = engine.createPairCode("爸妈的药箱")

        val sent = gson.fromJson(transport.lastRequestBody, CreatePairCodeRequest::class.java)
        assertEquals("createPairCode", sent.action)
        assertEquals(1, sent.medications.size)
        assertTrue(outcome.success)
        assertEquals("482916", outcome.activePairCode?.pairCode)
        assertEquals("482 916", outcome.activePairCode?.formattedPairCode())
        assertEquals("K7M3P9QX", store.getSettings().familyCode)
        assertEquals(1, store.getSyncedConfigVersion())
        assertEquals("爸妈的药箱", store.getFamilyName())
    }

    @Test
    fun invitationKeepsPendingEditsAndDoesNotAcknowledgeUnseenRemoteConfig() {
        val store = FakeStateStore().apply {
            setSyncedConfigVersion(2)
            setLastSyncAt(100L)
            setLocalConfigDirty(true)
        }
        val transport = FakeTransport { _, _, _ ->
            Result.success(gson.toJson(CreatePairCodeResponse(
                ok = true, familyCode = "ABCD1234", pairCode = "482916", configVersion = 3
            )))
        }
        val result = FamilySyncEngine(FakeLocalData(), store, transport, gson).createPairCode()

        assertTrue(result.success)
        assertTrue(result.needsSync)
        assertEquals(2, store.getSyncedConfigVersion())
        assertTrue(store.isLocalConfigDirty())
        assertEquals(100L, store.getLastSyncAt())
    }

    @Test
    fun md5ChangeDetectionSkipsUnchangedAndAutoSyncsWhenMedicationPausedOrDoseCompleted() {
        var callCount = 0
        val store = FakeStateStore().apply {
            setFamilyName("家庭用药")
        }
        val local = FakeLocalData(
            dateIso = "2026-12-25",
            slots = listOf(SlotConfig(code = "morning", hour = 9, minute = 0, label = "早晨")),
            meds = listOf(Medication(id = "m1", name = "二甲双胍", slots = listOf("morning"), enabled = true))
        )
        val transport = FakeTransport { _, body, _ ->
            callCount++
            val req = gson.fromJson(body, AppSyncRequest::class.java)
            val action = if (req.localConfigDirty || callCount == 1) {
                AppSyncResponse.ACTION_ACCEPTED_LOCAL
            } else {
                AppSyncResponse.ACTION_UP_TO_DATE
            }
            Result.success(
                gson.toJson(
                    AppSyncResponse(
                        ok = true,
                        configAction = action,
                        configVersion = callCount,
                        familyName = req.familyName,
                        serverTime = 1700001000000L + callCount
                    )
                )
            )
        }
        val engine = FamilySyncEngine(local, store, transport, gson)

        // 1) 首次同步上传初始药单，记录 MD5
        val first = engine.sync(forceNetwork = false)
        assertTrue(first.success)
        assertEquals(1, callCount)
        assertFalse(engine.hasLocalChanges())

        // 2) 配置与打卡均未变化时，被动检测 (forceNetwork = false) 不发起网络请求
        val skipped = engine.sync(forceNetwork = false)
        assertTrue(skipped.success)
        assertEquals(1, callCount)

        // 3) 服药完成导致 todayDoses 变化 -> MD5 变化触发同步，但配置未脏
        local.doses = mapOf("morning" to (setOf("m1") to emptySet()))
        assertTrue(engine.hasLocalChanges())
        val doseSynced = engine.sync(forceNetwork = false)
        assertTrue(doseSynced.success)
        assertEquals(2, callCount)
        val doseReq = gson.fromJson(transport.lastRequestBody, AppSyncRequest::class.java)
        assertFalse(doseReq.localConfigDirty)

        // 4) 药品停用导致配置 MD5 变化 -> 无需手动标记 dirty 也自动以 localConfigDirty=true 上传
        local.meds = listOf(
            Medication(id = "m1", name = "二甲双胍", slots = listOf("morning"), enabled = false, pauseReason = "停用")
        )
        assertTrue(engine.hasLocalChanges())
        val pauseSynced = engine.sync(forceNetwork = false)
        assertTrue(pauseSynced.success)
        assertEquals(3, callCount)
        val pauseReq = gson.fromJson(transport.lastRequestBody, AppSyncRequest::class.java)
        assertTrue(pauseReq.localConfigDirty)
    }

    @Test
    fun rejectsWrongFamilyMissingPlanAndOldOrUnknownResponsesWithoutAcknowledging() {
        for (result in listOf(
            AppSyncResponse(ok = true, familyCode = "WRONG123", configAction = "UP_TO_DATE", configVersion = 2),
            AppSyncResponse(ok = true, configAction = "APPLY_REMOTE", configVersion = 3, medications = emptyList()),
            AppSyncResponse(ok = true, configAction = "UP_TO_DATE", configVersion = 1),
            AppSyncResponse(ok = true, configAction = "UNKNOWN", configVersion = 3)
        )) {
            val store = FakeStateStore().apply { setSyncedConfigVersion(2); setLocalConfigDirty(true) }
            val local = FakeLocalData(meds = listOf(Medication(id = "m1", name = "原药品")))
            val transport = FakeTransport { _, _, _ -> Result.success(gson.toJson(result)) }
            assertFalse(FamilySyncEngine(local, store, transport).sync().success)
            assertEquals("原药品", local.meds.single().name)
            assertTrue(store.isLocalConfigDirty())
            assertEquals(2, store.getSyncedConfigVersion())
        }
    }

    @Test
    fun temporaryPauseChangesDailyStateWithoutChangingLongTermPlan() {
        val store = FakeStateStore()
        val local = FakeLocalData(meds = listOf(Medication(id = "a", name = "A")))
        val transport = FakeTransport { _, _, _ ->
            Result.success(gson.toJson(AppSyncResponse(ok = true, configAction = "UP_TO_DATE", configVersion = 1)))
        }
        val engine = FamilySyncEngine(local, store, transport)
        assertTrue(engine.sync().success)
        local.meds = listOf(local.meds.single().copy(enabled = false, pausedOnDateIso = local.todayIso()))
        assertTrue(engine.hasLocalChanges())
        assertTrue(engine.sync(false).success)
        val request = gson.fromJson(transport.lastRequestBody, AppSyncRequest::class.java)
        assertTrue(request.medications.single().enabled)
        assertFalse(request.localConfigDirty)
        assertEquals(listOf("a"), request.todayPausedIds)
    }

    @Test
    fun offlineDoseIsRetriedOnItsOriginalDateUntilAcknowledged() {
        val local = FakeLocalData(
            slots = listOf(SlotConfig(code = "am", label = "早晨", hour = 8, minute = 30)),
            meds = listOf(Medication(id = "a", name = "示例", dosageValue = 0.5f, slots = listOf("am"))),
            doses = mapOf("am" to (setOf("a") to emptySet()))
        )
        val store = FakeStateStore()
        var attempt = 0
        val transport = FakeTransport { _, body, _ ->
            attempt++
            if (attempt == 1) return@FakeTransport Result.failure(IllegalStateException("timeout"))
            val req = gson.fromJson(body, AppSyncRequest::class.java)
            assertEquals("2026-12-25", req.todayIso)
            assertTrue(req.todayDoses.isEmpty())
            assertEquals("2026-12-24", req.previousDays.single().todayIso)
            assertEquals(0.5f, req.previousDays.single().medications.single().dosageValue)
            assertEquals(listOf("a"), req.previousDays.single().todayDoses.getValue("am").taken)
            Result.success(gson.toJson(AppSyncResponse(ok = true, configAction = "UP_TO_DATE",
                configVersion = 1, receivedDays = if (attempt == 3) listOf("2026-12-24") else null)))
        }
        val engine = FamilySyncEngine(local, store, transport)
        assertFalse(engine.sync().success)
        local.dateIso = "2026-12-25"
        local.doses = emptyMap()
        local.meds = listOf(local.meds.single().copy(dosageValue = 1f))
        engine.sync(false)
        assertTrue(engine.hasLocalChanges())
        assertTrue(engine.sync(false).success)
        assertTrue(store.pendingDates().isEmpty())
        assertFalse(engine.hasLocalChanges())
    }

    @Test
    fun failedReceiptKeepsAppliedPlanAndRetriesEvenWithoutAnotherEdit() {
        val store = FakeStateStore()
        val local = FakeLocalData()
        var calls = 0
        val transport = FakeTransport { _, _, _ ->
            when (++calls) {
                1 -> Result.success(gson.toJson(AppSyncResponse(ok = true, configVersion = 2,
                    configAction = "APPLY_REMOTE", medications = emptyList(),
                    slotConfigs = listOf(BackupSlot("am", "早晨", 8, 30)))))
                2 -> Result.failure(IllegalStateException("timeout"))
                else -> Result.success(gson.toJson(AppSyncResponse(ok = true, configVersion = 2,
                    configAction = "UP_TO_DATE")))
            }
        }
        val engine = FamilySyncEngine(local, store, transport)
        val first = engine.sync()
        assertTrue(first.remoteConfigApplied)
        assertFalse(first.success)
        assertTrue(engine.hasLocalChanges())
        assertEquals(2, calls)
        assertTrue(engine.sync(false).success)
        assertEquals(3, calls)
        assertFalse(engine.hasLocalChanges())
    }

    @Test
    fun wrongFamilyPairCodeIsNeverShownOrSaved() {
        val store = FakeStateStore()
        val transport = FakeTransport { _, _, _ -> Result.success(gson.toJson(CreatePairCodeResponse(
            ok = true, familyCode = "HOME9999", pairCode = "123456"
        ))) }
        val outcome = FamilySyncEngine(FakeLocalData(), store, transport).createPairCode()
        assertFalse(outcome.success)
        assertNull(outcome.activePairCode)
        assertEquals("ABCD1234", store.getSettings().familyCode)
    }
}
