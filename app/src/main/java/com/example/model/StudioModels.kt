package com.example.model

import android.net.Uri
import kotlinx.serialization.Serializable

enum class MediaType {
    AUDIO,
    VIDEO,
}

enum class ModelTier {
    DEFAULT,
    PRO,
}

enum class VoicePreset(val label: String) {
    NATURAL("Natural"),
    PODCAST("Podcast"),
    WARM("Warm"),
    LOUD_CLEAR("Loud & Clear"),
}

enum class ExportMode(
    val extension: String,
    val mimeType: String,
    val label: String,
    val shortLabel: String,
) {
    VIDEO_MP4_REMUX("mp4", "video/mp4", "MP4 • Original Video + Clean Audio", "MP4 • Original Video"),
    AUDIO_M4A("m4a", "audio/mp4", "M4A • 48 kHz AAC", "M4A • 48 kHz AAC"),
    AUDIO_WAV("wav", "audio/wav", "WAV • 48 kHz Lossless", "WAV • 48 kHz Lossless"),
    EXTRACT_AUDIO_M4A("m4a", "audio/mp4", "Extract Audio Only", "M4A • Extracted Audio"),
}

data class ProcessAudioRequest(
    val inputUri: Uri,
    val mediaType: MediaType,
    val trimRangeUs: LongRange? = null,
    val denoiseEnabled: Boolean = true,
    val denoiseStrength: Float = 1.0f,
    val modelTier: ModelTier = ModelTier.DEFAULT,
    val highPass80Hz: Boolean = true,
    val volumeBoostDb: Float = 0f,
    val voicePreset: VoicePreset = VoicePreset.NATURAL,
    val exportMode: ExportMode = ExportMode.AUDIO_M4A,
)

enum class CleaningStage {
    WIND_FILTER,
    CLEANING_VOICE,
    LIMITER,
    DONE,
}

data class CleaningProgress(
    val progress: Float = 0f,
    val stage: CleaningStage = CleaningStage.WIND_FILTER,
    val etaSeconds: Int = 0,
    val attenuationDb: Float = 0f,
    val usedFallback: Boolean = false,
    val modelTier: ModelTier = ModelTier.DEFAULT,
    val title: String = "",
    val spectrumBars: List<Float> = emptyList(),
)

data class DeviceCapabilities(
    val totalRamBytes: Long,
    val totalRamGb: Int,
    val primaryAbi: String,
    val isArm64: Boolean,
    val hasAsimddp: Boolean,
    val isTier2Eligible: Boolean,
    val recommendedWorkers: Int,
)

sealed interface ModelDownloadState {
    data object NotDownloaded : ModelDownloadState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : ModelDownloadState
    data object Verifying : ModelDownloadState
    data class Ready(val sizeBytes: Long) : ModelDownloadState
    data class Error(val message: String) : ModelDownloadState
}

@Serializable
data class StudioPreferencesData(
    val highPass80HzDefault: Boolean = true,
    val defaultExportModeName: String = ExportMode.AUDIO_M4A.name,
    val activeTierName: String = ModelTier.DEFAULT.name,
)

data class StudioSessionItem(
    val id: String,
    val title: String,
    val mediaType: MediaType,
    val sourceUriString: String,
    val originalWavPath: String,
    val cleanedWavPath: String?,
    val exportedFilePath: String?,
    val durationMs: Long,
    val sampleRate: Int = 48_000,
    val resolutionLabel: String? = null,
    val isCleaned: Boolean = false,
    val attenuationDb: Float = 0f,
    val waveformOriginal: List<Float> = emptyList(),
    val waveformCleaned: List<Float> = emptyList(),
    val previewImageUrl: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class RecordingMarker(
    val index: Int,
    val timestampMs: Long,
)
