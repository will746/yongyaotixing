package com.imm.yongyaotixing.sync

import android.content.Context
import com.google.gson.Gson

interface FamilySyncStateStore {
    fun recordKey(): String? = null
    fun recordVersion(): String = ""
    fun pendingDates(): List<String> = emptyList()
    fun pendingDay(date: String): PendingDoseDay? = null
    fun savePendingDay(day: PendingDoseDay) {}
    fun removePendingDays(dates: Set<String>) {}
    fun getSettings(): FamilySyncSettings
    fun saveSettings(settings: FamilySyncSettings)
    fun getSyncedConfigVersion(): Int
    fun setSyncedConfigVersion(version: Int)
    fun isLocalConfigDirty(): Boolean
    fun setLocalConfigDirty(dirty: Boolean)
    fun getLastSyncAt(): Long
    fun setLastSyncAt(timestamp: Long)
    fun getFamilyName(): String
    fun setFamilyName(name: String)
    fun isFamilyNameDirty(): Boolean = false
    fun setFamilyNameDirty(dirty: Boolean) {}
    fun getLastSyncedConfigMd5(): String = ""
    fun setLastSyncedConfigMd5(md5: String) {}
    fun getLastSyncedStateMd5(): String = ""
    fun setLastSyncedStateMd5(md5: String) {}
    fun getLastSyncMessage(): String
    fun setLastSyncMessage(message: String)
    fun getLastSyncError(): String
    fun setLastSyncError(error: String)
}

// 没有未上传的本地数据时，不安排后台网络请求。
internal fun FamilySyncStateStore.needsUploadRetry(): Boolean =
    getSettings().isConfigured() && (pendingDates().isNotEmpty() || isLocalConfigDirty() || isFamilyNameDirty())

