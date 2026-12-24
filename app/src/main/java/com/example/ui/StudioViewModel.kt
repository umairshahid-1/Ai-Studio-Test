package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.audio.dsp.AudioConstants
import com.example.audio.dsp.AudioMetrics
import com.example.audio.dsp.BiquadFilter
import com.example.audio.dsp.VoicePolishProcessor
import com.example.audio.engine.DeviceCapabilityChecker
import com.example.audio.engine.DpdfNetOnnxDenoiser
import com.example.audio.engine.ModelDownloadManager
import com.example.audio.engine.MossFormer2OnnxDenoiser
import com.example.audio.media.AbPlaybackState
import com.example.audio.media.MediaAudioPipeline
import com.example.audio.media.RecorderUiState
import com.example.audio.media.StudioAudioRecorder
import com.example.audio.media.SynchronizedAbPlayer
import com.example.audio.media.WavCodec
import com.example.audio.worker.CleaningProgressBus
import com.example.audio.worker.CleaningWorker
import com.example.data.StudioRepository
import com.example.data.local.StudioDatabase
import com.example.data.local.StudioPreferencesStore
import com.example.model.CleaningProgress
import com.example.model.DeviceCapabilities
import com.example.model.ExportMode
import com.example.model.MediaType
import com.example.model.ModelDownloadState
import com.example.model.ModelTier
import com.example.model.ProcessAudioRequest
import com.example.model.StudioPreferencesData
import com.example.model.StudioSessionItem
import com.example.model.VoicePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class EditorUiState(
    val session: StudioSessionItem? = null,
    val trimStartFrac: Float = 0.0f,
    val trimEndFrac: Float = 1.0f,
    val denoiseEnabled: Boolean = true,
    val denoiseStrength: Float = 0.85f,
    val modelTier: ModelTier = ModelTier.DEFAULT,
    val voicePreset: VoicePreset = VoicePreset.PODCAST,
    val volumeBoostPercent: Int = 100, // 100%..300% -> 0..15 dB
    val highPass80Hz: Boolean = true,
    val attenuationDb: Float = -18.4f,
    val isCleanedReady: Boolean = false,
    val showFallbackBanner: Boolean = false,
    val isLoadingMedia: Boolean = false,
    val isUpdatingPreview: Boolean = false,
    val activeQuickToolHint: String? = null,
) {
    val volumeBoostDb: Float
        get() = ((volumeBoostPercent - 100).coerceIn(0, 200) / 200f) * 15f

    val trimmedDurationMs: Long
        get() {
            val total = session?.durationMs ?: 0L
            return ((trimEndFrac - trimStartFrac).coerceIn(0.05f, 1f) * total).toLong()
        }

    val trimStartMs: Long
        get() = (trimStartFrac * (session?.durationMs ?: 0L)).toLong()

    val trimEndMs: Long
        get() = (trimEndFrac * (session?.durationMs ?: 0L)).toLong()
}

data class ExportUiState(
    val selectedMode: ExportMode = ExportMode.AUDIO_M4A,
    val isExporting: Boolean = false,
    val lastExportedFile: File? = null,
    val lastSavedMessage: String? = null,
    val errorMessage: String? = null,
)

sealed interface StudioNavEvent {
    data object OpenEditor : StudioNavEvent
    data object OpenCleaning : StudioNavEvent
    data object OpenExport : StudioNavEvent
    data class ShowMessage(val message: String) : StudioNavEvent
    data class LaunchShareIntent(val intent: Intent) : StudioNavEvent
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = StudioDatabase.getInstance(appContext)
    val mediaPipeline = MediaAudioPipeline(appContext)
    private val repository = StudioRepository(appContext, database.studioSessionDao(), mediaPipeline)
    private val prefsStore = StudioPreferencesStore(appContext)
    private val capabilityChecker = DeviceCapabilityChecker(appContext)
    private val workManager = WorkManager.getInstance(appContext)

    val modelDownloadManager = ModelDownloadManager(appContext)
    val recorder = StudioAudioRecorder(appContext)
    val abPlayer = SynchronizedAbPlayer()

    val deviceCapabilities: DeviceCapabilities = capabilityChecker.inspect()
    val isTier1OnnxBundled: Boolean = DpdfNetOnnxDenoiser(appContext).isModelAvailable

