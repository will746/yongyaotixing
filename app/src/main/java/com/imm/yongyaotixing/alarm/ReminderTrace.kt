package com.imm.yongyaotixing.alarm

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 只保留最近 48 条本机排程与投递事件，不写药名、剂量或服用记录。 */
internal object ReminderTrace {
    private val format = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
    private fun time(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(format)
    private fun prefs(context: Context) = context.getSharedPreferences("reminder_trace", Context.MODE_PRIVATE)

    @Synchronized
    fun scheduled(context: Context, id: Int, trigger: Long, method: String) {
        val key = "next_$id"
        val entry = "$method ${time(trigger)}"
        val store = prefs(context)
        if (store.getString(key, null) == entry) return
        store.edit().putString(key, entry).apply()
        record(context, "scheduled #$id $entry")
    }

    @Synchronized
    fun received(context: Context, id: Int, source: String) {
        prefs(context).edit().remove("next_$id").apply()
        record(context, "received $source #$id")
    }

    @Synchronized
    fun cancelled(context: Context, id: Int) {
        prefs(context).edit().remove("next_$id").apply()
        record(context, "cancelled #$id")
    }

    @Synchronized
    fun record(context: Context, event: String) {
        val store = prefs(context)
        val index = store.getInt("cursor", 0)
        store.edit().putString("event_$index", "${time(System.currentTimeMillis())} $event")
            .putInt("cursor", (index + 1) % 48).apply()
    }
}
