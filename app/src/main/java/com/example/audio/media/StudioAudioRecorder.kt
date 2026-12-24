package com.example.audio.media

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.audio.dsp.AudioConstants
import com.example.audio.dsp.BiquadFilter
import com.example.model.RecordingMarker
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
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

data class RecorderUiState(
    val takeNumber: Int = 1,
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val currentDbfs: Float = -48f,
    val peakDbfs: Float = -48f,
    val waveformBars: List<Float> = List(60) { 0.08f },
    val activeBarCount: Int = 0,
    val windFilterEnabled: Boolean = true,
    val markers: List<RecordingMarker> = emptyList(),
    val errorMessage: String? = null,
)

/**
 * Native 48 kHz mono 16-bit PCM AudioRecord engine with live 80 Hz wind filter,
 * calibrated dBFS meter (-48..0 dBFS), 60-bar live waveform, Pause/Resume, and Flag Markers.
 */
class StudioAudioRecorder(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordingJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var outputFile: File? = null

    private val isPausedAtomic = AtomicBoolean(false)
    private val isStoppingAtomic = AtomicBoolean(false)
    private val windFilterAtomic = AtomicBoolean(true)

    private var totalBytesWritten: Int = 0
    private var takeCounter: Int = 1

    private val _uiState = MutableStateFlow(RecorderUiState())
    val uiState: StateFlow<RecorderUiState> = _uiState.asStateFlow()

    fun setWindFilterEnabled(enabled: Boolean) {
        windFilterAtomic.set(enabled)
        _uiState.update { it.copy(windFilterEnabled = enabled) }
    }

    @SuppressLint("MissingPermission")
    fun startRecording(): Boolean {
        if (_uiState.value.isRecording) return true

        val sampleRate = AudioConstants.SAMPLE_RATE
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            _uiState.update { it.copy(errorMessage = "48 kHz AudioRecord unavailable on this device.") }
            return false
        }

        val bufferSize = max(minBuf * 2, sampleRate / 5 * 2) // >= 200ms buffer
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (se: SecurityException) {
            _uiState.update { it.copy(errorMessage = "Microphone permission required.") }
            return false
        } catch (t: Throwable) {
            _uiState.update { it.copy(errorMessage = t.message ?: "Could not open microphone.") }
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            _uiState.update { it.copy(errorMessage = "Microphone failed to initialize.") }
            return false
        }

        val recordingsDir = File(context.filesDir, "recordings").apply { mkdirs() }
        val file = File(recordingsDir, "Take_${String.format("%02d", takeCounter)}_${System.currentTimeMillis()}.wav")
        outputFile = file
        audioRecord = recorder
        totalBytesWritten = 0
        isPausedAtomic.set(false)
        isStoppingAtomic.set(false)

        _uiState.value = RecorderUiState(
            takeNumber = takeCounter,
            isRecording = true,
            isPaused = false,
            elapsedMs = 0L,
            currentDbfs = -48f,
            peakDbfs = -48f,
            waveformBars = List(60) { 0.08f },
            activeBarCount = 0,
            windFilterEnabled = windFilterAtomic.get(),
            markers = emptyList(),
            errorMessage = null,
        )

        recordingJob = scope.launch {
            val hpf = BiquadFilter.butterworthHighPass(80.0, sampleRate)
            val shortBuf = ShortArray(2400) // 50 ms frame at 48 kHz
            val byteBuf = ByteArray(shortBuf.size * 2)
            val barHistory = ArrayDeque<Float>(60)
            var peakHoldDb = -48f
            var samplesRecorded = 0L

            try {
                BufferedOutputStream(FileOutputStream(file), 32 * 1024).use { out ->
                    out.write(WavCodec.buildWavHeader(0, sampleRate))
                    recorder.startRecording()

                    while (isActive && !isStoppingAtomic.get()) {
                        val readCount = recorder.read(shortBuf, 0, shortBuf.size)
                        if (readCount <= 0) continue
                        if (isPausedAtomic.get()) continue

                        var framePeak = 1e-5f
                        var sumSq = 0.0
                        val applyHpf = windFilterAtomic.get()
                        var bPos = 0

                        for (i in 0 until readCount) {
                            val raw = shortBuf[i] / 32768f
                            val sample = if (applyHpf) hpf.processSample(raw) else raw
                            val clipped = sample.coerceIn(-1f, 1f)
                            val a = abs(clipped)
                            if (a > framePeak) framePeak = a
                            sumSq += clipped.toDouble() * clipped.toDouble()

                            val s16 = (clipped * 32767f).toInt().toShort()
                            byteBuf[bPos++] = (s16.toInt() and 0xFF).toByte()
                            byteBuf[bPos++] = ((s16.toInt() ushr 8) and 0xFF).toByte()
                        }

                        out.write(byteBuf, 0, bPos)
                        totalBytesWritten += bPos
                        samplesRecorded += readCount

                        val rms = kotlin.math.sqrt(sumSq / readCount).toFloat().coerceAtLeast(1e-5f)
                        val rmsDb = (20f * log10(rms)).coerceIn(-48f, 0f)
                        val peakDb = (20f * log10(framePeak)).coerceIn(-48f, 0f)
                        if (peakDb > peakHoldDb) peakHoldDb = peakDb

                        val normalizedBar = ((peakDb + 48f) / 48f).coerceIn(0.08f, 1.0f)
                        if (barHistory.size >= 60) barHistory.removeFirst()
                        barHistory.addLast(normalizedBar)

                        val displayBars = MutableList(60) { 0.08f }
                        val count = barHistory.size
                        for (i in 0 until count) {
                            displayBars[i] = barHistory.elementAt(i)
                        }

                        val elapsedMs = (samplesRecorded * 1000L) / sampleRate
                        _uiState.update {
                            it.copy(
                                elapsedMs = elapsedMs,
                                currentDbfs = rmsDb,
                                peakDbfs = peakHoldDb,
                                waveformBars = displayBars,
                                activeBarCount = count,
                            )
                        }
                    }
                    out.flush()
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = t.message) }
            } finally {
                try {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                } catch (_: Throwable) {
                }
                recorder.release()
                audioRecord = null
                if (file.exists() && totalBytesWritten > 0) {
                    WavCodec.finalizeWavHeader(file, totalBytesWritten, sampleRate)
                }
            }
        }
        return true
    }

    fun togglePause() {
        if (!_uiState.value.isRecording) return
        val next = !isPausedAtomic.get()
        isPausedAtomic.set(next)
        _uiState.update { it.copy(isPaused = next) }
    }

    fun addMarker() {
        val state = _uiState.value
        if (!state.isRecording) return
        val marker = RecordingMarker(index = state.markers.size + 1, timestampMs = state.elapsedMs)
        _uiState.update { it.copy(markers = it.markers + marker) }
    }

    suspend fun stopRecording(): File? {
        if (!_uiState.value.isRecording) return outputFile
        isStoppingAtomic.set(true)
        recordingJob?.join()
        recordingJob = null
        val file = outputFile
        val valid = file != null && file.exists() && totalBytesWritten > 0
        if (valid) takeCounter++
        _uiState.update { it.copy(isRecording = false, isPaused = false) }
        return if (valid) file else null
    }

    fun release() {
        isStoppingAtomic.set(true)
        recordingJob?.cancel()
        recordingJob = null
        audioRecord?.release()
        audioRecord = null
    }
}
