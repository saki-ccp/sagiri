package me.atri.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "saki_prefs")

class PreferencesStore(private val dataStore: DataStore<Preferences>) {

    companion object {
        private val IS_FIRST_LAUNCH = booleanPreferencesKey("is_first_launch")
        private val API_URL = stringPreferencesKey("api_url")
        private val API_KEY = stringPreferencesKey("api_key")
        private val MODEL_NAME = stringPreferencesKey("model_name")
        private val USER_NAME = stringPreferencesKey("user_name")
        private val BACKGROUND_PATH = stringPreferencesKey("background_path")
        private val BACKGROUND_OPACITY = floatPreferencesKey("background_opacity")
        private val AVATAR_PATH = stringPreferencesKey("avatar_path")
        private val LAST_CHAT_DATE = stringPreferencesKey("last_chat_date")
    }

    val isFirstLaunch: Flow<Boolean> = dataStore.data.map { it[IS_FIRST_LAUNCH] ?: true }
    val apiUrl: Flow<String> = dataStore.data.map { it[API_URL] ?: "https://api.openai.com/v1" }
    val apiKey: Flow<String> = dataStore.data.map { it[API_KEY] ?: "" }
    val modelName: Flow<String> = dataStore.data.map { it[MODEL_NAME] ?: "gpt-4o-mini" }
    val userName: Flow<String> = dataStore.data.map { it[USER_NAME] ?: "夏生" }
    val backgroundPath: Flow<String> = dataStore.data.map { it[BACKGROUND_PATH] ?: "" }
    val backgroundOpacity: Flow<Float> = dataStore.data.map { it[BACKGROUND_OPACITY] ?: 0.8f }
    val avatarPath: Flow<String> = dataStore.data.map { it[AVATAR_PATH] ?: "" }
    val lastConversationDate: Flow<String> = dataStore.data.map { it[LAST_CHAT_DATE] ?: "" }

    suspend fun setFirstLaunch(isFirst: Boolean) {
        dataStore.edit { it[IS_FIRST_LAUNCH] = isFirst }
    }

    suspend fun setApiUrl(url: String) {
        dataStore.edit { it[API_URL] = url.trim() }
    }

    suspend fun setApiKey(key: String) {
        dataStore.edit { it[API_KEY] = key.trim() }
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

    suspend fun setLastConversationDate(date: String) {
        dataStore.edit { it[LAST_CHAT_DATE] = date }
    }

    suspend fun clearLocalFlags() {
        dataStore.edit {
            it[IS_FIRST_LAUNCH] = true
            it.remove(LAST_CHAT_DATE)
        }
    }
}
