package com.notipass.droid.engine

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class TelegramResult(
    val isSuccess: Boolean,
    val errorMessage: String? = null,
    val isDuplicateSuppressed: Boolean = false
)

object TelegramDispatcher {

    private const val TAG = "TelegramDispatcher"

    // Deduplication cache: suppress identical Telegram messages to the same chat within 10 minutes (600,000ms)
    private val recentTelegramCache = object : LinkedHashMap<String, Long>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
            return size > 300
        }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun send(
        botToken: String,
        chatId: String,
        text: String
    ): TelegramResult = withContext(Dispatchers.IO) {
        val cleanToken = botToken.trim()
        val cleanChatId = chatId.trim()
        val trimmedText = text.trim()

        if (cleanToken.isBlank()) {
            return@withContext TelegramResult(false, "텔레그램 봇 토큰이 비어있습니다.")
        }
        if (cleanChatId.isBlank()) {
            return@withContext TelegramResult(false, "텔레그램 Chat ID가 비어있습니다.")
        }
        if (trimmedText.isBlank()) {
            return@withContext TelegramResult(false, "발송할 메시지 내용이 비어있습니다.")
        }

        // Deduplication check: suppress identical message within 10 minutes
        val dedupeKey = "$cleanChatId|$trimmedText"
        val isDuplicate = synchronized(recentTelegramCache) {
            val now = System.currentTimeMillis()
            val lastSent = recentTelegramCache[dedupeKey] ?: 0L
            if (now - lastSent < 600_000L) {
                true
            } else {
                recentTelegramCache[dedupeKey] = now
                false
            }
        }
        if (isDuplicate) {
            Log.w(TAG, "Suppressed duplicate Telegram message within 10m to $cleanChatId: ${trimmedText.take(30)}...")
            return@withContext TelegramResult(isSuccess = true, isDuplicateSuppressed = true)
        }

        // Telegram message character limit is 4096. Chunk if necessary.
        val chunks = chunkMessage(trimmedText, 4000)
        var lastError: String? = null

        for ((index, chunk) in chunks.withIndex()) {
            val res = sendSingleChunk(cleanToken, cleanChatId, chunk)
            if (!res.isSuccess) {
                lastError = res.errorMessage
            }
            if (chunks.size > 1 && index < chunks.size - 1) {
                delay(200)
            }
        }

        if (lastError != null) {
            TelegramResult(false, lastError)
        } else {
            Log.i(TAG, "Telegram message successfully dispatched to $cleanChatId (${chunks.size} chunks)")
            TelegramResult(true)
        }
    }

    private fun sendSingleChunk(
        botToken: String,
        chatId: String,
        chunk: String
    ): TelegramResult {
        return try {
            val url = "https://api.telegram.org/bot$botToken/sendMessage"
            val formBody = FormBody.Builder()
                .add("chat_id", chatId)
                .add("text", chunk)
                .build()

            val request = Request.Builder()
                .url(url)
                .post(formBody)
                .build()

            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    val errMsg = parseTelegramError(bodyStr, response.code)
                    Log.e(TAG, "Telegram API error: HTTP ${response.code} - $bodyStr")
                    return TelegramResult(false, errMsg)
                }

                val json = JSONObject(bodyStr)
                if (json.optBoolean("ok", false)) {
                    TelegramResult(true)
                } else {
                    val desc = json.optString("description", "알 수 없는 텔레그램 오류")
                    TelegramResult(false, desc)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception sending Telegram message", e)
            TelegramResult(false, "${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun parseTelegramError(body: String, code: Int): String {
        return try {
            val json = JSONObject(body)
            val desc = json.optString("description", "")
            if (desc.isNotBlank()) "텔레그램 오류 ($code): $desc" else "텔레그램 HTTP $code 오류"
        } catch (_: Exception) {
            "텔레그램 HTTP $code 오류: ${body.take(100)}"
        }
    }

    private fun chunkMessage(text: String, maxLength: Int): List<String> {
        if (text.length <= maxLength) return listOf(text)
        val chunks = mutableListOf<String>()
        var remaining = text
        while (remaining.isNotEmpty()) {
            if (remaining.length <= maxLength) {
                chunks.add(remaining)
                break
            }
            var splitIndex = remaining.lastIndexOf('\n', maxLength)
            if (splitIndex < maxLength / 2) {
                splitIndex = maxLength
            }
            chunks.add(remaining.substring(0, splitIndex).trim())
            remaining = remaining.substring(splitIndex).trim()
        }
        return chunks
    }

    suspend fun testConnection(botToken: String, chatId: String): TelegramResult {
        return send(
            botToken = botToken,
            chatId = chatId,
            text = "🚀 [NotiPassDroid] 텔레그램 봇 연동 테스트 성공!\n앞으로 카카오톡/앱 알림 요약과 중요 알림이 이 채널로 실시간 전송됩니다."
        )
    }
}
