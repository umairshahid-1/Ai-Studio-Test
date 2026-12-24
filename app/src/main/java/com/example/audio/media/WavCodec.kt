package com.example.audio.media

import com.example.audio.dsp.AudioConstants
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Standard RIFF/WAVE PCM16 mono 48 kHz codec for lossless intermediate buffers,
 * live studio recording, and lossless WAV export.
 */
object WavCodec {

    fun writeFloatPcmAsWav(
        samples: FloatArray,
        outputFile: File,
        sampleRate: Int = AudioConstants.SAMPLE_RATE,
        channels: Int = 1,
    ) {
        outputFile.parentFile?.mkdirs()
        val dataSize = samples.size * 2 * channels
        val header = buildWavHeader(dataSize, sampleRate, channels, bitsPerSample = 16)

        BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { out ->
            out.write(header)
            val chunk = ByteArray(8192)
            var offset = 0
            while (offset < samples.size) {
                var bytePos = 0
                while (offset < samples.size && bytePos + 1 < chunk.size) {
                    val s = (samples[offset].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    chunk[bytePos++] = (s.toInt() and 0xFF).toByte()
                    chunk[bytePos++] = ((s.toInt() ushr 8) and 0xFF).toByte()
                    offset++
                }
                out.write(chunk, 0, bytePos)
            }
            out.flush()
        }
    }

    fun readWavAsFloatPcm(wavFile: File): Pair<FloatArray, Int> {
        BufferedInputStream(FileInputStream(wavFile), 64 * 1024).use { input ->
            val header = ByteArray(44)
            val readHeader = input.read(header)
            if (readHeader < 44) return Pair(FloatArray(0), AudioConstants.SAMPLE_RATE)

            val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val channels = bb.getShort(22).toInt().coerceAtLeast(1)
            val sampleRate = bb.getInt(24).coerceAtLeast(8000)
            val bitsPerSample = bb.getShort(34).toInt().coerceAtLeast(16)

            // Locate "data" chunk cleanly in case of extended RIFF headers
            val allBytes = wavFile.readBytes()
            var dataOffset = 12
            var dataSize = 0
            while (dataOffset + 8 <= allBytes.size) {
                val chunkId = String(allBytes, dataOffset, 4, Charsets.US_ASCII)
                val chunkSize = ByteBuffer.wrap(allBytes, dataOffset + 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int
                if (chunkId == "data") {
                    dataOffset += 8
                    dataSize = chunkSize.coerceAtMost(allBytes.size - dataOffset)
                    break
                }
                dataOffset += 8 + chunkSize
            }

            if (dataSize <= 0 || bitsPerSample != 16) {
                return Pair(FloatArray(0), sampleRate)
            }

            val totalFrames = dataSize / (2 * channels)
            val out = FloatArray(totalFrames)
            val dataBuf = ByteBuffer.wrap(allBytes, dataOffset, dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (f in 0 until totalFrames) {
                var sum = 0f
                for (c in 0 until channels) {
                    sum += dataBuf.short / 32768f
                }
                out[f] = sum / channels
            }
            return Pair(out, sampleRate)
        }
    }

    fun buildWavHeader(
        pcmDataBytes: Int,
        sampleRate: Int = AudioConstants.SAMPLE_RATE,
        channels: Int = 1,
        bitsPerSample: Int = 16,
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val riffChunkSize = 36 + pcmDataBytes
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(riffChunkSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM fmt chunk size
        buf.putShort(1) // PCM format
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(byteRate)
        buf.putShort(blockAlign)
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(pcmDataBytes)
        return buf.array()
    }

    fun finalizeWavHeader(wavFile: File, pcmDataBytes: Int, sampleRate: Int = AudioConstants.SAMPLE_RATE) {
        RandomAccessFile(wavFile, "rw").use { raf ->
            raf.seek(0)
            raf.write(buildWavHeader(pcmDataBytes, sampleRate, channels = 1, bitsPerSample = 16))
        }
    }
}
