package com.imm.yongyaotixing.sync

import com.google.gson.JsonParser
import java.net.HttpURLConnection
import java.net.URL

interface FamilySyncTransport {
    fun postJson(url: String, jsonBody: String, syncSecret: String): Result<String>
}

class HttpFamilySyncTransport(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000
) : FamilySyncTransport {
    override fun postJson(url: String, jsonBody: String, syncSecret: String): Result<String> = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            doInput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            if (syncSecret.isNotBlank()) {
                setRequestProperty("X-Sync-Secret", syncSecret)
            }
        }
        try {
            val payload = jsonBody.toByteArray(Charsets.UTF_8)
            conn.setFixedLengthStreamingMode(payload.size)
            conn.outputStream.use { out ->
                out.write(payload)
                out.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val rejected = code == 400 && runCatching {
                    JsonParser.parseString(body).asJsonObject.get("ok")?.asBoolean == false
                }.getOrDefault(false)
                if (!rejected) throw IllegalStateException("HTTP $code")
            }
            body
        } finally {
            conn.disconnect()
        }
    }
}
