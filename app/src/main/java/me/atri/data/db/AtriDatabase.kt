package me.atri.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import me.atri.data.db.dao.DiaryDao
import me.atri.data.db.dao.MessageDao
import me.atri.data.db.dao.MessageVersionDao
import me.atri.data.db.dao.MemoDao
import me.atri.data.db.dao.TodoDao
import me.atri.data.db.dao.MemoryDao
import me.atri.data.db.entity.DiaryEntity
import me.atri.data.db.entity.MemoEntity
import me.atri.data.db.entity.MemoryEntity
import me.atri.data.db.entity.MessageEntity
import me.atri.data.db.entity.TodoEntity
import me.atri.data.db.entity.MessageVersionEntity
import me.atri.data.model.Attachment
import me.atri.data.model.AttachmentType

@Database(
    entities = [
        MessageEntity::class,
        MessageVersionEntity::class,
        DiaryEntity::class,
        TodoEntity::class,
        MemoEntity::class,
        MemoryEntity::class
    ],
    version = 12,
    exportSchema = true
)
@TypeConverters(AttachmentTypeConverters::class)
abstract class AtriDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun messageVersionDao(): MessageVersionDao
    abstract fun diaryDao(): DiaryDao
    abstract fun todoDao(): TodoDao
    abstract fun memoDao(): MemoDao
    abstract fun memoryDao(): MemoryDao

    companion object {
        @Volatile
        private var INSTANCE: AtriDatabase? = null

        private fun hasColumn(db: SupportSQLiteDatabase, table: String, column: String): Boolean =
            db.query("PRAGMA table_info($table)").use { rows ->
                val nameIndex = rows.getColumnIndexOrThrow("name")
                while (rows.moveToNext()) {
                    if (rows.getString(nameIndex) == column) return@use true
                }
                false
            }

        private fun createMessageVersions(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS message_versions (
                    id TEXT NOT NULL PRIMARY KEY,
                    messageId TEXT NOT NULL,
                    content TEXT NOT NULL,
                    attachments TEXT NOT NULL,
                    timestamp INTEGER NOT NULL,
                    versionIndex INTEGER NOT NULL,
                    FOREIGN KEY(messageId) REFERENCES messages(id) ON DELETE CASCADE
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_message_versions_messageId_versionIndex ON message_versions(messageId, versionIndex)")
        }

        private fun migrateImageUris(db: SupportSQLiteDatabase, table: String) {
            if (hasColumn(db, table, "attachments")) return
            db.execSQL("ALTER TABLE $table ADD COLUMN attachments TEXT NOT NULL DEFAULT '[]'")
            db.query("SELECT id, imageUri FROM $table WHERE imageUri IS NOT NULL AND trim(imageUri) <> ''").use { rows ->
                while (rows.moveToNext()) {
                    val attachment = Attachment(type = AttachmentType.IMAGE, url = rows.getString(1), mime = "image/*")
                    val attachments = AttachmentTypeConverters.toJson(listOf(attachment))
                    db.execSQL("UPDATE $table SET attachments = ? WHERE id = ?", arrayOf(attachments, rows.getString(0)))
                }
            }
        }

        // Migration from version 1 to 2
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                createMessageVersions(db)
                db.execSQL("ALTER TABLE messages ADD COLUMN currentVersionIndex INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN totalVersions INTEGER NOT NULL DEFAULT 1")
            }
        }

        // Migration from version 2 to 3
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 娣诲姞 thinking 鐩稿叧瀛楁
                db.execSQL("ALTER TABLE messages ADD COLUMN thinkingContent TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN thinkingStartTime INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN thinkingEndTime INTEGER")
            }
        }

        // Migration from version 3 to 4
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 娣诲姞 memories 琛?
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS memories (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        category TEXT NOT NULL,
                        `key` TEXT NOT NULL,
                        value TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        importance INTEGER NOT NULL,
                        vectorId TEXT
                    )
                """)
            }
        }

        // Migration from version 4 to 5
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 閲嶅缓 diary 琛紙绉婚櫎 likeCount 鍜?isLiked 瀛楁锛?
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS diary_new (
                        id TEXT NOT NULL PRIMARY KEY,
                        content TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        mood TEXT NOT NULL
                    )
                """)
                db.execSQL("INSERT INTO diary_new (id, content, timestamp, mood) SELECT id, content, timestamp, mood FROM diary")
                db.execSQL("DROP TABLE diary")
                db.execSQL("ALTER TABLE diary_new RENAME TO diary")

                // 鍒犻櫎 comments 琛?
                db.execSQL("DROP TABLE IF EXISTS comments")
            }
        }

        // Migration from version 5 to 6
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!hasColumn(db, "messages", "mood")) {
                    db.execSQL("ALTER TABLE messages ADD COLUMN mood TEXT")
                }
            }
        }

        // Migration from version 6 to 7
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateImageUris(db, "messages")
                migrateImageUris(db, "message_versions")
                if (hasColumn(db, "messages", "originalContent")) {
                    db.execSQL("""
                        INSERT INTO message_versions (id, messageId, content, attachments, timestamp, versionIndex)
                        SELECT id || ':original', id, originalContent, attachments, timestamp, 0
                        FROM messages WHERE originalContent <> content AND totalVersions = 1
                    """.trimIndent())
                    db.execSQL("""
                        INSERT INTO message_versions (id, messageId, content, attachments, timestamp, versionIndex)
                        SELECT id || ':edited', id, content, attachments, coalesce(editedAt, timestamp), 1
                        FROM messages WHERE originalContent <> content AND totalVersions = 1
                    """.trimIndent())
                    db.execSQL("""
                        UPDATE messages SET currentVersionIndex = 1, totalVersions = 2
                        WHERE originalContent <> content AND totalVersions = 1
                    """.trimIndent())
                }
                db.execSQL("""
                    CREATE TEMP TABLE message_versions_backup AS
                    SELECT id, messageId, content, attachments, timestamp, versionIndex FROM message_versions
                """.trimIndent())
                db.execSQL("DROP TABLE message_versions")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS messages_new (
                        id TEXT NOT NULL PRIMARY KEY,
                        content TEXT NOT NULL,
                        isFromAtri INTEGER NOT NULL,
                        timestamp INTEGER NOT NULL,
                        attachments TEXT NOT NULL,
                        isImportant INTEGER NOT NULL,
                        isDeleted INTEGER NOT NULL,
                        currentVersionIndex INTEGER NOT NULL,
                        totalVersions INTEGER NOT NULL,
                        mood TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO messages_new (
                        id, content, isFromAtri, timestamp, attachments,
                        isImportant, isDeleted, currentVersionIndex, totalVersions, mood
                    )
                    SELECT
                        id, content, isFromAtri, timestamp, attachments,
                        isImportant, isDeleted, currentVersionIndex, totalVersions, mood
                    FROM messages
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE messages")
                db.execSQL("ALTER TABLE messages_new RENAME TO messages")
                createMessageVersions(db)
                db.execSQL("""
                    INSERT INTO message_versions (id, messageId, content, attachments, timestamp, versionIndex)
                    SELECT id, messageId, content, attachments, timestamp, versionIndex FROM message_versions_backup
                """.trimIndent())
                db.execSQL("DROP TABLE message_versions_backup")
            }
        }

        // Migration from version 7 to 8
        // Migration from version 8 to 9
        // Migration from version 9 to 10
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE memos ADD COLUMN title TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE memos ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS todos (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        date TEXT NOT NULL,
                        content TEXT NOT NULL,
                        isDone INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        completedAt INTEGER
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS memos (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        content TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS diary_new (
                        date TEXT NOT NULL PRIMARY KEY,
                        summary TEXT NOT NULL,
                        content TEXT NOT NULL,
                        mood TEXT,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("""
                    INSERT INTO diary_new (date, summary, content, mood, timestamp)
                    SELECT day, substr(trim(content), 1, 50), group_concat(content, char(10) || char(10)), mood, max(timestamp)
                    FROM (
                        SELECT coalesce(date(timestamp / 1000.0, 'unixepoch', '+8 hours'), '1970-01-01') AS day,
                            content, mood, timestamp
                        FROM diary
                        ORDER BY timestamp DESC, id ASC
                    )
                    GROUP BY day
                """.trimIndent())
                db.execSQL("DROP TABLE IF EXISTS diary")
                db.execSQL("ALTER TABLE diary_new RENAME TO diary")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_messages_isDeleted_timestamp ON messages(isDeleted, timestamp)")
            }
        }

        fun getInstance(context: Context): AtriDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: build(context, "saki_database").also { INSTANCE = it }
            }
        }

        internal fun build(context: Context, databaseName: String): AtriDatabase =
            Room.databaseBuilder(context.applicationContext, AtriDatabase::class.java, databaseName)
                .addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                    MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12
                )
                .build()
    }
}



