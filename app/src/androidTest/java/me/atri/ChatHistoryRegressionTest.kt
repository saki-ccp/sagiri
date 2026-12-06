package me.atri

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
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
import me.atri.data.db.entity.MessageEntity
import me.atri.data.repository.ChatRepository
import me.atri.data.repository.DiaryRepository
import me.atri.data.repository.MemoRepository
import me.atri.data.repository.TodoRepository
import me.atri.ui.chat.ChatScreen
import me.atri.ui.chat.ChatViewModel
import me.atri.ui.theme.AtriTheme
import me.atri.utils.TimeUtils
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ChatHistoryRegressionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun prependingOlderMessagesKeepsTheVisibleMessageAndCanOpenAnUnloadedDay() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AtriDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(context.cacheDir, "history-${UUID.randomUUID()}.preferences_pb")
        val preferences = PreferencesStore(PreferenceDataStoreFactory.create(scope = scope) { file })
        val client = OkHttpClient.Builder().addInterceptor { throw IOException("No real model in this test") }.build()
        val model = OpenAiClient(preferences, client, Json)
        val firstDay = LocalDate.of(2026, 1, 1)
        val nextDay = firstDay.plusDays(1)
        val viewModels = ViewModelStore()
        lateinit var viewModel: ChatViewModel
        try {
            runBlocking {
                for (index in 0 until 115) {
                    // Equal timestamps on each day exercise the database row order at page boundaries.
                    val date = if (index < 40) firstDay else nextDay
                    database.messageDao().insert(
                        MessageEntity(
                            id = "history-$index", content = "第 $index 条历史消息", isFromAtri = false,
                            timestamp = date.atStartOfDay(TimeUtils.CHINA_ZONE).toInstant().toEpochMilli()
                        )
                    )
                }
            }
            instrumentation.runOnMainSync {
                val todos = TodoRepository(database.todoDao())
                viewModel = ChatViewModel(
                    ChatRepository(database.messageDao(), database.messageVersionDao(), database, model, todos),
                    DiaryRepository(database.diaryDao(), database.messageDao(), model, UserDataManager(database)),
                    todos, MemoRepository(database.memoDao())
                )
                viewModels.put("chat", viewModel)
            }
            compose.setContent { AtriTheme { ChatScreen(viewModel = viewModel, welcomeDismissed = true) } }
            compose.waitForIdle()
            compose.waitUntil(8000) { viewModel.uiState.value.historyMessages.size == 50 }
            assertEquals("history-65", viewModel.uiState.value.historyMessages.first().id)
            assertTrue(viewModel.uiState.value.hasOlderMessages)

            compose.onNodeWithTag("chat-history").performScrollToIndex(10)
            val anchor = compose.onNodeWithText("第 73 条历史消息")
            anchor.assertIsDisplayed()
            compose.runOnIdle { viewModel.loadOlderMessages() }
            compose.waitUntil(8000) { viewModel.uiState.value.historyMessages.size == 100 }
            anchor.assertIsDisplayed()
            val ids = viewModel.uiState.value.historyMessages.map { it.id }
            assertEquals((15 until 115).map { "history-$it" }, ids)

            compose.runOnIdle { viewModel.openHistoryDate(firstDay) }
            compose.waitUntil(8000) { viewModel.uiState.value.historyDate == firstDay }
            assertEquals((0 until 40).map { "history-$it" }, viewModel.uiState.value.historyMessages.map { it.id })
            assertEquals(listOf(75, 40), viewModel.uiState.value.dateSections.map { it.count })
            compose.runOnIdle { viewModel.returnToLatestHistory() }
            compose.waitUntil(8000) { viewModel.uiState.value.historyDate == null }
            assertEquals("history-114", viewModel.uiState.value.historyMessages.last().id)
        } finally {
            instrumentation.runOnMainSync { viewModels.clear() }
            scope.cancel()
            database.close()
            file.delete()
        }
    }
}
