package me.atri

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import me.atri.data.db.AtriDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LegacyMigrationRegressionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun oldestChatSchemaUpgradesWithImagesAndEditedText() = runBlocking {
        val uri = "content://test/legacy-image"
        checkMigration(1, seed = { db ->
            db.insertOrThrow("messages", null, ContentValues().apply {
                put("id", "message")
                put("content", "改过的消息")
                put("originalContent", "原始消息")
                put("isFromAtri", 0)
                put("timestamp", 1000L)
                put("editedAt", 2000L)
                put("isImportant", 0)
                put("isDeleted", 0)
                put("imageUri", uri)
            })
        }) { db ->
            assertEquals(uri, db.messageDao().getMessageById("message")?.attachments?.single()?.url)
            assertEquals(
                listOf("原始消息", "改过的消息"),
                db.messageVersionDao().getVersions("message").map { it.content }
            )
        }
    }

    @Test
    fun versionFiveUpgradesWithDiaryAndReplyHistory() = runBlocking {
        checkMigration(5, seed = { db ->
            db.execSQL("INSERT INTO messages (id, content, isFromAtri, timestamp, attachments, isImportant, isDeleted, currentVersionIndex, totalVersions) VALUES ('a', '回复', 1, 1000, '[]', 0, 1, 1, 2)")
            db.execSQL("INSERT INTO message_versions VALUES ('v', 'a', '旧版本', '[]', 1000, 0)")
            db.execSQL("INSERT INTO diary (id, content, timestamp, mood) VALUES ('a', '较早的日记', 0, '开心'), ('b', '当天最新日记', 1000, '平静')")
        }) { db ->
            assertEquals("旧版本", db.messageVersionDao().getVersions("a").single().content)
            assertEquals("当天最新日记\n\n较早的日记", db.diaryDao().getByDate("1970-01-01")?.content)
        }
    }

    private suspend fun checkMigration(
        version: Int,
        seed: (SQLiteDatabase) -> Unit,
        check: suspend (AtriDatabase) -> Unit
    ) {
        val name = "migration-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val schema = instrumentation.context.assets
            .open("me.atri.data.db.AtriDatabase/$version.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                val entities = schema.getJSONArray("entities")
                for (index in 0 until entities.length()) {
                    val entity = entities.getJSONObject(index)
                    val tableName = entity.getString("tableName")
                    db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
                    val indices = entity.getJSONArray("indices")
                    for (i in 0 until indices.length()) {
                        val sql = indices.getJSONObject(i).getString("createSql")
                        db.execSQL(sql.replace("\${TABLE_NAME}", tableName))
                    }
                }
                seed(db)
                db.version = version
            }
            val database = AtriDatabase.build(context, name)
            try {
                check(database)
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