class FamilySyncPreferences(context: Context) : FamilySyncStateStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val gson = Gson()

    override fun recordKey(): String {
        prefs.getString("record_device", null)?.let { return it }
        val key = java.util.UUID.randomUUID().toString().replace("-", "")
        check(prefs.edit().putString("record_device", key).commit())
        return key
    }

    override fun recordVersion(): String = prefs.getString(RECORD_VERSION, "").orEmpty()

    // 单次提交切换记录区并废弃旧的离线队列。保留家庭绑定、药品方案和提醒设置。
    internal fun activateRecords(id: String) {
        val edit = prefs.edit().putString(RECORD_VERSION, id).remove("reset_in_flight")
            .putString(KEY_LAST_SYNCED_STATE_MD5, "").remove(KEY_PENDING_DATES)
        pendingDates().forEach { edit.remove(KEY_PENDING_PREFIX + it) }
        check(edit.commit())
    }

    override fun pendingDates(): List<String> =
        prefs.getStringSet(KEY_PENDING_DATES, emptySet()).orEmpty().sorted()

    override fun pendingDay(date: String): PendingDoseDay? =
        prefs.getString(KEY_PENDING_PREFIX + date, null)?.let { gson.fromJson(it, PendingDoseDay::class.java) }

    override fun savePendingDay(day: PendingDoseDay) {
        prefs.edit().putString(KEY_PENDING_PREFIX + day.todayIso, gson.toJson(day))
            .putStringSet(KEY_PENDING_DATES, pendingDates().toSet() + day.todayIso).apply()
    }

    override fun removePendingDays(dates: Set<String>) {
        if (dates.isEmpty()) return
        val editor = prefs.edit()
        dates.forEach { editor.remove(KEY_PENDING_PREFIX + it) }
        editor.putStringSet(KEY_PENDING_DATES, pendingDates().toSet() - dates).apply()
    }

    private fun ensureDefaultFamilyCode(): String {
        val existing = prefs.getString(KEY_FAMILY_CODE, "")?.trim()?.uppercase().orEmpty()
        if (existing.length >= 4) return existing
        val generated = FamilySyncMd5.generateDefaultFamilyCode()
        prefs.edit().putString(KEY_FAMILY_CODE, generated).apply()
        return generated
    }

    override fun getSettings(): FamilySyncSettings = FamilySyncSettings(
        endpointUrl = prefs.getString(KEY_ENDPOINT_URL, null)
            ?.takeIf { it.isNotBlank() }
            ?: FamilySyncSettings.DEFAULT_ENDPOINT_URL,
        familyCode = ensureDefaultFamilyCode(),
        syncSecret = prefs.getString(KEY_SYNC_SECRET, "") ?: ""
    )

    override fun saveSettings(settings: FamilySyncSettings) {
        val previous = getSettings()
        val resolvedCode = settings.normalizedFamilyCode().takeIf { it.length >= 4 }
            ?: previous.normalizedFamilyCode()
        val resolvedEndpoint = settings.normalizedEndpointUrl().ifBlank {
            FamilySyncSettings.DEFAULT_ENDPOINT_URL
        }
        val bindingChanged =
            previous.normalizedEndpointUrl() != resolvedEndpoint ||
                previous.normalizedFamilyCode() != resolvedCode

        val editor = prefs.edit()
            .putString(KEY_ENDPOINT_URL, resolvedEndpoint)
            .putString(KEY_FAMILY_CODE, resolvedCode)
            .putString(KEY_SYNC_SECRET, settings.normalizedSecret())

        if (bindingChanged) {
            editor.remove("reset_in_flight")
            pendingDates().forEach { editor.remove(KEY_PENDING_PREFIX + it) }
            editor.remove(KEY_PENDING_DATES)
            editor
                .putInt(KEY_SYNCED_VERSION, 0)
                .putBoolean(KEY_LOCAL_DIRTY, false)
                .putLong(KEY_LAST_SYNC_AT, 0L)
                .putString(KEY_LAST_SYNCED_CONFIG_MD5, "")
                .putString(KEY_LAST_SYNCED_STATE_MD5, "")
                .putString(KEY_LAST_ERROR, "")
                .putString(KEY_LAST_MESSAGE, "")
        }
        editor.apply()
    }

    override fun getSyncedConfigVersion(): Int = prefs.getInt(KEY_SYNCED_VERSION, 0)

    override fun setSyncedConfigVersion(version: Int) {
        prefs.edit().putInt(KEY_SYNCED_VERSION, version).apply()
    }

    override fun isLocalConfigDirty(): Boolean = prefs.getBoolean(KEY_LOCAL_DIRTY, false)

    override fun setLocalConfigDirty(dirty: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_DIRTY, dirty).apply()
    }

    override fun getLastSyncAt(): Long = prefs.getLong(KEY_LAST_SYNC_AT, 0L)

    override fun setLastSyncAt(timestamp: Long) {
        prefs.edit().putLong(KEY_LAST_SYNC_AT, timestamp).apply()
    }

    override fun getFamilyName(): String =
        prefs.getString(KEY_FAMILY_NAME, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: FamilySyncMd5.DEFAULT_FAMILY_NAME

    override fun setFamilyName(name: String) {
        val resolved = name.trim().ifEmpty { FamilySyncMd5.DEFAULT_FAMILY_NAME }
        prefs.edit().putString(KEY_FAMILY_NAME, resolved).apply()
    }

    override fun isFamilyNameDirty(): Boolean = prefs.getBoolean(KEY_FAMILY_NAME_DIRTY, false)

    override fun setFamilyNameDirty(dirty: Boolean) {
        prefs.edit().putBoolean(KEY_FAMILY_NAME_DIRTY, dirty).apply()
    }

    override fun getLastSyncedConfigMd5(): String =
        prefs.getString(KEY_LAST_SYNCED_CONFIG_MD5, "") ?: ""

    override fun setLastSyncedConfigMd5(md5: String) {
        prefs.edit().putString(KEY_LAST_SYNCED_CONFIG_MD5, md5).apply()
    }

    override fun getLastSyncedStateMd5(): String =
        prefs.getString(KEY_LAST_SYNCED_STATE_MD5, "") ?: ""

    override fun setLastSyncedStateMd5(md5: String) {
        prefs.edit().putString(KEY_LAST_SYNCED_STATE_MD5, md5).apply()
    }

    override fun getLastSyncMessage(): String = prefs.getString(KEY_LAST_MESSAGE, "") ?: ""

    override fun setLastSyncMessage(message: String) {
        prefs.edit().putString(KEY_LAST_MESSAGE, message).apply()
    }

    override fun getLastSyncError(): String = prefs.getString(KEY_LAST_ERROR, "") ?: ""

    override fun setLastSyncError(error: String) {
        prefs.edit().putString(KEY_LAST_ERROR, error).apply()
    }

    fun readStatusSnapshot(phase: SyncPhase = SyncPhase.IDLE): FamilySyncStatus {
        val lastError = getLastSyncError()
        val resolvedPhase = if (phase == SyncPhase.IDLE && lastError.isNotBlank()) {
            SyncPhase.ERROR
        } else if (phase == SyncPhase.IDLE && getLastSyncAt() > 0L) {
            SyncPhase.SUCCESS
        } else {
            phase
        }
        return FamilySyncStatus(
            phase = resolvedPhase,
            lastSyncAt = getLastSyncAt(),
            syncedConfigVersion = getSyncedConfigVersion(),
            familyName = getFamilyName(),
            configMd5 = getLastSyncedConfigMd5(),
            message = if (resolvedPhase == SyncPhase.ERROR) lastError else getLastSyncMessage()
        )
    }

    companion object {
        internal const val PREFS_NAME = "yongyaotixing_cloud_sync"
        internal const val RECORD_VERSION = "record_version"
        private const val KEY_PENDING_PREFIX = "pending_day_"
        private const val KEY_PENDING_DATES = "pending_dates"
        private const val KEY_ENDPOINT_URL = "endpoint_url"
        private const val KEY_FAMILY_CODE = "family_code"
        private const val KEY_SYNC_SECRET = "sync_secret"
        private const val KEY_SYNCED_VERSION = "synced_config_version"
        private const val KEY_LOCAL_DIRTY = "local_config_dirty"
        private const val KEY_LAST_SYNC_AT = "last_sync_at"
        private const val KEY_FAMILY_NAME = "family_name"
        private const val KEY_FAMILY_NAME_DIRTY = "family_name_dirty"
        private const val KEY_LAST_SYNCED_CONFIG_MD5 = "last_synced_config_md5"
        private const val KEY_LAST_SYNCED_STATE_MD5 = "last_synced_state_md5"
        private const val KEY_LAST_MESSAGE = "last_sync_message"
        private const val KEY_LAST_ERROR = "last_sync_error"
    }
}
