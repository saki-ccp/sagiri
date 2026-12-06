package me.atri.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import me.atri.data.api.request.OpenAiChatRequest
import me.atri.data.api.response.OpenAiChatResponse
import me.atri.data.api.response.OpenAiModelListResponse
import me.atri.data.datastore.PreferencesStore
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume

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
        val connection = preferencesStore.modelConnection.first()
        connection.apiKeyIssue?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val apiKey = connection.apiKey
        val resolvedModel = model?.trim().takeUnless { it.isNullOrBlank() }
            ?: connection.modelName.trim().ifBlank { DEFAULT_MODEL }
        val endpoint = buildOpenAiEndpoint(connection.baseUrl, "chat/completions")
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

        execute(requestBuilder.build()) { raw ->
            val parsed = json.decodeFromString(OpenAiChatResponse.serializer(), raw)
            val content = parsed.choices.firstOrNull()?.message?.content?.trim().orEmpty()
            if (content.isBlank()) {
                val err = parsed.error?.message?.takeIf { it.isNotBlank() }
                throw IllegalStateException(err ?: "模型返回为空")
            }
            content
        }
    }

    suspend fun fetchModels(): Result<List<String>> = withContext(Dispatchers.IO) {
        val connection = preferencesStore.modelConnection.first()
        connection.apiKeyIssue?.let { return@withContext Result.failure(IllegalStateException(it)) }
        val apiKey = connection.apiKey
        val endpoint = buildOpenAiEndpoint(connection.baseUrl, "models")
            ?: return@withContext Result.failure(IllegalStateException("Base URL 无效"))

        val requestBuilder = Request.Builder()
            .url(endpoint)
            .get()
            .addHeader("Content-Type", "application/json")

        if (apiKey.isNotBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        execute(requestBuilder.build()) { raw ->
            val parsed = json.decodeFromString(OpenAiModelListResponse.serializer(), raw)
            parsed.data.map { it.id }.distinct()
        }
    }

    private suspend fun <T> execute(request: Request, parse: (String) -> T): Result<T> =
        suspendCancellableCoroutine { continuation ->
            val call = httpClient.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resume(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            val raw = it.body?.string().orEmpty()
                            if (!it.isSuccessful) {
                                val hint = parseError(raw) ?: "请求失败: ${it.code}"
                                throw IllegalStateException(hint)
                            }
                            parse(raw)
                        }
                    }
                    continuation.resume(result)
                }
            })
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

internal fun buildOpenAiEndpoint(baseUrl: String, endpoint: String): String? {
    val url = baseUrl.trim().toHttpUrlOrNull() ?: return null
    val path = url.encodedPath.trimEnd('/')
    val prefix = when {
        path.endsWith("/chat/completions") -> path.removeSuffix("/chat/completions")
        path.endsWith("/models") -> path.removeSuffix("/models")
        path.endsWith("/v1") -> path
        else -> "$path/v1"
    }
    return url.newBuilder().encodedPath("$prefix/$endpoint").fragment(null).build().toString()
}
