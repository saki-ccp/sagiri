package me.atri

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import me.atri.data.UserDataManager
import me.atri.data.api.OpenAiClient
import me.atri.data.datastore.PreferencesStore
import me.atri.data.db.AtriDatabase
import me.atri.ui.settings.SettingsScreen
import me.atri.ui.settings.SettingsViewModel
import me.atri.ui.theme.AtriTheme
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SettingsRegressionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun lateSettingsLoadWithoutOverwritingAnotherFieldsDraft() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AtriDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(context.cacheDir, "settings-${UUID.randomUUID()}.preferences_pb")
        val preferences = PreferencesStore(PreferenceDataStoreFactory.create(scope = scope) { file })
        val viewModels = ViewModelStore()
        lateinit var viewModel: SettingsViewModel
        instrumentation.runOnMainSync {
            viewModel = SettingsViewModel(
                preferences, UserDataManager(database), OpenAiClient(preferences, OkHttpClient(), Json)
            )
            viewModels.put("settings", viewModel)
        }
        try {
            compose.setContent { AtriTheme { SettingsScreen({}, viewModel) } }
            compose.waitForIdle()
            runBlocking { preferences.setApiUrl("https://loaded.invalid/v1") }
            compose.waitUntil(5000) { viewModel.uiState.value.apiUrl == "https://loaded.invalid/v1" }
            val field = compose.onNodeWithText("Base URL").performScrollTo()
            field.assertTextContains("https://loaded.invalid/v1")
            field.performTextReplacement("https://edited.invalid/v1")
            runBlocking { preferences.setModelName("late-model") }
            compose.waitUntil(5000) { viewModel.uiState.value.modelName == "late-model" }
            field.assertTextContains("https://edited.invalid/v1")
        } finally {
            instrumentation.runOnMainSync { viewModels.clear() }
            scope.cancel()
            database.close()
            file.delete()
        }
    }
}
