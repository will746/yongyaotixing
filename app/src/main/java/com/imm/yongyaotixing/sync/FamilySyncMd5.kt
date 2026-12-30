package com.imm.yongyaotixing.sync

import com.google.gson.Gson
import com.imm.yongyaotixing.data.model.BackupMedication
import com.imm.yongyaotixing.data.model.BackupSlot
import java.security.MessageDigest
import java.security.SecureRandom

object FamilySyncMd5 {
    const val DEFAULT_FAMILY_NAME = "家庭用药"
    private const val FAMILY_CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val FAMILY_CODE_LEN = 8
    private val secureRandom = SecureRandom()

    fun generateDefaultFamilyCode(): String {
        val sb = StringBuilder(FAMILY_CODE_LEN)
        repeat(FAMILY_CODE_LEN) {
            sb.append(FAMILY_CODE_CHARS[secureRandom.nextInt(FAMILY_CODE_CHARS.length)])
        }
        return sb.toString()
    }

    fun md5Hex(content: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(content.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    fun computeConfigMd5(
        gson: Gson,
        slots: List<BackupSlot>,
        medications: List<BackupMedication>
    ): String {
        val canonicalSlots = slots.sortedWith(compareBy<BackupSlot>({ it.hour * 60 + it.minute }, { it.code }))
        val canonicalMeds = medications.sortedWith(compareBy<BackupMedication>({ it.sortOrder }, { it.id }))
        val payload = buildString {
            append("slots=")
            append(gson.toJson(canonicalSlots))
            append("|meds=")
            append(gson.toJson(canonicalMeds))
        }
        return md5Hex(payload)
    }

    fun computeStateMd5(
        configMd5: String,
        familyName: String,
        todayIso: String,
        todayDoses: Map<String, Pair<Set<String>, Set<String>>>,
        logs: List<ReminderLogEntry>,
        todayPausedIds: List<String> = emptyList()
    ): String {
        val payload = buildString {
            append("cfg=").append(configMd5)
            append("|name=").append(familyName.trim().ifBlank { DEFAULT_FAMILY_NAME })
            append("|day=").append(todayIso)
            if (todayPausedIds.isNotEmpty()) append("|paused=").append(todayPausedIds.sorted().joinToString(","))
            append("|doses=")
            for ((slotCode, pair) in todayDoses.entries.sortedBy { it.key }) {
                append(slotCode).append(':')
                append(pair.first.sorted().joinToString(","))
                append('/')
                append(pair.second.sorted().joinToString(","))
                append(';')
            }
            append("|logs=")
            for (log in logs.sortedByDescending { it.timestamp }.take(FamilySyncEngine.MAX_UPLOAD_LOGS)) {
                append(log.id).append('@').append(log.timestamp).append('#').append(log.totalCount).append(';')
            }
        }
        return md5Hex(payload)
    }

    private val HEX_CHARS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    )
}
