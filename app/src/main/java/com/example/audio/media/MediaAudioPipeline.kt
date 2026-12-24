package com.example.audio.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.audio.dsp.AudioConstants
import com.example.model.ExportMode
import com.example.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.min

data class ExtractedMediaAudio(
    val pcm48kMono: FloatArray,
    val durationMs: Long,
    val title: String,
    val mediaType: MediaType,
    val resolutionLabel: String?,
    val thumbnailPath: String?,
)

/**
 * Native Android MediaExtractor + MediaCodec + MediaMuxer audio/video pipeline.
 * - Decodes WAV/MP3/M4A/AAC/OGG/OPUS/MP4/MOV/MKV/WEBM to 48 kHz mono Float32 PCM
 * - Encodes cleaned 48 kHz audio to M4A (AAC 192 kbps) or WAV (PCM16)
 * - Remuxes MP4 videos by copying the original video track untouched (ZERO re-encoding)
 * - Exports to MediaStore (Movies/Hush Studio or Music/Hush Studio) and creates share Intents
 */
class MediaAudioPipeline(private val context: Context) {

    suspend fun extractAudioTo48kMono(
        uri: Uri,
        mediaTypeHint: MediaType? = null,
        trimRangeUs: LongRange? = null,
    ): ExtractedMediaAudio = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        val displayName = queryDisplayName(uri) ?: "Studio_Import"
        val mime = context.contentResolver.getType(uri) ?: ""
        val detectedType = mediaTypeHint ?: if (
            mime.startsWith("video/") ||
            displayName.endsWith(".mp4", true) ||
            displayName.endsWith(".mov", true) ||
            displayName.endsWith(".mkv", true) ||
            displayName.endsWith(".webm", true)
        ) MediaType.VIDEO else MediaType.AUDIO

        var resolutionLabel: String? = null
        var thumbnailPath: String? = null
        var metaDurationMs = 0L

