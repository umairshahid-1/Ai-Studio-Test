package com.example.audio.engine

import android.content.Context
import com.example.model.ModelDownloadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Manages on-demand downloading, resuming, SHA-256 checksum verification, and deletion
 * of the Tier 2 Heavy Noise Studio model (mossformer2_se_48k_int8.onnx).
 */
class ModelDownloadManager(
    private val context: Context,
    private val modelUrl: String = DEFAULT_MODEL_URL,
    private val expectedSha256: String? = null,
) {
    companion object {
        // Default Hugging Face / ClearerVoice-Studio ONNX release endpoint
        const val DEFAULT_MODEL_URL =
            "https://huggingface.co/alibabasglab/MossFormer2_SE_48K/resolve/main/mossformer2_se_48k_int8.onnx"
        const val APPROX_MODEL_SIZE_BYTES: Long = 98_880_000L // ~94.3 MB
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    private val targetFile: File
        get() = File(modelsDir, MossFormer2OnnxDenoiser.MODEL_FILE_NAME)

    private val partFile: File
        get() = File(modelsDir, "${MossFormer2OnnxDenoiser.MODEL_FILE_NAME}.part")

    private var activeJob: Job? = null

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    private fun initialState(): ModelDownloadState {
        val file = targetFile
        return if (file.exists() && file.length() > 1_000_000L) {
            ModelDownloadState.Ready(file.length())
        } else {
            ModelDownloadState.NotDownloaded
        }
    }

    fun refreshState() {
        if (activeJob?.isActive != true) {
            _state.value = initialState()
        }
    }

    fun startDownload() {
        if (activeJob?.isActive == true) return
        activeJob = scope.launch {
            try {
                val existingBytes = if (partFile.exists()) partFile.length() else 0L
                val reqBuilder = Request.Builder().url(modelUrl)
                if (existingBytes > 0L) {
                    reqBuilder.addHeader("Range", "bytes=$existingBytes-")
                }

                _state.value = ModelDownloadState.Downloading(
                    progress = (existingBytes.toFloat() / APPROX_MODEL_SIZE_BYTES).coerceIn(0f, 0.99f),
                    downloadedBytes = existingBytes,
                    totalBytes = APPROX_MODEL_SIZE_BYTES,
                )

                client.newCall(reqBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful && response.code != 206) {
                        _state.value = ModelDownloadState.Error(
                            "Download unavailable (HTTP ${response.code}). Check network or place ${MossFormer2OnnxDenoiser.MODEL_FILE_NAME} in app files/models/."
                        )
                        return@launch
                    }

                    val isPartial = response.code == 206
                    val append = isPartial && existingBytes > 0L
                    val body = response.body ?: run {
                        _state.value = ModelDownloadState.Error("Empty response from model host.")
                        return@launch
                    }

                    val contentLength = body.contentLength()
                    val totalBytes = when {
                        contentLength > 0L && append -> existingBytes + contentLength
                        contentLength > 0L -> contentLength
                        else -> APPROX_MODEL_SIZE_BYTES
                    }

                    var downloaded = if (append) existingBytes else 0L
                    val buffer = ByteArray(64 * 1024)
                    var lastEmit = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(partFile, append).use { output ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 120L) {
                                    lastEmit = now
                                    val progress = (downloaded.toFloat() / totalBytes.coerceAtLeast(1L)).coerceIn(0f, 1f)
                                    _state.value = ModelDownloadState.Downloading(
                                        progress = progress,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    _state.value = ModelDownloadState.Verifying
                    val sha = computeSha256(partFile)
                    if (expectedSha256 != null && !sha.equals(expectedSha256, ignoreCase = true)) {
                        partFile.delete()
                        _state.value = ModelDownloadState.Error("Checksum verification failed.")
                        return@launch
                    }

                    if (targetFile.exists()) targetFile.delete()
                    if (!partFile.renameTo(targetFile)) {
                        partFile.copyTo(targetFile, overwrite = true)
                        partFile.delete()
                    }
                    _state.value = ModelDownloadState.Ready(targetFile.length())
                }
            } catch (ce: CancellationException) {
                _state.value = initialState()
                throw ce
            } catch (t: Throwable) {
                _state.value = ModelDownloadState.Error(t.message ?: "Download interrupted.")
            }
        }
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
        _state.value = initialState()
    }

    fun deleteModel(): Boolean {
        cancelDownload()
        partFile.delete()
        val deleted = if (targetFile.exists()) targetFile.delete() else true
        _state.value = ModelDownloadState.NotDownloaded
        return deleted
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val r = fis.read(buf)
                if (r == -1) break
                digest.update(buf, 0, r)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
