package com.yousef.dlmanager.data

import androidx.room.*

object Status {
    const val QUEUED = 0
    const val DOWNLOADING = 1
    const val PAUSED = 2
    const val COMPLETED = 3
    const val FAILED = 4
}

object PostAction {
    const val NONE = 0
    const val CLOSE_APP = 1
    const val WIFI_OFF = 2
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val fileName: String,
    val savePath: String,
    val totalBytes: Long = -1,
    val downloadedBytes: Long = 0,
    val status: Int = Status.QUEUED,
    val acceptRanges: Boolean = false,
    val threads: Int = 8,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "1") val queueId: Long = 1,
    val headers: String? = null
)

@Entity(
    tableName = "chunks",
    foreignKeys = [ForeignKey(
        entity = DownloadEntity::class,
        parentColumns = ["id"],
        childColumns = ["downloadId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("downloadId")]
)
data class ChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val downloadId: Long,
    val idx: Int,
    val start: Long,
    val end: Long,
    val downloaded: Long = 0
)

@Entity(tableName = "logs")
data class LogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val downloadId: Long,
    val time: Long = System.currentTimeMillis(),
    val message: String
)

@Entity(tableName = "queues")
data class QueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val maxConcurrent: Int = 3,
    val startMinute: Int = -1,
    val endMinute: Int = -1,
    val postAction: Int = PostAction.NONE
) {
    val scheduled: Boolean get() = startMinute >= 0 && endMinute >= 0

    fun isOpen(minute: Int): Boolean = when {
        !scheduled || startMinute == endMinute -> true
        startMinute < endMinute -> minute in startMinute until endMinute
        else -> minute >= startMinute || minute < endMinute
    }
}