        if (detectedType == MediaType.VIDEO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                if (w != null && h != null) {
                    resolutionLabel = "${min(w, h)}p"
                }
                metaDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val bmp = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
                if (bmp != null) {
                    val thumbFile = File(File(context.cacheDir, "thumbs").apply { mkdirs() }, "thumb_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(thumbFile).use { fos ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 85, fos)
                    }
                    bmp.recycle()
                    thumbnailPath = thumbFile.absolutePath
                }
            } catch (_: Throwable) {
            } finally {
                try { retriever.release() } catch (_: Throwable) {}
            }
        }

        // Fast path for local file:// WAV
        if (uri.scheme == "file" && uri.path?.endsWith(".wav", true) == true) {
            val wavFile = File(uri.path!!)
            if (wavFile.exists()) {
                val (raw, sr) = WavCodec.readWavAsFloatPcm(wavFile)
                val resampled = if (sr != AudioConstants.SAMPLE_RATE) resampleLinear(raw, sr, AudioConstants.SAMPLE_RATE) else raw
                val trimmed = applyTrimSamples(resampled, trimRangeUs)
                val durMs = (trimmed.size * 1000L) / AudioConstants.SAMPLE_RATE
                return@withContext ExtractedMediaAudio(
                    pcm48kMono = trimmed,
                    durationMs = durMs,
                    title = displayName,
                    mediaType = detectedType,
                    resolutionLabel = resolutionLabel,
                    thumbnailPath = thumbnailPath,
                )
            }
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (trackMime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }

            if (audioTrackIndex == -1 || audioFormat == null) {
                throw IllegalStateException("No audio track found in selected file.")
            }

            extractor.selectTrack(audioTrackIndex)
            val startUs = trimRangeUs?.first ?: 0L
            val endUs = trimRangeUs?.last ?: Long.MAX_VALUE
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            val trackMime = audioFormat.getString(MediaFormat.KEY_MIME)!!
            var srcSampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var srcChannels = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(trackMime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            val chunks = ArrayList<FloatArray>(64)
            var totalSamples = 0
            var inputDone = false
            var outputDone = false
            // Cap decoded single-buffer clip to 15 minutes at 48kHz to prevent OOM on 2GB devices
            val maxSamplesCap = AudioConstants.SAMPLE_RATE * 60 * 15

            while (!outputDone) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        val pts = extractor.sampleTime
                        if (sampleSize < 0 || pts > endUs) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFormat = codec.outputFormat
                        if (newFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = newFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = newFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 && bufferInfo.presentationTimeUs >= startUs) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortCount = bufferInfo.size / 2
                            val frameCount = shortCount / srcChannels.coerceAtLeast(1)
                            val monoChunk = FloatArray(frameCount)
                            val ordered = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN)
                            for (f in 0 until frameCount) {
                                var sum = 0f
                                for (c in 0 until srcChannels.coerceAtLeast(1)) {
                                    sum += ordered.short / 32768f
                                }
                                monoChunk[f] = sum / srcChannels.coerceAtLeast(1)
                            }
                            chunks.add(monoChunk)
                            totalSamples += frameCount
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || totalSamples >= maxSamplesCap) {
                            outputDone = true
                        }
                    }
                }
            }

            val merged = FloatArray(totalSamples)
            var pos = 0
            for (c in chunks) {
                System.arraycopy(c, 0, merged, pos, c.size)
                pos += c.size
            }

            val pcm48k = if (srcSampleRate != AudioConstants.SAMPLE_RATE) {
                resampleLinear(merged, srcSampleRate, AudioConstants.SAMPLE_RATE)
            } else {
                merged
            }

            val durMs = if (pcm48k.isNotEmpty()) {
                (pcm48k.size * 1000L) / AudioConstants.SAMPLE_RATE
            } else {
                metaDurationMs
            }

            ExtractedMediaAudio(
                pcm48kMono = pcm48k,
                durationMs = durMs,
                title = displayName,
                mediaType = detectedType,
                resolutionLabel = resolutionLabel,
                thumbnailPath = thumbnailPath,
            )
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
        }
    }

    /**
     * Encodes 48 kHz mono Float32 PCM into a standalone M4A (AAC 192 kbps) file.
     */
    suspend fun encodePcmToM4a(
        pcm48kMono: FloatArray,
        outputFile: File,
        bitrate: Int = 192_000,
    ): File = withContext(Dispatchers.IO) {
        outputFile.parentFile?.mkdirs()
        val sampleRate = AudioConstants.SAMPLE_RATE
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var trackIndex = -1

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var sampleOffset = 0
            var inputDone = false
            var outputDone = false
            val samplesPerChunk = 1024

            while (!outputDone) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (sampleOffset >= pcm48kMono.size) {
                            encoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val count = min(samplesPerChunk, pcm48kMono.size - sampleOffset)
                            val ptsUs = (sampleOffset * 1_000_000L) / sampleRate
                            val bytes = ByteArray(count * 2)
                            var bp = 0
                            for (i in 0 until count) {
                                val s = (pcm48kMono[sampleOffset + i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                                bytes[bp++] = (s.toInt() and 0xFF).toByte()
                                bytes[bp++] = ((s.toInt() ushr 8) and 0xFF).toByte()
                            }
                            inBuf.put(bytes)
                            encoder.queueInputBuffer(inIdx, 0, bytes.size, ptsUs, 0)
                            sampleOffset += count
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && muxerStarted
                        ) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            outputFile
        } finally {
            try { encoder.stop() } catch (_: Throwable) {}
            try { encoder.release() } catch (_: Throwable) {}
            try { if (muxerStarted) muxer.stop() } catch (_: Throwable) {}
            try { muxer.release() } catch (_: Throwable) {}
        }
    }

    /**
     * Lossless video stream copy remuxer: copies the original video track untouched
     * (ZERO video re-encoding, preserving rotation & timestamps) and replaces audio
     * with the cleaned 48 kHz AAC track.
     */
    suspend fun remuxVideoWithCleanedAudio(
        sourceVideoUri: Uri,
        cleanedPcm48kMono: FloatArray,
        outputMp4File: File,
        trimRangeUs: LongRange? = null,
    ): File = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        val tempAacFile = File(context.cacheDir, "remux_clean_${System.currentTimeMillis()}.m4a")
        encodePcmToM4a(cleanedPcm48kMono, tempAacFile)

        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val muxer = MediaMuxer(outputMp4File.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false

        try {
            videoExtractor.setDataSource(context, sourceVideoUri, null)
            audioExtractor.setDataSource(tempAacFile.absolutePath)

            var srcVideoTrack = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    srcVideoTrack = i
                    videoFormat = fmt
                    break
                }
            }

            var srcAudioTrack = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    srcAudioTrack = i
                    audioFormat = fmt
                    break
                }
            }

            if (srcVideoTrack == -1 || videoFormat == null || srcAudioTrack == -1 || audioFormat == null) {
                throw IllegalStateException("Could not locate video and audio tracks for remuxing.")
            }

            // Preserve original orientation metadata
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, sourceVideoUri)
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
                if (rotation != null) muxer.setOrientationHint(rotation)
            } catch (_: Throwable) {
            } finally {
                try { retriever.release() } catch (_: Throwable) {}
            }

            val dstVideoTrack = muxer.addTrack(videoFormat)
            val dstAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()
            muxerStarted = true

            // 1. Copy video packets untouched (keyframe-aligned start if trimmed)
            videoExtractor.selectTrack(srcVideoTrack)
            val trimStartUs = trimRangeUs?.first ?: 0L
            val trimEndUs = trimRangeUs?.last ?: Long.MAX_VALUE
            if (trimStartUs > 0L) {
                videoExtractor.seekTo(trimStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val maxBufSize = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(512 * 1024)
            } else {
                1024 * 1024
            }
            val packetBuf = ByteBuffer.allocate(maxBufSize)
            val info = MediaCodec.BufferInfo()
            var firstVideoPtsUs = -1L

            while (true) {
                coroutineContext.ensureActive()
                val size = videoExtractor.readSampleData(packetBuf, 0)
                if (size < 0) break
                val pts = videoExtractor.sampleTime
                if (pts > trimEndUs) break
                if (firstVideoPtsUs < 0L) firstVideoPtsUs = pts
                info.offset = 0
                info.size = size
                info.presentationTimeUs = (pts - firstVideoPtsUs).coerceAtLeast(0L)
                info.flags = mapExtractorFlagsToCodecFlags(videoExtractor.sampleFlags)
                muxer.writeSampleData(dstVideoTrack, packetBuf, info)
                videoExtractor.advance()
            }

            // 2. Copy cleaned 48 kHz AAC packets
            audioExtractor.selectTrack(srcAudioTrack)
            val audioBuf = ByteBuffer.allocate(256 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                val size = audioExtractor.readSampleData(audioBuf, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = audioExtractor.sampleTime.coerceAtLeast(0L)
                info.flags = mapExtractorFlagsToCodecFlags(audioExtractor.sampleFlags)
                muxer.writeSampleData(dstAudioTrack, audioBuf, info)
                audioExtractor.advance()
            }

            outputMp4File
        } finally {
            try { videoExtractor.release() } catch (_: Throwable) {}
            try { audioExtractor.release() } catch (_: Throwable) {}
            try { if (muxerStarted) muxer.stop() } catch (_: Throwable) {}
            try { muxer.release() } catch (_: Throwable) {}
            tempAacFile.delete()
        }
    }

    /**
     * Saves an exported studio file into Android MediaStore (Movies/Hush Studio or Music/Hush Studio).
     */
    suspend fun saveToMediaStore(
        exportedFile: File,
        displayName: String,
        exportMode: ExportMode,
    ): Uri? = withContext(Dispatchers.IO) {
        val isVideo = exportMode == ExportMode.VIDEO_MP4_REMUX
        val collection = if (isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
        }

        val relativeDir = if (isVideo) {
            "${Environment.DIRECTORY_MOVIES}/Hush Studio"
        } else {
            "${Environment.DIRECTORY_MUSIC}/Hush Studio"
        }

        val safeBase = displayName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_\\- ]"), "_")
        val fileName = "${safeBase}_clean.${exportMode.extension}"

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, exportMode.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val itemUri = resolver.insert(collection, values) ?: return@withContext null
        try {
            resolver.openOutputStream(itemUri)?.use { out ->
                FileInputStream(exportedFile).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(itemUri, done, null, null)
            }
            itemUri
        } catch (_: Throwable) {
            resolver.delete(itemUri, null, null)
            null
        }
    }

    fun buildShareIntent(file: File, mimeType: String): Intent {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share from Hush Studio")
    }

    private fun queryDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Throwable) {
            uri.lastPathSegment
        }
    }

    private fun applyTrimSamples(pcm: FloatArray, trimRangeUs: LongRange?): FloatArray {
        if (trimRangeUs == null) return pcm
        val start = ((trimRangeUs.first * AudioConstants.SAMPLE_RATE) / 1_000_000L).toInt().coerceIn(0, pcm.size)
        val end = ((trimRangeUs.last * AudioConstants.SAMPLE_RATE) / 1_000_000L).toInt().coerceIn(start, pcm.size)
        return pcm.copyOfRange(start, end)
    }

    private fun mapExtractorFlagsToCodecFlags(sampleFlags: Int): Int {
        var flags = 0
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        return flags
    }

    companion object {
        fun resampleLinear(input: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
            if (input.isEmpty() || srcRate == dstRate || srcRate <= 0) return input
            val ratio = srcRate.toDouble() / dstRate.toDouble()
            val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
            val out = FloatArray(outLen)
            for (i in 0 until outLen) {
                val srcPos = i * ratio
                val idx = srcPos.toInt()
                val frac = (srcPos - idx).toFloat()
                val s0 = input[idx.coerceIn(0, input.lastIndex)]
                val s1 = input[(idx + 1).coerceIn(0, input.lastIndex)]
                out[i] = s0 + (s1 - s0) * frac
            }
            return out
        }
    }
}
