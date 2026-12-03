package io.github.magcargoj.clearcast.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class ClearCastTypeConverters {
    @TypeConverter
    fun fromDownloadStatus(status: DownloadStatus): String = status.name

    @TypeConverter
    fun toDownloadStatus(value: String): DownloadStatus =
        runCatching { DownloadStatus.valueOf(value) }.getOrDefault(DownloadStatus.NOT_DOWNLOADED)
}

@Database(
    entities = [PodcastEntity::class, EpisodeEntity::class, QueueEntryEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(ClearCastTypeConverters::class)
abstract class ClearCastDatabase : RoomDatabase() {
    abstract fun podcastDao(): PodcastDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun queueDao(): QueueDao

    companion object {
        @Volatile
        private var instance: ClearCastDatabase? = null

        fun getInstance(context: Context): ClearCastDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ClearCastDatabase::class.java,
                    "clearcast.db"
                ).build().also { instance = it }
            }
    }
}
