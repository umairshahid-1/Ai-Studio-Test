package com.example.ui.navigation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.model.ExportMode
import com.example.model.MediaType
import com.example.ui.StudioNavEvent
import com.example.ui.StudioViewModel
import com.example.ui.components.StudioDockTab
import com.example.ui.screens.CleaningProgressScreen
import com.example.ui.screens.ExportShareScreen
import com.example.ui.screens.HomeStudioScreen
import com.example.ui.screens.LiveRecorderScreen
import com.example.ui.screens.OfflineEnginesSettingsScreen
import com.example.ui.screens.StudioCleanerEditorScreen
import kotlinx.serialization.Serializable

@Serializable data object RouteHome
@Serializable data object RouteLibrary
@Serializable data object RouteRecorder
@Serializable data object RouteEditor
@Serializable data object RouteCleaning
@Serializable data object RouteExport
@Serializable data object RouteSettings

@Composable
fun HushStudioApp(
    viewModel: StudioViewModel,
    incomingSharedUri: Uri?,
    onConsumedSharedUri: () -> Unit,
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val recorderState by viewModel.recorderState.collectAsStateWithLifecycle()
    val editorState by viewModel.editorState.collectAsStateWithLifecycle()
    val playbackState by viewModel.abPlaybackState.collectAsStateWithLifecycle()
    val cleaningProgress by viewModel.cleaningProgress.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val tier2DownloadState by viewModel.tier2DownloadState.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val playingHomeSessionId by viewModel.playingHomeSessionId.collectAsStateWithLifecycle()

    var pendingQuickTool by remember { mutableStateOf<String?>(null) }
    var pendingMediaTypeHint by remember { mutableStateOf<MediaType?>(null) }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importExternalMedia(uri, pendingMediaTypeHint, pendingQuickTool)
        }
        pendingQuickTool = null
        pendingMediaTypeHint = null
    }

    LaunchedEffect(incomingSharedUri) {
        if (incomingSharedUri != null) {
            viewModel.importExternalMedia(incomingSharedUri)
            onConsumedSharedUri()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navEvents.collect { event ->
            when (event) {
                StudioNavEvent.OpenEditor -> {
                    navController.navigate(RouteEditor) {
                        popUpTo(RouteHome) { inclusive = false }
                        launchSingleTop = true
                    }
                }
                StudioNavEvent.OpenCleaning -> {
                    navController.navigate(RouteCleaning) {
                        launchSingleTop = true
                    }
                }
                StudioNavEvent.OpenExport -> {
                    navController.navigate(RouteExport) {
                        popUpTo(RouteEditor) { inclusive = false }
                        launchSingleTop = true
                    }
                }
                is StudioNavEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is StudioNavEvent.LaunchShareIntent -> {
                    runCatching { context.startActivity(event.intent) }
                }
            }
        }
    }

    val navigateToDockTab: (StudioDockTab) -> Unit = { tab ->
        val dest: Any = when (tab) {
            StudioDockTab.STUDIO -> RouteHome
            StudioDockTab.LIBRARY -> RouteLibrary
            StudioDockTab.ENGINES -> RouteSettings
        }
        navController.navigate(dest) {
            popUpTo(RouteHome) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val launchImportAudio: (String?) -> Unit = { hint ->
        pendingMediaTypeHint = MediaType.AUDIO
        pendingQuickTool = hint
        documentPickerLauncher.launch(arrayOf("audio/*"))
    }

    val launchImportVideo: (String?) -> Unit = { hint ->
        pendingMediaTypeHint = MediaType.VIDEO
        pendingQuickTool = hint
        documentPickerLauncher.launch(arrayOf("video/*"))
    }

    val launchImportAny: (String?) -> Unit = { hint ->
        pendingMediaTypeHint = null
        pendingQuickTool = hint
        documentPickerLauncher.launch(arrayOf("audio/*", "video/*"))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = RouteHome,
            enterTransition = { fadeIn() },
            exitTransition = { fadeOut() },
        ) {
            composable<RouteHome> {
                HomeStudioScreen(
                    sessions = sessions,
                    playingSessionId = playingHomeSessionId,
                    isPlaying = playbackState.isPlaying,
                    showLibraryOnly = false,
                    onSelectDockTab = navigateToDockTab,
                    onOpenSettings = { navigateToDockTab(StudioDockTab.ENGINES) },
                    onStartRecord = { navController.navigate(RouteRecorder) },
                    onImportAudio = { launchImportAudio(null) },
                    onImportVideo = { launchImportVideo(null) },
                    onQuickToolTrim = { launchImportAny("trim") },
                    onQuickToolBoost = { launchImportAny("boost") },
                    onQuickToolExtract = { launchImportVideo("extract") },
                    onOpenSession = { viewModel.openSessionInEditor(it) },
                    onPlaySession = { viewModel.togglePlaySessionFromHome(it) },
                    onShareSession = { viewModel.shareSessionFromHome(it) },
                )
            }

            composable<RouteLibrary> {
                HomeStudioScreen(
                    sessions = sessions,
                    playingSessionId = playingHomeSessionId,
                    isPlaying = playbackState.isPlaying,
                    showLibraryOnly = true,
                    onSelectDockTab = navigateToDockTab,
                    onOpenSettings = { navigateToDockTab(StudioDockTab.ENGINES) },
                    onStartRecord = { navController.navigate(RouteRecorder) },
                    onImportAudio = { launchImportAudio(null) },
                    onImportVideo = { launchImportVideo(null) },
                    onQuickToolTrim = { launchImportAny("trim") },
                    onQuickToolBoost = { launchImportAny("boost") },
                    onQuickToolExtract = { launchImportVideo("extract") },
                    onOpenSession = { viewModel.openSessionInEditor(it) },
                    onPlaySession = { viewModel.togglePlaySessionFromHome(it) },
                    onShareSession = { viewModel.shareSessionFromHome(it) },
                )
            }

            composable<RouteRecorder> {
                LiveRecorderScreen(
                    state = recorderState,
                    onBack = {
                        viewModel.recorder.release()
                        navController.popBackStack()
                    },
                    onStartRecording = { viewModel.recorder.startRecording() },
                    onTogglePause = { viewModel.recorder.togglePause() },
                    onAddMarker = { viewModel.recorder.addMarker() },
                    onToggleWindFilter = { viewModel.recorder.setWindFilterEnabled(it) },
                    onStopAndOpenCleaner = { viewModel.stopRecordingAndOpenCleaner() },
                )
            }

            composable<RouteEditor> {
                StudioCleanerEditorScreen(
                    editorState = editorState,
                    playbackState = playbackState,
                    isTier2Eligible = viewModel.deviceCapabilities.isTier2Eligible,
                    onBack = {
                        viewModel.abPlayer.pause()
                        navController.popBackStack()
                    },
                    onReset = { viewModel.resetEditorControls() },
                    onTrimChange = { s, e -> viewModel.updateTrimRange(s, e) },
                    onSeek = { viewModel.seekPlayhead(it) },
                    onSelectAbCleaned = { viewModel.setAbMode(it) },
                    onNoiseStrengthChange = { viewModel.setNoiseReductionStrength(it) },
                    onSelectTier = { viewModel.setEditorModelTier(it) },
                    onSelectPreset = { viewModel.setVoicePreset(it) },
                    onVolumeBoostChange = { viewModel.setVolumeBoostPercent(it) },
                    onTogglePlay = { viewModel.toggleEditorPlayback() },
                    onCleanNow = { viewModel.startCleaningJob(navigateToExportAfter = false) },
                    onExport = { viewModel.openExportScreen() },
                )
            }

            composable<RouteCleaning> {
                CleaningProgressScreen(
                    progressState = cleaningProgress,
                    onCancel = { viewModel.cancelCleaningJob() },
                )
            }

            composable<RouteExport> {
                ExportShareScreen(
                    editorState = editorState,
                    exportState = exportState,
                    onBack = { navController.popBackStack() },
                    onSelectMode = { viewModel.selectExportMode(it) },
                    onSave = { viewModel.exportAndSave(shareAfter = false) },
                    onShare = { viewModel.exportAndSave(shareAfter = true) },
                )
            }

            composable<RouteSettings> {
                OfflineEnginesSettingsScreen(
                    capabilities = viewModel.deviceCapabilities,
                    isTier1OnnxBundled = viewModel.isTier1OnnxBundled,
                    tier2DownloadState = tier2DownloadState,
                    preferences = preferences,
                    cacheSizeBytes = cacheSizeBytes,
                    onSelectDockTab = navigateToDockTab,
                    onQuickRecord = { navController.navigate(RouteRecorder) },
                    onSelectActiveTier = { viewModel.setActiveModelTier(it) },
                    onDownloadTier2 = { viewModel.modelDownloadManager.startDownload() },
                    onCancelTier2Download = { viewModel.modelDownloadManager.cancelDownload() },
                    onDeleteTier2 = { viewModel.modelDownloadManager.deleteModel() },
                    onToggleWindFilter = { viewModel.toggleHighPass80HzDefault(it) },
                    onCycleDefaultExportMode = {
                        val current = runCatching { ExportMode.valueOf(preferences.defaultExportModeName) }
                            .getOrDefault(ExportMode.AUDIO_M4A)
                        val next = if (current == ExportMode.AUDIO_M4A) ExportMode.AUDIO_WAV else ExportMode.AUDIO_M4A
                        viewModel.setDefaultExportMode(next)
                    },
                    onClearCache = { viewModel.clearCache() },
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp),
        )
    }
}
