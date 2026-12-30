package com.imm.yongyaotixing.sync

import com.imm.yongyaotixing.BuildConfig
import com.imm.yongyaotixing.data.model.BackupLog
import com.imm.yongyaotixing.data.model.BackupMedication
import com.imm.yongyaotixing.data.model.BackupSlot

data class FamilySyncSettings(
    val endpointUrl: String = DEFAULT_ENDPOINT_URL,
    val familyCode: String = "",
    val syncSecret: String = ""
) {
    companion object {
        val DEFAULT_ENDPOINT_URL: String = BuildConfig.FAMILY_SYNC_ENDPOINT
    }

    fun normalizedEndpointUrl(): String = endpointUrl.trim()

    fun normalizedFamilyCode(): String =
        familyCode.trim().uppercase().replace(" ", "").replace("-", "")

    fun normalizedSecret(): String = syncSecret.trim()

    fun hasEndpoint(): Boolean {
        val url = normalizedEndpointUrl()
        return url.startsWith("https://") || url.startsWith("http://")
    }

    fun isConfigured(): Boolean = hasEndpoint() && normalizedFamilyCode().length >= 4
}

enum class SyncPhase {
    IDLE,
    SUCCESS,
    ERROR
}

data class FamilySyncStatus(
    val phase: SyncPhase = SyncPhase.IDLE,
    val lastSyncAt: Long = 0L,
    val syncedConfigVersion: Int = 0,
    val familyName: String = FamilySyncMd5.DEFAULT_FAMILY_NAME,
    val configMd5: String = "",
    val message: String = "",
    val busy: Boolean = false
)

data class RemoteDoseProgress(
    val taken: List<String> = emptyList(),
    val skipped: List<String> = emptyList(),
    val updatedAt: Long = 0L
)

/** 仅用于补传断网日的记录，不能作为当下的配置下发或覆盖今天的方案。 */
data class PendingDoseDay(
    val todayIso: String,
    val slotConfigs: List<BackupSlot>,
    val medications: List<BackupMedication>,
    val todayDoses: Map<String, RemoteDoseProgress>,
    val todayPausedIds: List<String>,
    val reminderLogs: List<BackupLog>
)

data class RecordControl(val bound: Boolean)

data class AppSyncRequest(
    val action: String = "appSync",
    val familyCode: String,
    val familyName: String = FamilySyncMd5.DEFAULT_FAMILY_NAME,
    val familyNameUpdated: Boolean = false,
    val localConfigVersion: Int,
    val localConfigDirty: Boolean,
    val configMd5: String = "",
    val slotConfigs: List<BackupSlot>,
    val medications: List<BackupMedication>,
    val reminderLogs: List<BackupLog>,
    val todayIso: String,
    val todayDoses: Map<String, RemoteDoseProgress>,
    val todayPausedIds: List<String> = emptyList(),
    val deviceName: String,
    val previousDays: List<PendingDoseDay> = emptyList(),
    val recordVersion: String = "",
    val recordKey: String? = null
)

data class AppSyncResponse(
    val ok: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val familyCode: String? = null,
    val recordVersion: String? = null,
    val receivedDays: List<String>? = null,
    val recordControl: RecordControl? = null,
    val configAction: String? = null,
    val configVersion: Int = 0,
    val configMd5: String? = null,
    val familyName: String? = null,
    val slotConfigs: List<BackupSlot>? = null,
    val medications: List<BackupMedication>? = null,
    val serverTime: Long = 0L
) {
    companion object {
        const val ACTION_ACCEPTED_LOCAL = "ACCEPTED_LOCAL"
        const val ACTION_APPLY_REMOTE = "APPLY_REMOTE"
        const val ACTION_UP_TO_DATE = "UP_TO_DATE"
    }
}

data class FamilySyncOutcome(
    val success: Boolean,
    val remoteConfigApplied: Boolean = false,
    val configVersion: Int = 0,
    val message: String = "",
    val recordControl: RecordControl? = null,
    val resetVersion: String? = null
)

data class CreatePairCodeRequest(
    val action: String = "createPairCode",
    val familyCode: String = "",
    val familyName: String = FamilySyncMd5.DEFAULT_FAMILY_NAME,
    val slotConfigs: List<BackupSlot> = emptyList(),
    val medications: List<BackupMedication> = emptyList(),
    val reminderLogs: List<BackupLog> = emptyList(),
    val todayIso: String = "",
    val todayDoses: Map<String, RemoteDoseProgress> = emptyMap(),
    val todayPausedIds: List<String> = emptyList(),
    val deviceName: String = "Android",
    val recordVersion: String = ""
)

data class CreatePairCodeResponse(
    val ok: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val familyCode: String? = null,
    val familyName: String? = null,
    val pairCode: String? = null,
    val expiresAt: Long = 0L,
    val ttlSeconds: Int = 300,
    val configVersion: Int = 0,
    val configMd5: String? = null,
    val serverTime: Long = 0L
)

data class ActivePairCode(
    val pairCode: String,
    val familyCode: String,
    val expiresAt: Long,
    val ttlSeconds: Int = 300,
    val serverOffsetMs: Long = 0L
) {
    fun remainingMillis(now: Long): Long =
        (expiresAt - (now + serverOffsetMs)).coerceIn(0L, ttlSeconds * 1000L)

    fun remainingSeconds(now: Long): Long = (remainingMillis(now) + 999L) / 1000L

    fun formattedPairCode(): String =
        if (pairCode.length == 6) "${pairCode.substring(0, 3)} ${pairCode.substring(3)}" else pairCode
}

data class PairCodeOutcome(
    val success: Boolean,
    val activePairCode: ActivePairCode? = null,
    val needsSync: Boolean = false,
    val message: String = ""
)
