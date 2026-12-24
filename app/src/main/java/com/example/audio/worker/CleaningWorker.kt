package com.example.audio.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.audio.dsp.AudioConstants
import com.example.audio.dsp.AudioMetrics
import com.example.audio.dsp.BiquadFilter
import com.example.audio.dsp.VoicePolishProcessor
import com.example.audio.engine.DeviceCapabilityChecker
import com.example.audio.engine.DpdfNetOnnxDenoiser
import com.example.audio.engine.MossFormer2OnnxDenoiser
import com.example.audio.media.WavCodec
import com.example.model.CleaningProgress
import com.example.model.CleaningStage
import com.example.model.ModelTier
import com.example.model.VoicePreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * In-process live telemetry channel bridging Foreground WorkManager progress
 * smoothly to Screen 4 (Cleaning in Progress).
 */
object CleaningProgressBus {
    private val _progress = MutableStateFlow(CleaningProgress())
    val progress: StateFlow<CleaningProgress> = _progress.asStateFlow()

    fun update(state: CleaningProgress) {
        _progress.value = state
    }

    fun reset(title: String, tier: ModelTier) {
        _progress.value = CleaningProgress(
            progress = 0f,
            stage = CleaningStage.WIND_FILTER,
            etaSeconds = 0,
            attenuationDb = 0f,
            usedFallback = false,
            modelTier = tier,
            title = title,
            spectrumBars = List(52) { 0.35f },
        )
    }
}

/**
 * Foreground WorkManager worker that runs the offline 48 kHz 3-stage cleaning pipeline:
 * 1) 80 Hz 2nd-order Butterworth Wind & Rumble Filter
 * 2) ONNX Runtime Voice Cleaning (Tier 1 DPDFNet2 / Tier 2 MossFormer2 or DSP Fallback)
 * 3) Voice Polish EQ + Smart Volume Boost + -1 dBFS True-Peak Limiter
 */
class CleaningWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_INPUT_WAV_PATH = "input_wav_path"
        const val KEY_OUTPUT_WAV_PATH = "output_wav_path"
        const val KEY_TITLE = "title"
        const val KEY_HIGH_PASS_80HZ = "high_pass_80hz"
        const val KEY_DENOISE_ENABLED = "denoise_enabled"
        const val KEY_DENOISE_STRENGTH = "denoise_strength"
        const val KEY_MODEL_TIER = "model_tier"
        const val KEY_VOICE_PRESET = "voice_preset"
        const val KEY_VOLUME_BOOST_DB = "volume_boost_db"
        const val KEY_TRIM_START_FRAC = "trim_start_frac"
        const val KEY_TRIM_END_FRAC = "trim_end_frac"

        const val KEY_OUT_ATTENUATION_DB = "out_attenuation_db"
        const val KEY_OUT_USED_FALLBACK = "out_used_fallback"
        const val KEY_OUT_PROGRESS = "out_progress"

        private const val CHANNEL_ID = "hush_studio_cleaning"
        private const val NOTIFICATION_ID = 4801
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        val inputPath = inputData.getString(KEY_INPUT_WAV_PATH) ?: return@withContext Result.failure()
        val outputPath = inputData.getString(KEY_OUTPUT_WAV_PATH) ?: return@withContext Result.failure()
        val title = inputData.getString(KEY_TITLE) ?: "Studio Audio"
        val highPass80Hz = inputData.getBoolean(KEY_HIGH_PASS_80HZ, true)
        val denoiseEnabled = inputData.getBoolean(KEY_DENOISE_ENABLED, true)
        val denoiseStrength = inputData.getFloat(KEY_DENOISE_STRENGTH, 0.85f)
        val tier = runCatching {
            ModelTier.valueOf(inputData.getString(KEY_MODEL_TIER) ?: ModelTier.DEFAULT.name)
        }.getOrDefault(ModelTier.DEFAULT)
        val preset = runCatching {
            VoicePreset.valueOf(inputData.getString(KEY_VOICE_PRESET) ?: VoicePreset.NATURAL.name)
        }.getOrDefault(VoicePreset.NATURAL)
        val volumeBoostDb = inputData.getFloat(KEY_VOLUME_BOOST_DB, 0f)

        val startTimeMs = System.currentTimeMillis()

        try {
            runCatching { setForeground(createForegroundInfo(title, 0)) }

            val inputFile = File(inputPath)
            if (!inputFile.exists()) return@withContext Result.failure()

            val (rawPcm, _) = WavCodec.readWavAsFloatPcm(inputFile)
            val spectrumBars = AudioMetrics.extractWaveformBars(rawPcm, barCount = 52)

            // STAGE 1: 80 Hz Wind & Rumble Filter (0% -> 18%)
            emitProgress(
                title = title,
                tier = tier,
                progress = 0.06f,
                stage = CleaningStage.WIND_FILTER,
                attenuationDb = -2.4f,
                startTimeMs = startTimeMs,
                spectrumBars = spectrumBars,
                usedFallback = false,
            )

            coroutineContext.ensureActive()
            val preFiltered = if (highPass80Hz) {
                BiquadFilter.butterworthHighPass(80.0, AudioConstants.SAMPLE_RATE).processBuffer(rawPcm)
            } else {
                rawPcm.copyOf()
            }

            emitProgress(
                title = title,
                tier = tier,
                progress = 0.18f,
                stage = CleaningStage.WIND_FILTER,
                attenuationDb = -6.2f,
                startTimeMs = startTimeMs,
                spectrumBars = spectrumBars,
                usedFallback = false,
            )
            delay(180)

            // STAGE 2: Voice Cleaning via ONNX Runtime / Spectral DSP Fallback (18% -> 84%)
            val capabilities = DeviceCapabilityChecker(applicationContext).inspect()
            val denoiser = if (tier == ModelTier.PRO && capabilities.isTier2Eligible) {
                val tier2 = MossFormer2OnnxDenoiser(applicationContext, intraOpThreads = 4)
                if (tier2.isModelAvailable) tier2 else DpdfNetOnnxDenoiser(applicationContext, capabilities.recommendedWorkers)
            } else {
                DpdfNetOnnxDenoiser(applicationContext, capabilities.recommendedWorkers)
            }

            var usedFallback = false
            val denoisedRaw = if (denoiseEnabled) {
                val res = denoiser.denoise(preFiltered, AudioConstants.SAMPLE_RATE) { frac ->
                    val overall = 0.18f + frac * 0.66f
                    val liveAtten = -6.2f - frac * 15.4f
                    CleaningProgressBus.update(
                        CleaningProgress(
                            progress = overall,
                            stage = CleaningStage.CLEANING_VOICE,
                            etaSeconds = computeEtaSeconds(startTimeMs, overall),
                            attenuationDb = liveAtten,
                            usedFallback = !denoiser.isModelAvailable,
                            modelTier = tier,
                            title = title,
                            spectrumBars = spectrumBars,
                        )
                    )
                }
                usedFallback = res.usedFallback
                res.cleanedPcm
            } else {
                preFiltered
            }

            coroutineContext.ensureActive()
            val measuredAtten = AudioMetrics.estimateNoiseFloorAttenuationDb(rawPcm, denoisedRaw)

            // STAGE 3: Voice Polish EQ + Smart Volume Boost + -1 dBFS Limiter (84% -> 100%)
            emitProgress(
                title = title,
                tier = tier,
                progress = 0.88f,
                stage = CleaningStage.LIMITER,
                attenuationDb = measuredAtten,
                startTimeMs = startTimeMs,
                spectrumBars = spectrumBars,
                usedFallback = usedFallback,
            )

            val polished = VoicePolishProcessor.process(
                originalAligned = preFiltered,
                denoised = denoisedRaw,
                denoiseEnabled = denoiseEnabled,
                denoiseStrength = denoiseStrength,
                preset = preset,
                volumeBoostDb = volumeBoostDb,
                sampleRate = AudioConstants.SAMPLE_RATE,
            )

            coroutineContext.ensureActive()
            WavCodec.writeFloatPcmAsWav(polished, File(outputPath), AudioConstants.SAMPLE_RATE)

            emitProgress(
                title = title,
                tier = tier,
                progress = 1.0f,
                stage = CleaningStage.DONE,
                attenuationDb = measuredAtten,
                startTimeMs = startTimeMs,
                spectrumBars = spectrumBars,
                usedFallback = usedFallback,
            )

            Result.success(
                workDataOf(
                    KEY_OUT_ATTENUATION_DB to measuredAtten,
                    KEY_OUT_USED_FALLBACK to usedFallback,
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            Result.failure()
        }
    }

    private suspend fun emitProgress(
        title: String,
        tier: ModelTier,
        progress: Float,
        stage: CleaningStage,
        attenuationDb: Float,
        startTimeMs: Long,
        spectrumBars: List<Float>,
        usedFallback: Boolean,
    ) {
        val eta = computeEtaSeconds(startTimeMs, progress)
        CleaningProgressBus.update(
            CleaningProgress(
                progress = progress,
                stage = stage,
                etaSeconds = eta,
                attenuationDb = attenuationDb,
                usedFallback = usedFallback,
                modelTier = tier,
                title = title,
                spectrumBars = spectrumBars,
            )
        )
        setProgress(workDataOf(KEY_OUT_PROGRESS to progress))
        runCatching { setForeground(createForegroundInfo(title, (progress * 100).roundToInt())) }
    }

    private fun computeEtaSeconds(startTimeMs: Long, progress: Float): Int {
        if (progress <= 0.05f) return 8
        if (progress >= 0.99f) return 0
        val elapsedSec = max(0.3, (System.currentTimeMillis() - startTimeMs) / 1000.0)
        val remaining = (elapsedSec * (1.0 - progress) / progress).roundToInt()
        return remaining.coerceIn(1, 300)
    }

    private fun createForegroundInfo(title: String, percent: Int): ForegroundInfo {
        ensureNotificationChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Hush Studio • Cleaning")
            .setContentText("$title ($percent%)")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.coerceIn(0, 100), false)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Audio Cleaning",
                    NotificationManager.IMPORTANCE_LOW,
                )
                nm.createNotificationChannel(channel)
            }
        }
    }
}