    val sessions: StateFlow<List<StudioSessionItem>> = repository.sessions.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val preferences: StateFlow<StudioPreferencesData> = prefsStore.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StudioPreferencesData(),
    )

    val recorderState: StateFlow<RecorderUiState> = recorder.uiState
    val abPlaybackState: StateFlow<AbPlaybackState> = abPlayer.state
    val cleaningProgress: StateFlow<CleaningProgress> = CleaningProgressBus.progress
    val tier2DownloadState: StateFlow<ModelDownloadState> = modelDownloadManager.state

    private val _editorState = MutableStateFlow(EditorUiState(showFallbackBanner = !isTier1OnnxBundled))
    val editorState: StateFlow<EditorUiState> = _editorState.asStateFlow()

    private val _exportState = MutableStateFlow(ExportUiState())
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _playingHomeSessionId = MutableStateFlow<String?>(null)
    val playingHomeSessionId: StateFlow<String?> = _playingHomeSessionId.asStateFlow()

    private val _navEvents = MutableSharedFlow<StudioNavEvent>(extraBufferCapacity = 8)
    val navEvents: SharedFlow<StudioNavEvent> = _navEvents.asSharedFlow()

    private var currentOriginalPcm: FloatArray = FloatArray(0)
    private var currentRawDenoisedPcm: FloatArray = FloatArray(0)
    private var activeWorkId: UUID? = null
    private var workObserveJob: Job? = null
    private var previewUpdateJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureStarterSessionsSeeded()
            refreshCacheSize()
        }
        viewModelScope.launch {
            preferences.collect { prefs ->
                recorder.setWindFilterEnabled(prefs.highPass80HzDefault)
            }
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            _cacheSizeBytes.value = prefsStore.calculateCacheSizeBytes()
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            _cacheSizeBytes.value = prefsStore.clearWaveAndTempCache()
            _navEvents.tryEmit(StudioNavEvent.ShowMessage("Temporary wave cache cleared"))
        }
    }

    fun toggleHighPass80HzDefault(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setHighPass80HzDefault(enabled)
            _editorState.update { it.copy(highPass80Hz = enabled) }
        }
    }

    fun setDefaultExportMode(mode: ExportMode) {
        viewModelScope.launch {
            prefsStore.setDefaultExportMode(mode)
        }
    }

    fun setActiveModelTier(tier: ModelTier) {
        if (tier == ModelTier.PRO && !deviceCapabilities.isTier2Eligible) {
            _navEvents.tryEmit(StudioNavEvent.ShowMessage("Heavy Noise Engine requires ARM64 and at least 3.5 GB RAM"))
            return
        }
        viewModelScope.launch {
            prefsStore.setActiveTier(tier)
            _editorState.update { it.copy(modelTier = tier) }
        }
    }

    fun openSessionInEditor(session: StudioSessionItem, quickToolHint: String? = null) {
        abPlayer.stop()
        _playingHomeSessionId.value = null

        val defaultTier = runCatching { ModelTier.valueOf(preferences.value.activeTierName) }
            .getOrDefault(ModelTier.DEFAULT)
            .let { if (it == ModelTier.PRO && !deviceCapabilities.isTier2Eligible) ModelTier.DEFAULT else it }

        val initialExport = if (session.mediaType == MediaType.VIDEO) {
            if (quickToolHint == "extract") ExportMode.EXTRACT_AUDIO_M4A else ExportMode.VIDEO_MP4_REMUX
        } else {
            runCatching { ExportMode.valueOf(preferences.value.defaultExportModeName) }
                .getOrDefault(ExportMode.AUDIO_M4A)
                .let { if (it == ExportMode.VIDEO_MP4_REMUX) ExportMode.AUDIO_M4A else it }
        }

        _exportState.value = ExportUiState(selectedMode = initialExport)

        _editorState.value = EditorUiState(
            session = session,
            trimStartFrac = 0.0f,
            trimEndFrac = 1.0f,
            denoiseEnabled = quickToolHint != "trim" && quickToolHint != "boost",
            denoiseStrength = 0.85f,
            modelTier = defaultTier,
            voicePreset = if (session.isCleaned) VoicePreset.PODCAST else VoicePreset.NATURAL,
            volumeBoostPercent = if (quickToolHint == "boost") 180 else 100,
            highPass80Hz = preferences.value.highPass80HzDefault,
            attenuationDb = if (session.isCleaned) session.attenuationDb else 0f,
            isCleanedReady = session.isCleaned,
            showFallbackBanner = !isTier1OnnxBundled,
            isLoadingMedia = true,
            activeQuickToolHint = quickToolHint,
        )

        _navEvents.tryEmit(StudioNavEvent.OpenEditor)

        viewModelScope.launch(Dispatchers.IO) {
            val origFile = File(session.originalWavPath)
            val origPcm = if (origFile.exists()) WavCodec.readWavAsFloatPcm(origFile).first else FloatArray(0)
            val cleanFile = session.cleanedWavPath?.let { File(it) }
            val cleanPcm = if (cleanFile != null && cleanFile.exists()) {
                WavCodec.readWavAsFloatPcm(cleanFile).first
            } else {
                origPcm
            }
            currentOriginalPcm = origPcm
            currentRawDenoisedPcm = cleanPcm
            abPlayer.loadBuffers(origPcm, cleanPcm)
            abPlayer.setListeningCleaned(session.isCleaned)
            abPlayer.setTrimRange(0f, 1f)
            _editorState.update { it.copy(isLoadingMedia = false) }
        }
    }

    fun importExternalMedia(uri: Uri, mediaTypeHint: MediaType? = null, quickToolHint: String? = null) {
        viewModelScope.launch {
            _editorState.update { it.copy(isLoadingMedia = true) }
            try {
                // Take persistable permission if available (OpenDocument)
                runCatching {
                    appContext.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                val session = repository.importMediaUri(uri, mediaTypeHint)
                openSessionInEditor(session, quickToolHint)
            } catch (t: Throwable) {
                _editorState.update { it.copy(isLoadingMedia = false) }
                _navEvents.tryEmit(StudioNavEvent.ShowMessage(t.message ?: "Unable to import selected file"))
            }
        }
    }

    fun stopRecordingAndOpenCleaner() {
        viewModelScope.launch {
            val takeNum = recorderState.value.takeNumber
            val file = recorder.stopRecording()
            if (file != null && file.exists()) {
                val session = repository.createSessionFromRecordedWav(file, takeNum)
                openSessionInEditor(session)
            } else {
                _navEvents.tryEmit(StudioNavEvent.ShowMessage("Record at least a moment of audio first"))
            }
        }
    }

    fun togglePlaySessionFromHome(session: StudioSessionItem) {
        if (_playingHomeSessionId.value == session.id && abPlayer.state.value.isPlaying) {
            abPlayer.pause()
            _playingHomeSessionId.value = null
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val targetPath = if (session.isCleaned && session.cleanedWavPath != null) {
                session.cleanedWavPath
            } else {
                session.originalWavPath
            }
            val file = File(targetPath)
            if (file.exists()) {
                val (pcm, _) = WavCodec.readWavAsFloatPcm(file)
                abPlayer.loadBuffers(pcm, pcm)
                abPlayer.setListeningCleaned(true)
                abPlayer.setTrimRange(0f, 1f)
                abPlayer.play()
                _playingHomeSessionId.value = session.id
            }
        }
    }

    fun shareSessionFromHome(session: StudioSessionItem) {
        val filePath = session.exportedFilePath ?: session.cleanedWavPath ?: session.originalWavPath
        val file = File(filePath)
        if (!file.exists()) {
            _navEvents.tryEmit(StudioNavEvent.ShowMessage("Audio file not ready to share yet"))
            return
        }
        val mime = when {
            file.name.endsWith(".mp4", true) -> "video/mp4"
            file.name.endsWith(".m4a", true) -> "audio/mp4"
            else -> "audio/wav"
        }
        val intent = mediaPipeline.buildShareIntent(file, mime)
        _navEvents.tryEmit(StudioNavEvent.LaunchShareIntent(intent))
    }

    // --- Editor Controls ---

    fun updateTrimRange(startFrac: Float, endFrac: Float) {
        val safeStart = startFrac.coerceIn(0f, 0.90f)
        val safeEnd = endFrac.coerceIn(safeStart + 0.08f, 1f)
        _editorState.update { it.copy(trimStartFrac = safeStart, trimEndFrac = safeEnd) }
        abPlayer.setTrimRange(safeStart, safeEnd)
    }

    fun setNoiseReductionStrength(strength: Float) {
        val clamped = strength.coerceIn(0f, 1f)
        _editorState.update { it.copy(denoiseStrength = clamped, denoiseEnabled = clamped > 0.01f) }
        rebuildLivePolishedPreview()
    }

    fun setEditorModelTier(tier: ModelTier) {
        if (tier == ModelTier.PRO && !deviceCapabilities.isTier2Eligible) {
            _navEvents.tryEmit(StudioNavEvent.ShowMessage("Heavy Noise requires ARM64 and >= 3.5 GB RAM"))
            return
        }
        _editorState.update { it.copy(modelTier = tier) }
    }

    fun setVoicePreset(preset: VoicePreset) {
        _editorState.update { it.copy(voicePreset = preset) }
        rebuildLivePolishedPreview()
    }

    fun setVolumeBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(100, 300)
        _editorState.update { it.copy(volumeBoostPercent = clamped) }
        rebuildLivePolishedPreview()
    }

    fun resetEditorControls() {
        _editorState.update {
            it.copy(
                trimStartFrac = 0f,
                trimEndFrac = 1f,
                denoiseEnabled = true,
                denoiseStrength = 0.85f,
                voicePreset = VoicePreset.NATURAL,
                volumeBoostPercent = 100,
                highPass80Hz = preferences.value.highPass80HzDefault,
            )
        }
        abPlayer.setTrimRange(0f, 1f)
        rebuildLivePolishedPreview()
    }

    fun setAbMode(cleaned: Boolean) {
        abPlayer.setListeningCleaned(cleaned)
    }

    fun seekPlayhead(fraction: Float) {
        abPlayer.seekToFraction(fraction)
    }

    fun toggleEditorPlayback() {
        _playingHomeSessionId.value = null
        abPlayer.togglePlayPause()
    }

    private fun rebuildLivePolishedPreview() {
        val state = _editorState.value
        if (!state.isCleanedReady || currentOriginalPcm.isEmpty() || currentRawDenoisedPcm.isEmpty()) return
        previewUpdateJob?.cancel()
        previewUpdateJob = viewModelScope.launch(Dispatchers.Default) {
            _editorState.update { it.copy(isUpdatingPreview = true) }
            val hpfOrig = if (state.highPass80Hz) {
                BiquadFilter.butterworthHighPass(80.0, AudioConstants.SAMPLE_RATE).processBuffer(currentOriginalPcm)
            } else {
                currentOriginalPcm
            }
            val polished = VoicePolishProcessor.process(
                originalAligned = hpfOrig,
                denoised = currentRawDenoisedPcm,
                denoiseEnabled = state.denoiseEnabled,
                denoiseStrength = state.denoiseStrength,
                preset = state.voicePreset,
                volumeBoostDb = state.volumeBoostDb,
            )
            abPlayer.updateCleanedBuffer(polished)
            val bars = AudioMetrics.extractWaveformBars(polished, 60)
            _editorState.update { ed ->
                ed.copy(
                    isUpdatingPreview = false,
                    session = ed.session?.copy(waveformCleaned = bars),
                )
            }
        }
    }

    fun buildCurrentProcessRequest(): ProcessAudioRequest? {
        val ed = _editorState.value
        val session = ed.session ?: return null
        val trimUs = if (ed.trimStartFrac > 0.005f || ed.trimEndFrac < 0.995f) {
            (ed.trimStartMs * 1000L)..(ed.trimEndMs * 1000L)
        } else {
            null
        }
        return ProcessAudioRequest(
            inputUri = Uri.parse(session.sourceUriString),
            mediaType = session.mediaType,
            trimRangeUs = trimUs,
            denoiseEnabled = ed.denoiseEnabled,
            denoiseStrength = ed.denoiseStrength,
            modelTier = ed.modelTier,
            highPass80Hz = ed.highPass80Hz,
            volumeBoostDb = ed.volumeBoostDb,
            voicePreset = ed.voicePreset,
            exportMode = _exportState.value.selectedMode,
        )
    }

    /**
     * Enqueues Foreground WorkManager CleaningWorker and navigates to Screen 4 (Cleaning in Progress).
     */
    fun startCleaningJob(navigateToExportAfter: Boolean = false) {
        val ed = _editorState.value
        val session = ed.session ?: return
        abPlayer.pause()

        val outputWav = repository.cleanedWavFileFor(session.id)
        CleaningProgressBus.reset(session.title, ed.modelTier)

        val request = OneTimeWorkRequestBuilder<CleaningWorker>()
            .setInputData(
                workDataOf(
                    CleaningWorker.KEY_INPUT_WAV_PATH to session.originalWavPath,
                    CleaningWorker.KEY_OUTPUT_WAV_PATH to outputWav.absolutePath,
                    CleaningWorker.KEY_TITLE to session.title,
                    CleaningWorker.KEY_HIGH_PASS_80HZ to ed.highPass80Hz,
                    CleaningWorker.KEY_DENOISE_ENABLED to ed.denoiseEnabled,
                    CleaningWorker.KEY_DENOISE_STRENGTH to ed.denoiseStrength,
                    CleaningWorker.KEY_MODEL_TIER to ed.modelTier.name,
                    CleaningWorker.KEY_VOICE_PRESET to ed.voicePreset.name,
                    CleaningWorker.KEY_VOLUME_BOOST_DB to ed.volumeBoostDb,
                    CleaningWorker.KEY_TRIM_START_FRAC to ed.trimStartFrac,
                    CleaningWorker.KEY_TRIM_END_FRAC to ed.trimEndFrac,
                )
            )
            .build()

        activeWorkId = request.id
        workManager.enqueue(request)
        _navEvents.tryEmit(StudioNavEvent.OpenCleaning)

        workObserveJob?.cancel()
        workObserveJob = viewModelScope.launch {
            workManager.getWorkInfoByIdFlow(request.id).collect { info ->
                if (info == null) return@collect
                when (info.state) {
                    WorkInfo.State.SUCCEEDED -> {
                        val atten = info.outputData.getFloat(CleaningWorker.KEY_OUT_ATTENUATION_DB, -18.4f)
                        val usedFallback = info.outputData.getBoolean(CleaningWorker.KEY_OUT_USED_FALLBACK, !isTier1OnnxBundled)
                        onCleaningCompleted(session, outputWav, atten, usedFallback, navigateToExportAfter)
                    }
                    WorkInfo.State.CANCELLED -> {
                        _navEvents.tryEmit(StudioNavEvent.ShowMessage("Cleaning cancelled"))
                        _navEvents.tryEmit(StudioNavEvent.OpenEditor)
                    }
                    WorkInfo.State.FAILED -> {
                        _navEvents.tryEmit(StudioNavEvent.ShowMessage("Cleaning failed on this file"))
                        _navEvents.tryEmit(StudioNavEvent.OpenEditor)
                    }
                    else -> Unit
                }
            }
        }
    }

    fun cancelCleaningJob() {
        activeWorkId?.let { workManager.cancelWorkById(it) }
        activeWorkId = null
    }

    private suspend fun onCleaningCompleted(
        session: StudioSessionItem,
        outputWav: File,
        attenuationDb: Float,
        usedFallback: Boolean,
        navigateToExportAfter: Boolean,
    ) {
        val cleanedPcm = withContext(Dispatchers.IO) {
            if (outputWav.exists()) WavCodec.readWavAsFloatPcm(outputWav).first else FloatArray(0)
        }
        currentRawDenoisedPcm = cleanedPcm
        val cleanBars = AudioMetrics.extractWaveformBars(cleanedPcm, 60)
        val updatedSession = session.copy(
            cleanedWavPath = outputWav.absolutePath,
            isCleaned = true,
            attenuationDb = attenuationDb,
            waveformCleaned = cleanBars,
        )
        repository.upsertSession(updatedSession)
        abPlayer.loadBuffers(currentOriginalPcm, cleanedPcm)
        abPlayer.setListeningCleaned(true)
        abPlayer.setTrimRange(_editorState.value.trimStartFrac, _editorState.value.trimEndFrac)

        _editorState.update {
            it.copy(
                session = updatedSession,
                attenuationDb = attenuationDb,
                isCleanedReady = true,
                showFallbackBanner = usedFallback,
            )
        }
        refreshCacheSize()

        if (navigateToExportAfter) {
            _navEvents.tryEmit(StudioNavEvent.OpenExport)
        } else {
            _navEvents.tryEmit(StudioNavEvent.OpenEditor)
        }
    }

    // --- Export & Share ---

    fun openExportScreen() {
        val ed = _editorState.value
        val session = ed.session ?: return
        abPlayer.pause()

        if (!ed.isCleanedReady) {
            startCleaningJob(navigateToExportAfter = true)
            return
        }

        val defaultMode = if (session.mediaType == MediaType.VIDEO) {
            if (ed.activeQuickToolHint == "extract") ExportMode.EXTRACT_AUDIO_M4A
            else ExportMode.VIDEO_MP4_REMUX
        } else {
            runCatching { ExportMode.valueOf(preferences.value.defaultExportModeName) }
                .getOrDefault(ExportMode.AUDIO_M4A)
                .let { if (it == ExportMode.VIDEO_MP4_REMUX) ExportMode.AUDIO_M4A else it }
        }
        _exportState.value = ExportUiState(selectedMode = defaultMode)
        _navEvents.tryEmit(StudioNavEvent.OpenExport)
    }

    fun selectExportMode(mode: ExportMode) {
        _exportState.update { it.copy(selectedMode = mode, lastSavedMessage = null, errorMessage = null) }
    }

    fun exportAndSave(shareAfter: Boolean = false) {
        val ed = _editorState.value
        val session = ed.session ?: return
        val mode = _exportState.value.selectedMode

        viewModelScope.launch {
            _exportState.update { it.copy(isExporting = true, errorMessage = null, lastSavedMessage = null) }
            try {
                val exportedFile = withContext(Dispatchers.IO) {
                    val baseOrig = currentOriginalPcm
                    val baseClean = if (currentRawDenoisedPcm.isNotEmpty()) currentRawDenoisedPcm else baseOrig
                    val total = baseOrig.size
                    val startSample = (ed.trimStartFrac * total).toInt().coerceIn(0, total)
                    val endSample = (ed.trimEndFrac * total).toInt().coerceIn(startSample, total)
                    val slicedOrig = baseOrig.copyOfRange(startSample, endSample)
                    val slicedClean = baseClean.copyOfRange(startSample.coerceAtMost(baseClean.size), endSample.coerceAtMost(baseClean.size))

                    val hpfOrig = if (ed.highPass80Hz) {
                        BiquadFilter.butterworthHighPass(80.0, AudioConstants.SAMPLE_RATE).processBuffer(slicedOrig)
                    } else {
                        slicedOrig
                    }
                    val finalPcm = VoicePolishProcessor.process(
                        originalAligned = hpfOrig,
                        denoised = slicedClean,
                        denoiseEnabled = ed.denoiseEnabled,
                        denoiseStrength = ed.denoiseStrength,
                        preset = ed.voicePreset,
                        volumeBoostDb = ed.volumeBoostDb,
                    )

                    val outFile = repository.exportOutputFileFor(session.id, mode.extension)
                    when (mode) {
                        ExportMode.AUDIO_WAV -> {
                            WavCodec.writeFloatPcmAsWav(finalPcm, outFile, AudioConstants.SAMPLE_RATE)
                            outFile
                        }
                        ExportMode.AUDIO_M4A, ExportMode.EXTRACT_AUDIO_M4A -> {
                            mediaPipeline.encodePcmToM4a(finalPcm, outFile)
                        }
                        ExportMode.VIDEO_MP4_REMUX -> {
                            val srcUri = Uri.parse(session.sourceUriString)
                            val isRealVideo = session.mediaType == MediaType.VIDEO &&
                                !session.sourceUriString.endsWith(".wav", true)
                            if (isRealVideo) {
                                val trimUs = if (ed.trimStartFrac > 0.005f || ed.trimEndFrac < 0.995f) {
                                    (ed.trimStartMs * 1000L)..(ed.trimEndMs * 1000L)
                                } else null
                                mediaPipeline.remuxVideoWithCleanedAudio(srcUri, finalPcm, outFile, trimUs)
                            } else {
                                // Starter demo vlog has synthetic WAV source -> export clean M4A container
                                mediaPipeline.encodePcmToM4a(finalPcm, outFile)
                            }
                        }
                    }
                }

                repository.upsertSession(session.copy(exportedFilePath = exportedFile.absolutePath))
                refreshCacheSize()

                if (shareAfter) {
                    val intent = mediaPipeline.buildShareIntent(exportedFile, mode.mimeType)
                    _exportState.update { it.copy(isExporting = false, lastExportedFile = exportedFile) }
                    _navEvents.tryEmit(StudioNavEvent.LaunchShareIntent(intent))
                } else {
                    val savedUri = mediaPipeline.saveToMediaStore(exportedFile, session.title, mode)
                    val destFolder = if (mode == ExportMode.VIDEO_MP4_REMUX) "Movies / Hush Studio" else "Music / Hush Studio"
                    val msg = if (savedUri != null) "Saved to $destFolder" else "Exported locally to Studio Library"
                    _exportState.update {
                        it.copy(
                            isExporting = false,
                            lastExportedFile = exportedFile,
                            lastSavedMessage = msg,
                        )
                    }
                    _navEvents.tryEmit(StudioNavEvent.ShowMessage(msg))
                }
            } catch (t: Throwable) {
                _exportState.update {
                    it.copy(
                        isExporting = false,
                        errorMessage = t.message ?: "Export failed",
                    )
                }
            }
        }
    }

    fun isTier2ModelReady(): Boolean = MossFormer2OnnxDenoiser(appContext).isModelAvailable

    override fun onCleared() {
        super.onCleared()
        recorder.release()
        abPlayer.stop()
    }
}
