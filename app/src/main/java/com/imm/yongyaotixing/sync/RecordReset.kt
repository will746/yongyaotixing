package com.imm.yongyaotixing.sync

import com.google.gson.Gson

/** 绑定查询不上传药单、打卡或触发方案下发。 */
internal class RecordReset(
    private val prefs: FamilySyncStateStore,
    private val transport: FamilySyncTransport
) {
    private val gson = Gson()

    fun binding(): RecordControl = request("getBindingStatus").recordControl ?: error("暂时无法查询")

    fun resetUnbound(version: String): String = request("resetAppRecords", version).recordVersion
        ?.takeIf { it.matches(Regex("[a-f0-9]{32}")) && it != prefs.recordVersion() }
        ?: error("重置失败")

    private fun request(action: String, expectedVersion: String? = null): AppSyncResponse = synchronized(FamilySyncEngine.syncLock) {
        val settings = prefs.getSettings()
        val family = settings.normalizedFamilyCode()
        val version = prefs.recordVersion()
        check(expectedVersion == null || version == expectedVersion) { "记录已更新" }
        val body = gson.toJson(mapOf(
            "action" to action, "familyCode" to family,
            "recordVersion" to version, "recordKey" to prefs.recordKey()
        ))
        val raw = transport.postJson(settings.normalizedEndpointUrl(), body, settings.normalizedSecret())
            .getOrElse { error("请检查网络后重试") }
        val result = gson.fromJson(raw, AppSyncResponse::class.java)
        check(result.ok) { result.message ?: "请稍后重试" }
        check(result.familyCode == family && settings == prefs.getSettings() &&
            version == prefs.recordVersion()) { "家庭状态已变化" }
        result
    }
}
