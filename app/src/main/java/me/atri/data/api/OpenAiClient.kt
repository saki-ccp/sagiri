package me.atri.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import me.atri.data.api.request.OpenAiChatRequest
import me.atri.data.api.response.OpenAiChatResponse
import me.atri.data.api.response.OpenAiModelListResponse
import me.atri.data.datastore.PreferencesStore
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class OpenAiClient(
    private val preferencesStore: PreferencesStore,
    private val httpClient: OkHttpClient,
    private val json: Json
) {
    suspend fun chat(
        messages: List<OpenAiChatRequest.Message>,
        temperature: Double? = 0.7,
        model: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = preferencesStore.apiUrl.first().trim()
        val apiKey = preferencesStore.apiKey.first().trim()
        val resolvedModel = model?.trim().takeUnless { it.isNullOrBlank() }
            ?: preferencesStore.modelName.first().trim().ifBlank { DEFAULT_MODEL }
        val endpoint = buildChatEndpoint(baseUrl)
            ?: return@withContext Result.failure(IllegalStateException("Base URL 无效"))

        val payload = OpenAiChatRequest(
            model = resolvedModel,
            messages = messages,
            temperature = temperature,
            stream = false
        )
        val body = json.encodeToString(payload)
            .toRequestBody("application/json".toMediaType())

        val requestBuilder = Request.Builder()
            .url(endpoint)
            .post(body)
            .addHeader("Content-Type", "application/json")

        if (apiKey.isNotBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        return@withContext runCatching {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val hint = parseError(raw) ?: "请求失败: ${response.code}"
                    throw IllegalStateException(hint)
                }
                val parsed = json.decodeFromString(OpenAiChatResponse.serializer(), raw)
                val content = parsed.choices.firstOrNull()?.message?.content?.trim().orEmpty()
                if (content.isBlank()) {
                    val err = parsed.error?.message?.takeIf { it.isNotBlank() }
                    throw IllegalStateException(err ?: "模型返回为空")
                }
                content
            }
        }
    }

    private fun buildChatEndpoint(baseUrl: String): String? {
        val trimmed = baseUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        val normalized = when {
            trimmed.endsWith("/v1/chat/completions") -> trimmed
            trimmed.endsWith("/chat/completions") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/chat/completions"
            else -> "$trimmed/v1/chat/completions"
        }
        return normalized.toHttpUrlOrNull()?.toString()
    }

    suspend fun fetchModels(): Result<List<String>> = withContext(Dispatchers.IO) {
        val baseUrl = preferencesStore.apiUrl.first().trim()
        val apiKey = preferencesStore.apiKey.first().trim()
        val endpoint = buildModelsEndpoint(baseUrl)
            ?: return@withContext Result.failure(IllegalStateException("Base URL 无效"))

        val requestBuilder = Request.Builder()
            .url(endpoint)
            .get()
            .addHeader("Content-Type", "application/json")

        if (apiKey.isNotBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        return@withContext runCatching {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val hint = parseError(raw) ?: "请求失败: ${response.code}"
                    throw IllegalStateException(hint)
                }
                val parsed = json.decodeFromString(OpenAiModelListResponse.serializer(), raw)
                parsed.data.map { it.id }.distinct()
            }
        }
    }

    private fun buildModelsEndpoint(baseUrl: String): String? {
        val trimmed = baseUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        val normalized = when {
            trimmed.endsWith("/v1/models") -> trimmed
            trimmed.endsWith("/models") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/models"
            else -> "$trimmed/v1/models"
        }
        return normalized.toHttpUrlOrNull()?.toString()
    }

    private fun parseError(raw: String): String? {
        if (raw.isBlank()) return null
        return runCatching {
            val parsed = json.decodeFromString(OpenAiChatResponse.serializer(), raw)
            parsed.error?.message
        }.getOrNull()
    }

    companion object {
        const val DEFAULT_MODEL = "gpt-4o-mini"
    }
}
