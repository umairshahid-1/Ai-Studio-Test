package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ExportMode
import com.example.model.ModelTier
import com.example.model.StudioPreferencesData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

private val Context.studioDataStore by preferencesDataStore(name = "hush_studio_prefs")

class StudioPreferencesStore(private val context: Context) {

    private object Keys {
        val HIGH_PASS_80HZ = booleanPreferencesKey("high_pass_80hz_default")
        val DEFAULT_EXPORT_MODE = stringPreferencesKey("default_export_mode")
        val ACTIVE_TIER = stringPreferencesKey("active_model_tier")
    }

    val preferencesFlow: Flow<StudioPreferencesData> = context.studioDataStore.data.map { prefs ->
        StudioPreferencesData(
            highPass80HzDefault = prefs[Keys.HIGH_PASS_80HZ] ?: true,
            defaultExportModeName = prefs[Keys.DEFAULT_EXPORT_MODE] ?: ExportMode.AUDIO_M4A.name,
            activeTierName = prefs[Keys.ACTIVE_TIER] ?: ModelTier.DEFAULT.name,
        )
    }

    suspend fun setHighPass80HzDefault(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.HIGH_PASS_80HZ] = enabled }
    }

    suspend fun setDefaultExportMode(mode: ExportMode) {
        context.studioDataStore.edit { it[Keys.DEFAULT_EXPORT_MODE] = mode.name }
    }

    suspend fun setActiveTier(tier: ModelTier) {
        context.studioDataStore.edit { it[Keys.ACTIVE_TIER] = tier.name }
    }

    suspend fun calculateCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        val cacheBytes = dirSize(context.cacheDir)
        val exportsBytes = dirSize(File(context.filesDir, "exports"))
        cacheBytes + exportsBytes
    }

    suspend fun clearWaveAndTempCache(): Long = withContext(Dispatchers.IO) {
        context.cacheDir.listFiles()?.forEach { file ->
            if (file.name != "thumbs") file.deleteRecursively()
        }
        val exportsDir = File(context.filesDir, "exports")
        exportsDir.listFiles()?.forEach { it.deleteRecursively() }
        calculateCacheSizeBytes()
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }
}
