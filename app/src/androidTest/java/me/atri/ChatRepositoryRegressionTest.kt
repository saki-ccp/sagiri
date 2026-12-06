package me.atri

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.atri.data.api.OpenAiClient
import me.atri.data.UserDataManager
import me.atri.data.datastore.PreferencesStore
import me.atri.data.db.AtriDatabase
import me.atri.data.db.entity.MessageEntity
import me.atri.data.repository.ChatRepository
import me.atri.data.repository.DiaryRepository
import me.atri.data.repository.TodoRepository
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class ChatRepositoryRegressionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val json = Json { ignoreUnknownKeys = true }
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferencesFile = File(context.cacheDir, "${UUID.randomUUID()}.preferences_pb")
    private lateinit var database: AtriDatabase
    private lateinit var settingsData: DataStore<Preferences>
    private lateinit var preferences: PreferencesStore
    private lateinit var todos: TodoRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, AtriDatabase::class.java).build()
        settingsData = PreferenceDataStoreFactory.create(scope = storeScope) { preferencesFile }
        preferences = PreferencesStore(settingsData)
        todos = TodoRepository(database.todoDao())
    }

    @After
    fun tearDown() {
        storeScope.cancel()
        database.close()
        preferencesFile.delete()
        preferencesFile.resolveSibling(preferencesFile.name + ".tmp").delete()
    }

    @Test
    fun regeneratingAnOldReplyKeepsLaterMessagesAndStopsContextAtTheOriginalQuestion() = runBlocking {
        val original = seedChat()
        var sent: List<String> = emptyList()
        val repository = repository { request ->
            val payload = Json.parseToJsonElement(request.body!!.let { body ->
                Buffer().also(body::writeTo).readUtf8()
            })
            sent = payload.jsonObject.getValue("messages").jsonArray.map {
                it.jsonObject.getValue("content").jsonPrimitive.content
            }
            200
        }

        repository.regenerateResponse(original[1].id).getOrThrow()

        assertEquals(listOf("第一条提问"), sent.drop(1))
        val current = database.messageDao().getAllMessages()
        assertEquals(original.map { it.id }, current.map { it.id })
        assertEquals(listOf("第一条提问", "新回复", "后面的提问", "后面的回复"), current.map { it.content })
        repository.switchMessageVersion(original[1].id, 0)
        assertEquals("原回复", database.messageDao().getMessageById(original[1].id)?.content)
    }

    @Test
    fun failedRegenerationLeavesHistoryIntact() = runBlocking {
        val original = seedChat()
        val repository = repository { 500 }
        assertTrue(repository.regenerateResponse(original[1].id).isFailure)
        assertEquals(original, database.messageDao().getAllMessages())
    }

    @Test
    fun cancelStopsTheUnderlyingModelCall() = runBlocking {
        val started = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            started.countDown()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (!chain.call().isCanceled() && System.nanoTime() < deadline) Thread.sleep(10)
            if (chain.call().isCanceled()) stopped.countDown()
            throw IOException("Test call ended")
        }.build()
        val repository = ChatRepository(
            database.messageDao(), database.messageVersionDao(), database,
            OpenAiClient(preferences, client, json), todos
        )
        val send = async { repository.sendMessage("取消测试") }
        assertTrue(withContext(Dispatchers.IO) { started.await(3, TimeUnit.SECONDS) })
        send.cancelAndJoin()
        assertTrue(withContext(Dispatchers.IO) { stopped.await(3, TimeUnit.SECONDS) })
    }

    @Test
    fun partialTaskNamesMustBeUnambiguous() = runBlocking {
        todos.addTodo("买全脂牛奶")
        todos.addTodo("买低脂牛奶")
        assertNull(todos.markTodoDoneByContent("牛奶"))
        todos.addTodo("牛奶")
        assertEquals("牛奶", todos.markTodoDoneByContent("牛奶")?.content)
        assertEquals(1, todos.getAllTodos().count { it.isDone })
    }

    @Test
    fun clearingChatDataDiscardsAnInFlightDiaryWithoutBlockingNewGeneration() = runBlocking {
        val started = CountDownLatch(1)
        val releaseReply = CountDownLatch(1)
        val calls = AtomicInteger()
        val model = modelClient {
            if (calls.getAndIncrement() == 0) {
                started.countDown()
                check(releaseReply.await(8, TimeUnit.SECONDS))
            }
            200
        }
        val manager = UserDataManager(database)
        val diaries = DiaryRepository(database.diaryDao(), database.messageDao(), model, manager)
        val date = "2026-01-17"
        val pending = async { diaries.regenerateDiary(date) }
        try {
            assertTrue(withContext(Dispatchers.IO) { started.await(5, TimeUnit.SECONDS) })
            withTimeout(3000) { manager.clearLocalData() }
        } finally {
            releaseReply.countDown()
        }
        assertNull(pending.await().getOrThrow())
        assertNull(database.diaryDao().getByDate(date))
        assertEquals("新回复", diaries.regenerateDiary(date).getOrThrow()?.content)
        assertEquals("新回复", database.diaryDao().getByDate(date)?.content)
    }

    @Test
    fun legacyApiKeyMigratesToRandomizedCiphertextAndStaysBoundToItsOrigin() = runBlocking {
        val legacyKey = stringPreferencesKey("api_key")
        val encryptedKey = stringPreferencesKey("api_key_ciphertext")
        val token = "test-model-token"
        preferences.setApiUrl("https://original.invalid/v1")
        settingsData.edit { it[legacyKey] = token }
        assertEquals(token, preferences.modelConnection.first().apiKey)

        val data = settingsData.data.first()
        assertNull(data[legacyKey])
        val firstCiphertext = checkNotNull(data[encryptedKey])
        assertTrue(firstCiphertext.startsWith("v1:"))
        assertTrue(!firstCiphertext.contains(token))
        preferences.setApiKey(token)
        assertNotEquals(firstCiphertext, settingsData.data.first()[encryptedKey])
        assertEquals(token, PreferencesStore(settingsData).modelConnection.first().apiKey)

        preferences.setApiUrl("https://original.invalid/proxy/v1")
        val requests = AtomicInteger()
        val client = modelClient {
            requests.incrementAndGet()
            assertEquals("Bearer $token", it.header("Authorization"))
            200
        }
        assertTrue(client.chat(emptyList()).isSuccess)
        preferences.setApiUrl("http://original.invalid/v1")
        assertTrue(client.chat(emptyList()).isFailure)
        preferences.setApiUrl("https://replacement.invalid/v1")
        assertTrue(client.fetchModels().isFailure)
        assertEquals(1, requests.get())
        preferences.setApiUrl("https://original.invalid/v1")
        assertEquals(token, preferences.modelConnection.first().apiKey)
    }

    @Test
    fun unreadableApiKeyRequiresReentryAndCanBeReplaced() = runBlocking {
        val encryptedKey = stringPreferencesKey("api_key_ciphertext")
        preferences.setApiKey("test-original-key")
        settingsData.edit { it[encryptedKey] = "v1:bad-data" }
        val invalid = preferences.modelConnection.first()
        assertEquals("", invalid.apiKey)
        assertTrue(invalid.apiKeyIssue != null)
        preferences.setApiKey("test-replacement-key")
        assertEquals("test-replacement-key", preferences.modelConnection.first().apiKey)
        preferences.setApiKey("")
        assertEquals("", preferences.modelConnection.first().apiKey)
        assertNull(settingsData.data.first()[encryptedKey])
    }

    private suspend fun seedChat(): List<MessageEntity> {
        val messages = listOf(
            MessageEntity(content = "第一条提问", isFromAtri = false, timestamp = 10),
            MessageEntity(content = "原回复", isFromAtri = true, timestamp = 20),
            MessageEntity(content = "后面的提问", isFromAtri = false, timestamp = 30),
            MessageEntity(content = "后面的回复", isFromAtri = true, timestamp = 40)
        )
        messages.forEach { database.messageDao().insert(it) }
        return messages
    }

    private fun repository(status: (okhttp3.Request) -> Int) = ChatRepository(
        database.messageDao(), database.messageVersionDao(), database, modelClient(status), todos
    )

    private fun modelClient(status: (okhttp3.Request) -> Int): OpenAiClient {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status(request))
                .message("Test response")
                .body("""{"choices":[{"message":{"content":"新回复"}}]}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        return OpenAiClient(preferences, client, json)
    }
}
