package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.model.MediaType
import com.example.model.StudioSessionItem
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "studio_sessions")
data class StudioSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val mediaType: String,
    val sourceUriString: String,
    val originalWavPath: String,
    val cleanedWavPath: String?,
    val exportedFilePath: String?,
    val durationMs: Long,
    val sampleRate: Int,
    val resolutionLabel: String?,
    val isCleaned: Boolean,
    val attenuationDb: Float,
    val waveformOriginalCsv: String,
    val waveformCleanedCsv: String,
    val previewImageUrl: String?,
    val createdAtMs: Long,
) {
    fun toDomain(): StudioSessionItem = StudioSessionItem(
        id = id,
        title = title,
        mediaType = runCatching { MediaType.valueOf(mediaType) }.getOrDefault(MediaType.AUDIO),
        sourceUriString = sourceUriString,
        originalWavPath = originalWavPath,
        cleanedWavPath = cleanedWavPath,
        exportedFilePath = exportedFilePath,
        durationMs = durationMs,
        sampleRate = sampleRate,
        resolutionLabel = resolutionLabel,
        isCleaned = isCleaned,
        attenuationDb = attenuationDb,
        waveformOriginal = parseWaveformCsv(waveformOriginalCsv),
        waveformCleaned = parseWaveformCsv(waveformCleanedCsv),
        previewImageUrl = previewImageUrl,
        createdAtMs = createdAtMs,
    )

    companion object {
        fun fromDomain(item: StudioSessionItem): StudioSessionEntity = StudioSessionEntity(
            id = item.id,
            title = item.title,
            mediaType = item.mediaType.name,
            sourceUriString = item.sourceUriString,
            originalWavPath = item.originalWavPath,
            cleanedWavPath = item.cleanedWavPath,
            exportedFilePath = item.exportedFilePath,
            durationMs = item.durationMs,
            sampleRate = item.sampleRate,
            resolutionLabel = item.resolutionLabel,
            isCleaned = item.isCleaned,
            attenuationDb = item.attenuationDb,
            waveformOriginalCsv = item.waveformOriginal.joinToString(",") { "%.3f".format(it) },
            waveformCleanedCsv = item.waveformCleaned.joinToString(",") { "%.3f".format(it) },
            previewImageUrl = item.previewImageUrl,
            createdAtMs = item.createdAtMs,
        )

        private fun parseWaveformCsv(csv: String): List<Float> {
            if (csv.isBlank()) return emptyList()
            return csv.split(",").mapNotNull { it.trim().toFloatOrNull() }
        }
    }
}

@Dao
interface StudioSessionDao {
    @Query("SELECT * FROM studio_sessions ORDER BY createdAtMs DESC")
    fun observeAllSessions(): Flow<List<StudioSessionEntity>>

    @Query("SELECT COUNT(*) FROM studio_sessions")
    suspend fun countSessions(): Int

    @Query("SELECT * FROM studio_sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: String): StudioSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: StudioSessionEntity)

    @Query("DELETE FROM studio_sessions WHERE id = :id")
    suspend fun deleteSessionById(id: String)
}

@Database(
    entities = [StudioSessionEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class StudioDatabase : RoomDatabase() {
    abstract fun studioSessionDao(): StudioSessionDao

    companion object {
        @Volatile
        private var instance: StudioDatabase? = null

        fun getInstance(context: Context): StudioDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudioDatabase::class.java,
                    "hush_studio.db",
                ).build().also { instance = it }
            }
        }
    }
}
