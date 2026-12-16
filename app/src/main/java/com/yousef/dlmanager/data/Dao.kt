package com.yousef.dlmanager.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads")
    suspend fun allDownloads(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun get(id: Long): DownloadEntity?

    @Insert suspend fun insert(d: DownloadEntity): Long
    @Update suspend fun update(d: DownloadEntity)

    @Query("UPDATE downloads SET downloadedBytes = :bytes WHERE id = :id")
    suspend fun updateProgress(id: Long, bytes: Long)

    @Query("UPDATE downloads SET status = :status, error = :error WHERE id = :id")
    suspend fun updateStatus(id: Long, status: Int, error: String? = null)

    @Query("UPDATE downloads SET url = :url WHERE id = :id")
    suspend fun updateUrl(id: Long, url: String)

    @Query("UPDATE downloads SET savePath = :path WHERE id = :id")
    suspend fun updateSavePath(id: Long, path: String)

    @Query("UPDATE downloads SET status = 0 WHERE status = 1")
    suspend fun resetStale()

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM chunks WHERE downloadId = :id ORDER BY idx")
    suspend fun chunks(id: Long): List<ChunkEntity>

    @Query("SELECT * FROM chunks WHERE downloadId = :id ORDER BY idx")
    fun observeChunks(id: Long): Flow<List<ChunkEntity>>

    @Query("SELECT * FROM chunks")
    fun observeAllChunks(): Flow<List<ChunkEntity>>

    @Insert suspend fun insertChunks(c: List<ChunkEntity>)

    @Query("UPDATE chunks SET downloaded = :d WHERE id = :id")
    suspend fun updateChunk(id: Long, d: Long)

    @Query("DELETE FROM chunks WHERE downloadId = :id")
    suspend fun deleteChunks(id: Long)

    @Query("UPDATE downloads SET fileName = :name WHERE id = :id")
    suspend fun updateFileName(id: Long, name: String)

    @Query("UPDATE downloads SET totalBytes = :t, acceptRanges = 1 WHERE id = :id")
    suspend fun updateTotal(id: Long, t: Long)

    @Insert suspend fun insertLog(l: LogEntity)

    @Query("SELECT * FROM logs WHERE downloadId = :id ORDER BY time DESC LIMIT 200")
    fun observeLogs(id: Long): Flow<List<LogEntity>>

    @Query("SELECT * FROM queues ORDER BY id")
    fun observeQueues(): Flow<List<QueueEntity>>

    @Query("SELECT * FROM queues ORDER BY id")
    suspend fun queues(): List<QueueEntity>

    @Insert suspend fun insertQueue(q: QueueEntity): Long
    @Update suspend fun updateQueue(q: QueueEntity)

    @Query("DELETE FROM queues WHERE id = :id")
    suspend fun deleteQueue(id: Long)

    @Query("UPDATE downloads SET queueId = :to WHERE queueId = :from")
    suspend fun moveQueue(from: Long, to: Long)
}

private const val DEFAULT_QUEUE_SQL =
    "INSERT OR IGNORE INTO queues (id, name, maxConcurrent, startMinute, endMinute, postAction) VALUES (1, 'صف اصلی', 3, -1, -1, 0)"

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE downloads ADD COLUMN queueId INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE downloads ADD COLUMN headers TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS queues (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "name TEXT NOT NULL, maxConcurrent INTEGER NOT NULL, startMinute INTEGER NOT NULL, " +
                "endMinute INTEGER NOT NULL, postAction INTEGER NOT NULL)"
        )
        db.execSQL(DEFAULT_QUEUE_SQL)
    }
}

@Database(
    entities = [DownloadEntity::class, ChunkEntity::class, LogEntity::class, QueueEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): DownloadDao

    companion object {
        @Volatile private var inst: AppDatabase? = null
        fun get(ctx: Context): AppDatabase = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, "dl.db")
                .addMigrations(MIGRATION_1_2)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) = db.execSQL(DEFAULT_QUEUE_SQL)
                })
                .build().also { inst = it }
        }
    }
}
