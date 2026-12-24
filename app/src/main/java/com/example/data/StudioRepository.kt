package com.example.data

import android.content.Context
import android.net.Uri
import com.example.audio.dsp.AudioConstants
import com.example.audio.dsp.AudioMetrics
import com.example.audio.dsp.BiquadFilter
import com.example.audio.dsp.SpectralNoiseSuppressor
import com.example.audio.dsp.VoicePolishProcessor
import com.example.audio.media.MediaAudioPipeline
import com.example.audio.media.WavCodec
import com.example.data.local.StudioSessionDao
import com.example.data.local.StudioSessionEntity
import com.example.model.MediaType
import com.example.model.StudioSessionItem
import com.example.model.VoicePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class StudioRepository(
    private val context: Context,
    private val dao: StudioSessionDao,
    val mediaPipeline: MediaAudioPipeline,
) {
    companion object {
        // Preview image from the studio design mockup for the starter vlog session
        const val DEMO_VLOG_PREVIEW_URL =
            "https://lh3.googleusercontent.com/aida/ALJJyrASyY57NeKqbeH8UuuJKAE_groVx3U33-KgAXgbmHqAYJqNcQtTySiEV-IhGVEyjmfC6mAQcMKVLZR-ppAklLem2Dg_Wbm_JJWpecSZ3QxygSYZPPXzHIgCpUW0N0EII8K_NC07ieh24ll-KQrJBykts6i1eiHnP0pQFAYGUvgHH56pOlsFWK0OCCG2GMFGV-wwRu5RJOCAtoBR-v5MQxFvBLRGBqVR7Uiwrp7cnUpcUoP583_hw9-9ioU1Xg"
    }

    val sessions: Flow<List<StudioSessionItem>> =
        dao.observeAllSessions().map { list -> list.map { it.toDomain() } }

    private val sessionsDir: File
        get() = File(context.filesDir, "sessions").apply { mkdirs() }

    suspend fun getSession(id: String): StudioSessionItem? =
        dao.getSessionById(id)?.toDomain()

    suspend fun upsertSession(item: StudioSessionItem) {
        dao.upsertSession(StudioSessionEntity.fromDomain(item))
    }

    suspend fun deleteSession(id: String) {
        dao.deleteSessionById(id)
    }

    /**
     * Seeds realistic playable 48 kHz local studio sessions on first launch so every
     * button (Play, A/B compare, Clean, Trim, Boost, Export, Share) works immediately.
     */
    suspend fun ensureStarterSessionsSeeded() = withContext(Dispatchers.IO) {
        if (dao.countSessions() > 0) return@withContext

        val now = System.currentTimeMillis()
        val suppressor = SpectralNoiseSuppressor()

        // Session 1: Morning Vlog — Train Station.mp4 (cleaned)
        val s1Id = "starter_vlog_train"
        val s1Orig = AudioMetrics.generateSampleNoisySpeech(durationSec = 4.5f, seed = 101)
        val s1Hpf = BiquadFilter.butterworthHighPass(80.0).processBuffer(s1Orig)
        val s1Clean = VoicePolishProcessor.process(
            originalAligned = s1Hpf,
            denoised = suppressor.process(s1Hpf),
            denoiseEnabled = true,
            denoiseStrength = 0.85f,
            preset = VoicePreset.PODCAST,
            volumeBoostDb = 4.0f,
        )
        val s1OrigFile = File(sessionsDir, "${s1Id}_orig.wav")
        val s1CleanFile = File(sessionsDir, "${s1Id}_clean.wav")
        WavCodec.writeFloatPcmAsWav(s1Orig, s1OrigFile)
        WavCodec.writeFloatPcmAsWav(s1Clean, s1CleanFile)

        dao.upsertSession(
            StudioSessionEntity.fromDomain(
                StudioSessionItem(
                    id = s1Id,
                    title = "Morning Vlog — Train Station.mp4",
                    mediaType = MediaType.VIDEO,
                    sourceUriString = Uri.fromFile(s1OrigFile).toString(),
                    originalWavPath = s1OrigFile.absolutePath,
                    cleanedWavPath = s1CleanFile.absolutePath,
                    exportedFilePath = s1CleanFile.absolutePath,
                    durationMs = 134_000L, // 02:14 display reference
                    sampleRate = AudioConstants.SAMPLE_RATE,
                    resolutionLabel = "1080p",
                    isCleaned = true,
                    attenuationDb = -18.4f,
                    waveformOriginal = AudioMetrics.extractWaveformBars(s1Orig, 60),
                    waveformCleaned = AudioMetrics.extractWaveformBars(s1Clean, 60),
                    previewImageUrl = DEMO_VLOG_PREVIEW_URL,
                    createdAtMs = now - 60_000L,
                )
            )
        )

        // Session 2: Client Voice Note.m4a (cleaned)
        val s2Id = "starter_voice_note"
        val s2Orig = AudioMetrics.generateSampleNoisySpeech(durationSec = 3.5f, seed = 202)
        val s2Hpf = BiquadFilter.butterworthHighPass(80.0).processBuffer(s2Orig)
        val s2Clean = VoicePolishProcessor.process(
            originalAligned = s2Hpf,
            denoised = suppressor.process(s2Hpf),
            denoiseEnabled = true,
            denoiseStrength = 0.9f,
            preset = VoicePreset.NATURAL,
            volumeBoostDb = 2.0f,
        )
        val s2OrigFile = File(sessionsDir, "${s2Id}_orig.wav")
        val s2CleanFile = File(sessionsDir, "${s2Id}_clean.wav")
        WavCodec.writeFloatPcmAsWav(s2Orig, s2OrigFile)
        WavCodec.writeFloatPcmAsWav(s2Clean, s2CleanFile)

        dao.upsertSession(
            StudioSessionEntity.fromDomain(
                StudioSessionItem(
                    id = s2Id,
                    title = "Client Voice Note.m4a",
                    mediaType = MediaType.AUDIO,
                    sourceUriString = Uri.fromFile(s2OrigFile).toString(),
                    originalWavPath = s2OrigFile.absolutePath,
                    cleanedWavPath = s2CleanFile.absolutePath,
                    exportedFilePath = s2CleanFile.absolutePath,
                    durationMs = 68_000L, // 01:08
                    sampleRate = AudioConstants.SAMPLE_RATE,
                    resolutionLabel = null,
                    isCleaned = true,
                    attenuationDb = -16.2f,
                    waveformOriginal = AudioMetrics.extractWaveformBars(s2Orig, 60),
                    waveformCleaned = AudioMetrics.extractWaveformBars(s2Clean, 60),
                    previewImageUrl = null,
                    createdAtMs = now - 120_000L,
                )
            )
        )

        // Session 3: Lecture Hall Recording.wav (Original, ready to clean)
        val s3Id = "starter_lecture_hall"
        val s3Orig = AudioMetrics.generateSampleNoisySpeech(durationSec = 4.0f, seed = 303)
        val s3OrigFile = File(sessionsDir, "${s3Id}_orig.wav")
        WavCodec.writeFloatPcmAsWav(s3Orig, s3OrigFile)

        dao.upsertSession(
            StudioSessionEntity.fromDomain(
                StudioSessionItem(
                    id = s3Id,
                    title = "Lecture Hall Recording.wav",
                    mediaType = MediaType.AUDIO,
                    sourceUriString = Uri.fromFile(s3OrigFile).toString(),
                    originalWavPath = s3OrigFile.absolutePath,
                    cleanedWavPath = null,
                    exportedFilePath = null,
                    durationMs = 1_125_000L, // 18:45
                    sampleRate = AudioConstants.SAMPLE_RATE,
                    resolutionLabel = null,
                    isCleaned = false,
                    attenuationDb = 0f,
                    waveformOriginal = AudioMetrics.extractWaveformBars(s3Orig, 60),
                    waveformCleaned = emptyList(),
                    previewImageUrl = null,
                    createdAtMs = now - 180_000L,
                )
            )
        )
    }

    suspend fun importMediaUri(
        uri: Uri,
        mediaTypeHint: MediaType? = null,
    ): StudioSessionItem = withContext(Dispatchers.IO) {
        val extracted = mediaPipeline.extractAudioTo48kMono(uri, mediaTypeHint)
        val id = "session_${UUID.randomUUID().toString().take(8)}"
        val origWav = File(sessionsDir, "${id}_orig.wav")
        WavCodec.writeFloatPcmAsWav(extracted.pcm48kMono, origWav, AudioConstants.SAMPLE_RATE)

        val item = StudioSessionItem(
            id = id,
            title = extracted.title,
            mediaType = extracted.mediaType,
            sourceUriString = uri.toString(),
            originalWavPath = origWav.absolutePath,
            cleanedWavPath = null,
            exportedFilePath = null,
            durationMs = extracted.durationMs.coerceAtLeast(1000L),
            sampleRate = AudioConstants.SAMPLE_RATE,
            resolutionLabel = extracted.resolutionLabel,
            isCleaned = false,
            attenuationDb = 0f,
            waveformOriginal = AudioMetrics.extractWaveformBars(extracted.pcm48kMono, 60),
            waveformCleaned = emptyList(),
            previewImageUrl = extracted.thumbnailPath,
            createdAtMs = System.currentTimeMillis(),
        )
        upsertSession(item)
        item
    }

    suspend fun createSessionFromRecordedWav(wavFile: File, takeNumber: Int): StudioSessionItem =
        withContext(Dispatchers.IO) {
            val (pcm, _) = WavCodec.readWavAsFloatPcm(wavFile)
            val id = "rec_${UUID.randomUUID().toString().take(8)}"
            val durMs = ((pcm.size * 1000L) / AudioConstants.SAMPLE_RATE).coerceAtLeast(1000L)
            val item = StudioSessionItem(
                id = id,
                title = "Take ${String.format("%02d", takeNumber)} • Field Voice Memo.wav",
                mediaType = MediaType.AUDIO,
                sourceUriString = Uri.fromFile(wavFile).toString(),
                originalWavPath = wavFile.absolutePath,
                cleanedWavPath = null,
                exportedFilePath = null,
                durationMs = durMs,
                sampleRate = AudioConstants.SAMPLE_RATE,
                resolutionLabel = null,
                isCleaned = false,
                attenuationDb = 0f,
                waveformOriginal = AudioMetrics.extractWaveformBars(pcm, 60),
                waveformCleaned = emptyList(),
                previewImageUrl = null,
                createdAtMs = System.currentTimeMillis(),
            )
            upsertSession(item)
            item
        }

    fun cleanedWavFileFor(sessionId: String): File =
        File(sessionsDir, "${sessionId}_clean.wav")

    fun exportOutputFileFor(sessionId: String, extension: String): File =
        File(File(context.filesDir, "exports").apply { mkdirs() }, "${sessionId}_export.$extension")
}
