package me.atri.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "saki_prefs")

internal class ModelConnection(
    val baseUrl: String,
    val modelName: String,
    val apiKey: String = "",
    val apiKeyIssue: String? = null
)

class PreferencesStore(private val dataStore: DataStore<Preferences>) {

    companion object {
        private val API_URL = stringPreferencesKey("api_url")
        private val LEGACY_API_KEY = stringPreferencesKey("api_key")
        private val ENCRYPTED_API_KEY = stringPreferencesKey("api_key_ciphertext")
        private val API_KEY_ORIGIN = stringPreferencesKey("api_key_origin")
        private val MODEL_NAME = stringPreferencesKey("model_name")
        private val USER_NAME = stringPreferencesKey("user_name")
        private val BACKGROUND_PATH = stringPreferencesKey("background_path")
        private val BACKGROUND_OPACITY = floatPreferencesKey("background_opacity")
        private val AVATAR_PATH = stringPreferencesKey("avatar_path")
        private const val DEFAULT_API_URL = "https://api.openai.com/v1"
        private const val KEY_UNAVAILABLE = "无法读取 API Key，请重新保存密钥。"
    }

    internal val modelConnection: Flow<ModelConnection> = dataStore.data
        .distinctUntilChangedBy {
            listOf(it[API_URL], it[MODEL_NAME], it[LEGACY_API_KEY], it[ENCRYPTED_API_KEY], it[API_KEY_ORIGIN])
        }
        .map { stored ->
            try {
                val settings = if (stored[LEGACY_API_KEY] != null) {
                    dataStore.edit { migrateApiKey(it) }
                } else {
                    stored
                }
                settings.readModelConnection()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                ModelConnection(stored.baseUrl, stored.model, apiKeyIssue = KEY_UNAVAILABLE)
            }
        }
        .flowOn(Dispatchers.IO)

    val userName: Flow<String> = dataStore.data.map { it[USER_NAME] ?: "夏生" }
    val backgroundPath: Flow<String> = dataStore.data.map { it[BACKGROUND_PATH] ?: "" }
    val backgroundOpacity: Flow<Float> = dataStore.data.map { it[BACKGROUND_OPACITY] ?: 0.8f }
    val avatarPath: Flow<String> = dataStore.data.map { it[AVATAR_PATH] ?: "" }

    suspend fun setApiUrl(url: String) {
        dataStore.edit {
            migrateApiKey(it)
            it[API_URL] = url.trim()
        }
    }

    suspend fun setApiKey(key: String) {
        dataStore.edit {
            saveApiKey(it, key.trim())
            it.remove(LEGACY_API_KEY)
        }
    }

    private fun migrateApiKey(settings: MutablePreferences) {
        val legacy = settings[LEGACY_API_KEY] ?: return
        if (settings[ENCRYPTED_API_KEY] == null) saveApiKey(settings, legacy.trim())
        settings.remove(LEGACY_API_KEY)
    }

    private fun saveApiKey(settings: MutablePreferences, key: String) {
        if (key.isEmpty()) {
            settings.remove(ENCRYPTED_API_KEY)
            settings.remove(API_KEY_ORIGIN)
        } else {
            val origin = connectionOrigin(settings.baseUrl)
            settings[ENCRYPTED_API_KEY] = ApiKeyCipher.encrypt(key, origin)
            settings[API_KEY_ORIGIN] = origin
        }
    }

    private fun Preferences.readModelConnection(): ModelConnection {
        val encrypted = this[ENCRYPTED_API_KEY] ?: return ModelConnection(baseUrl, model)
        val origin = connectionOrigin(baseUrl)
        if (origin != this[API_KEY_ORIGIN]) {
            return ModelConnection(baseUrl, model, apiKeyIssue = "接口地址已更换，请为新地址保存 API Key，或清除原密钥。")
        }
        val key = ApiKeyCipher.decrypt(encrypted, origin)
        require(key.all { it in '!'..'~' })
        return ModelConnection(baseUrl, model, apiKey = key)
    }

    private val Preferences.baseUrl: String get() = this[API_URL] ?: DEFAULT_API_URL
    private val Preferences.model: String get() = this[MODEL_NAME] ?: "gpt-4o-mini"

    private fun connectionOrigin(baseUrl: String): String {
        val url = baseUrl.toHttpUrlOrNull() ?: return ""
        return "${url.scheme}://${url.host}:${url.port}"
    }

    suspend fun setModelName(model: String) {
        dataStore.edit { it[MODEL_NAME] = model.trim() }
    }

    suspend fun setUserName(name: String) {
        dataStore.edit { it[USER_NAME] = name.trim() }
    }

    suspend fun setBackgroundPath(path: String) {
        dataStore.edit { it[BACKGROUND_PATH] = path.trim() }
    }

    suspend fun clearBackgroundPath() {
        dataStore.edit { it.remove(BACKGROUND_PATH) }
    }

    suspend fun setBackgroundOpacity(opacity: Float) {
        dataStore.edit { it[BACKGROUND_OPACITY] = opacity.coerceIn(0.0f, 1.0f) }
    }

    suspend fun setAvatarPath(path: String) {
        dataStore.edit { it[AVATAR_PATH] = path.trim() }
    }

    suspend fun clearAvatarPath() {
        dataStore.edit { it.remove(AVATAR_PATH) }
    }

}
