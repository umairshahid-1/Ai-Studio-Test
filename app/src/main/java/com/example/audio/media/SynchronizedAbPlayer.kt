package com.example.audio.media

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.audio.dsp.AudioConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

data class AbPlaybackState(
    val isPlaying: Boolean = false,
    val listeningCleaned: Boolean = true,
    val currentPositionMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val playheadFraction: Float = 0f,
)

/**
 * Sample-accurate synchronized Original vs. Cleaned A/B audio player backed by AudioTrack.
 * Switching between Original and Cleaned happens seamlessly at the exact current sample index
 * with a short 2 ms micro-crossfade to eliminate clicks.
 */
class SynchronizedAbPlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var playJob: Job? = null

    @Volatile private var originalPcm: FloatArray = FloatArray(0)
    @Volatile private var cleanedPcm: FloatArray = FloatArray(0)
    @Volatile private var trimStartFrac: Float = 0f
    @Volatile private var trimEndFrac: Float = 1f

    private val useCleanedAtomic = AtomicBoolean(true)
    private val sampleCursor = AtomicInteger(0)

    private val _state = MutableStateFlow(AbPlaybackState())
    val state: StateFlow<AbPlaybackState> = _state.asStateFlow()

    fun loadBuffers(original: FloatArray, cleaned: FloatArray?) {
        stop()
        originalPcm = original
        cleanedPcm = cleaned ?: original
        sampleCursor.set(0)
        val durMs = (original.size * 1000L) / AudioConstants.SAMPLE_RATE
        _state.update {
            it.copy(
                isPlaying = false,
                currentPositionMs = 0L,
                totalDurationMs = durMs,
                playheadFraction = trimStartFrac,
            )
        }
    }

    fun updateCleanedBuffer(cleaned: FloatArray) {
        cleanedPcm = cleaned
    }

    fun setTrimRange(startFrac: Float, endFrac: Float) {
        trimStartFrac = startFrac.coerceIn(0f, 0.95f)
        trimEndFrac = endFrac.coerceIn(trimStartFrac + 0.05f, 1f)
        val total = originalPcm.size
        if (total > 0) {
            val minSample = (trimStartFrac * total).toInt()
            val maxSample = (trimEndFrac * total).toInt()
            val cur = sampleCursor.get()
            if (cur < minSample || cur > maxSample) {
                sampleCursor.set(minSample)
                updateCursorUi(minSample, total)
            }
        }
    }

    fun setListeningCleaned(cleaned: Boolean) {
        useCleanedAtomic.set(cleaned)
        _state.update { it.copy(listeningCleaned = cleaned) }
    }

    fun seekToFraction(fraction: Float) {
        val total = originalPcm.size
        if (total <= 0) return
        val clamped = fraction.coerceIn(trimStartFrac, trimEndFrac)
        val target = (clamped * total).toInt().coerceIn(0, total - 1)
        sampleCursor.set(target)
        updateCursorUi(target, total)
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        val total = originalPcm.size
        if (total <= 0) return
        if (playJob?.isActive == true) return

        val startSample = (trimStartFrac * total).toInt().coerceIn(0, total - 1)
        val endSample = (trimEndFrac * total).toInt().coerceIn(startSample + 1, total)
        if (sampleCursor.get() < startSample || sampleCursor.get() >= endSample) {
            sampleCursor.set(startSample)
        }

        _state.update { it.copy(isPlaying = true) }
        playJob = scope.launch {
            val sr = AudioConstants.SAMPLE_RATE
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(4096)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sr)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Throwable) {
                _state.update { it.copy(isPlaying = false) }
                return@launch
            }

            try {
                track.play()
                val chunkSamples = 960 // 20 ms chunks for instant A/B toggle response
                val pcm16 = ShortArray(chunkSamples)
                var prevCleanedMode = useCleanedAtomic.get()

                while (isActive) {
                    val cur = sampleCursor.get()
                    val end = (trimEndFrac * originalPcm.size).toInt().coerceIn(1, originalPcm.size)
                    if (cur >= end) {
                        val loopStart = (trimStartFrac * originalPcm.size).toInt().coerceIn(0, originalPcm.size - 1)
                        sampleCursor.set(loopStart)
                        updateCursorUi(loopStart, originalPcm.size)
                        break
                    }

                    val count = min(chunkSamples, end - cur)
                    val curCleanedMode = useCleanedAtomic.get()
                    val orig = originalPcm
                    val clean = cleanedPcm
                    val switched = curCleanedMode != prevCleanedMode
                    val fadeLen = min(96, count) // 2 ms crossfade

                    for (i in 0 until count) {
                        val idx = cur + i
                        val oSample = if (idx < orig.size) orig[idx] else 0f
                        val cSample = if (idx < clean.size) clean[idx] else oSample
                        val sample = if (switched && i < fadeLen) {
                            val alpha = i.toFloat() / fadeLen
                            if (curCleanedMode) oSample * (1f - alpha) + cSample * alpha
                            else cSample * (1f - alpha) + oSample * alpha
                        } else {
                            if (curCleanedMode) cSample else oSample
                        }
                        pcm16[i] = (sample.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    }
                    prevCleanedMode = curCleanedMode

                    track.write(pcm16, 0, count)
                    val next = cur + count
                    sampleCursor.set(next)
                    updateCursorUi(next, originalPcm.size)
                }
            } catch (_: Throwable) {
            } finally {
                try { track.stop() } catch (_: Throwable) {}
                track.release()
                _state.update { it.copy(isPlaying = false) }
            }
        }
    }

    fun pause() {
        playJob?.cancel()
        playJob = null
        _state.update { it.copy(isPlaying = false) }
    }

    fun stop() {
        pause()
        sampleCursor.set(0)
        _state.update { it.copy(isPlaying = false, currentPositionMs = 0L, playheadFraction = trimStartFrac) }
    }

    private fun updateCursorUi(sampleIndex: Int, totalSamples: Int) {
        val posMs = (sampleIndex * 1000L) / AudioConstants.SAMPLE_RATE
        val frac = if (totalSamples > 0) sampleIndex.toFloat() / totalSamples.toFloat() else 0f
        _state.update {
            it.copy(
                currentPositionMs = posMs,
                playheadFraction = frac.coerceIn(0f, 1f),
            )
        }
    }
}
