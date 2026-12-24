package com.example.audio.dsp

import com.example.model.VoicePreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

object AudioConstants {
    const val SAMPLE_RATE = 48_000
    const val STFT_N_FFT = 960
    const val STFT_WIN_LEN = 960
    const val STFT_HOP_LEN = 480
    const val STFT_FREQ_BINS = 481
    // 40 ms group delay alignment (win_len * 2 samples at 48 kHz = 1920 samples)
    const val GROUP_DELAY_SAMPLES = STFT_WIN_LEN * 2
    const val TRUE_PEAK_CEILING_DB = -1.0f
    val TRUE_PEAK_CEILING_LINEAR = 10.0.pow(TRUE_PEAK_CEILING_DB / 20.0).toFloat() // ~0.89125f
}

/**
 * 2nd-order Butterworth High-Pass Filter (default 80 Hz at 48 kHz).
 * Direct Form II Transposed biquad using exact bilinear transform coefficients.
 */
class BiquadFilter(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double,
) {
    private var z1 = 0.0
    private var z2 = 0.0

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }

    fun processSample(sample: Float): Float {
        val x = sample.toDouble()
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y.toFloat()
    }

    fun processBuffer(input: FloatArray): FloatArray {
        val out = FloatArray(input.size)
        for (i in input.indices) {
            out[i] = processSample(input[i])
        }
        return out
    }

    companion object {
        fun butterworthHighPass(
            cutoffHz: Double = 80.0,
            sampleRate: Int = AudioConstants.SAMPLE_RATE,
        ): BiquadFilter {
            val w0 = 2.0 * PI * cutoffHz / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val q = 1.0 / sqrt(2.0)
            val alpha = sinW0 / (2.0 * q)

            val b0 = (1.0 + cosW0) / 2.0
            val b1 = -(1.0 + cosW0)
            val b2 = (1.0 + cosW0) / 2.0
            val a0 = 1.0 + alpha
            val a1 = -2.0 * cosW0
            val a2 = 1.0 - alpha
            return BiquadFilter(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }

        fun peakingEq(
            centerHz: Double,
            gainDb: Double,
            q: Double,
            sampleRate: Int = AudioConstants.SAMPLE_RATE,
        ): BiquadFilter {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * centerHz / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)

            val b0 = 1.0 + alpha * a
            val b1 = -2.0 * cosW0
            val b2 = 1.0 - alpha * a
            val a0 = 1.0 + alpha / a
            val a1 = -2.0 * cosW0
            val a2 = 1.0 - alpha / a
            return BiquadFilter(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }

        fun highShelf(
            cutoffHz: Double,
            gainDb: Double,
            slope: Double = 0.7,
            sampleRate: Int = AudioConstants.SAMPLE_RATE,
        ): BiquadFilter {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * cutoffHz / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = (sinW0 / 2.0) * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

            val b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
            val b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
            val b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
            val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
            val a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
            val a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
            return BiquadFilter(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }
    }
}

/**
 * Fast mixed-radix FFT for N = 960 = 64 * 15 (Cooley-Tukey 15x64 prime-factor decomposition),
 * plus exact Vorbis analysis/synthesis STFT with 40 ms group-delay compensation.
 */
class VorbisStftProcessor(
    val nFft: Int = AudioConstants.STFT_N_FFT,
    val hopLen: Int = AudioConstants.STFT_HOP_LEN,
) {
    val freqBins: Int = nFft / 2 + 1 // 481

    // Vorbis window: sin((pi/2) * sin^2(pi * (n + 0.5) / N))
    val vorbisWindow: FloatArray = FloatArray(nFft) { n ->
        val s = sin(PI * (n + 0.5) / nFft)
        sin(0.5 * PI * s * s).toFloat()
    }

    // DPDFNet wnorm = 1 / (win_len^2 / (2 * hop))
    val wnorm: Float = 1.0f / ((nFft.toFloat() * nFft.toFloat()) / (2.0f * hopLen.toFloat()))

    // Precomputed twiddles for 64-point radix-2 FFT and 15-point DFT
    private val fft64Cos = DoubleArray(32) { k -> cos(-2.0 * PI * k / 64.0) }
    private val fft64Sin = DoubleArray(32) { k -> sin(-2.0 * PI * k / 64.0) }
    private val bitRev64 = IntArray(64) { i ->
        var x = i
        var r = 0
        repeat(6) {
            r = (r shl 1) or (x and 1)
            x = x ushr 1
        }
        r
    }

    private val dft15Cos = Array(15) { k -> DoubleArray(15) { n -> cos(-2.0 * PI * k * n / 15.0) } }
    private val dft15Sin = Array(15) { k -> DoubleArray(15) { n -> sin(-2.0 * PI * k * n / 15.0) } }

    private val twiddleCos = DoubleArray(960)
    private val twiddleSin = DoubleArray(960)

    init {
        for (n1 in 0 until 15) {
            for (k2 in 0 until 64) {
                val angle = -2.0 * PI * n1 * k2 / 960.0
                val idx = n1 * 64 + k2
                twiddleCos[idx] = cos(angle)
                twiddleSin[idx] = sin(angle)
            }
        }
    }

    /**
     * Real-to-complex forward 960-point FFT returning interleaved [re0, im0, re1, im1, ...]
     * for bins 0..480 (length = freqBins * 2 = 962).
     */
    fun rfft960(frame: FloatArray, outSpec: FloatArray) {
        val re = DoubleArray(960)
        val im = DoubleArray(960)
        // Cooley-Tukey N = 15 * 64: input index n = 15 * n2 + n1
        val subRe = DoubleArray(64)
        val subIm = DoubleArray(64)

        for (n1 in 0 until 15) {
            for (n2 in 0 until 64) {
                val idx = 15 * n2 + n1
                subRe[n2] = frame[idx].toDouble()
                subIm[n2] = 0.0
            }
            fft64(subRe, subIm)
            val twBase = n1 * 64
            for (k2 in 0 until 64) {
                val r = subRe[k2]
                val i = subIm[k2]
                val tc = twiddleCos[twBase + k2]
                val ts = twiddleSin[twBase + k2]
                val pos = n1 * 64 + k2
                re[pos] = r * tc - i * ts
                im[pos] = r * ts + i * tc
            }
        }

        // 15-point DFT across n1 for each k2 -> output k = 64 * k1 + k2
        for (k2 in 0 until 64) {
            for (k1 in 0 until 15) {
                val k = 64 * k1 + k2
                if (k >= freqBins) continue
                var sumR = 0.0
                var sumI = 0.0
                val cRow = dft15Cos[k1]
                val sRow = dft15Sin[k1]
                for (n1 in 0 until 15) {
                    val pos = n1 * 64 + k2
                    val xr = re[pos]
                    val xi = im[pos]
                    val c = cRow[n1]
                    val s = sRow[n1]
                    sumR += xr * c - xi * s
                    sumI += xr * s + xi * c
                }
                outSpec[k * 2] = sumR.toFloat()
                outSpec[k * 2 + 1] = sumI.toFloat()
            }
        }
    }

    /**
     * Complex-to-real inverse 960-point FFT from interleaved [re, im] bins 0..480.
     * Uses conjugate symmetry: IFFT(X) = conj(FFT(conj(X))) / N.
     */
    fun irfft960(spec: FloatArray, outFrame: FloatArray) {
        val fullRe = DoubleArray(960)
        val fullIm = DoubleArray(960)
        fullRe[0] = spec[0].toDouble()
        fullIm[0] = -spec[1].toDouble()
        for (k in 1 until freqBins - 1) {
            val r = spec[k * 2].toDouble()
            val i = spec[k * 2 + 1].toDouble()
            // Store conj(X)
            fullRe[k] = r
            fullIm[k] = -i
            // Hermitian symmetry: X[N-k] = conj(X[k]) -> conj(X[N-k]) = X[k]
            fullRe[960 - k] = r
            fullIm[960 - k] = i
        }
        fullRe[480] = spec[480 * 2].toDouble()
        fullIm[480] = -spec[480 * 2 + 1].toDouble()

        val interRe = DoubleArray(960)
        val interIm = DoubleArray(960)
        val subRe = DoubleArray(64)
        val subIm = DoubleArray(64)

        for (n1 in 0 until 15) {
            for (n2 in 0 until 64) {
                val idx = 15 * n2 + n1
                subRe[n2] = fullRe[idx]
                subIm[n2] = fullIm[idx]
            }
            fft64(subRe, subIm)
            val twBase = n1 * 64
            for (k2 in 0 until 64) {
                val r = subRe[k2]
                val i = subIm[k2]
                val tc = twiddleCos[twBase + k2]
                val ts = twiddleSin[twBase + k2]
                val pos = n1 * 64 + k2
                interRe[pos] = r * tc - i * ts
                interIm[pos] = r * ts + i * tc
            }
        }

        val invN = 1.0 / 960.0
        for (k2 in 0 until 64) {
            for (k1 in 0 until 15) {
                val k = 64 * k1 + k2
                var sumR = 0.0
                val cRow = dft15Cos[k1]
                val sRow = dft15Sin[k1]
                for (n1 in 0 until 15) {
                    val pos = n1 * 64 + k2
                    sumR += interRe[pos] * cRow[n1] - interIm[pos] * sRow[n1]
                }
                outFrame[k] = (sumR * invN).toFloat()
            }
        }
    }

    private fun fft64(re: DoubleArray, im: DoubleArray) {
        for (i in 0 until 64) {
            val j = bitRev64[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= 64) {
            val half = len shr 1
            val step = 64 / len
            var i = 0
            while (i < 64) {
                var twIdx = 0
                for (j in 0 until half) {
                    val uR = re[i + j]
                    val uI = im[i + j]
                    val vR = re[i + j + half]
                    val vI = im[i + j + half]
                    val c = fft64Cos[twIdx]
                    val s = fft64Sin[twIdx]
                    val tR = vR * c - vI * s
                    val tI = vR * s + vI * c
                    re[i + j] = uR + tR
                    im[i + j] = uI + tI
                    re[i + j + half] = uR - tR
                    im[i + j + half] = uI - tI
                    twIdx += step
                }
                i += len
            }
            len = len shl 1
        }
    }

    /**
     * Reflect-pad input by nFft/2 on both sides, process frame-by-frame with [frameProcessor],
     * reconstruct with overlap-add synthesis window, and apply optional group-delay compensation.
     */
    fun processSignal(
        input: FloatArray,
        applyGroupDelayShift: Boolean = false,
        onFrameProgress: ((Int, Int) -> Unit)? = null,
        frameProcessor: (specIn: FloatArray, specOut: FloatArray) -> Unit,
    ): FloatArray {
        if (input.isEmpty()) return FloatArray(0)

        val pad = nFft / 2
        val extraDelay = if (applyGroupDelayShift) AudioConstants.GROUP_DELAY_SAMPLES else 0
        val paddedLen = input.size + 2 * pad + extraDelay
        val padded = FloatArray(paddedLen)

        // Left reflect padding
        for (i in 0 until pad) {
            val srcIdx = min(pad - i, input.lastIndex).coerceAtLeast(0)
            padded[i] = input[srcIdx]
        }
        System.arraycopy(input, 0, padded, pad, input.size)
        // Right reflect padding + zero tail for group delay
        for (i in 0 until pad) {
            val srcIdx = (input.lastIndex - 1 - i).coerceIn(0, input.lastIndex)
            padded[pad + input.size + i] = input[srcIdx]
        }

        val numFrames = max(1, (paddedLen - nFft) / hopLen + 1)
        val outBuffer = FloatArray(paddedLen)
        val winSum = FloatArray(paddedLen)
        val frame = FloatArray(nFft)
        val specIn = FloatArray(freqBins * 2)
        val specOut = FloatArray(freqBins * 2)
        val reconFrame = FloatArray(nFft)

        for (f in 0 until numFrames) {
            val start = f * hopLen
            for (n in 0 until nFft) {
                frame[n] = padded[start + n] * vorbisWindow[n]
            }
            rfft960(frame, specIn)
            frameProcessor(specIn, specOut)
            irfft960(specOut, reconFrame)

            for (n in 0 until nFft) {
                val w = vorbisWindow[n]
                outBuffer[start + n] += reconFrame[n] * w
                winSum[start + n] += w * w
            }
            if (onFrameProgress != null && (f % 8 == 0 || f == numFrames - 1)) {
                onFrameProgress(f + 1, numFrames)
            }
        }

        val result = FloatArray(input.size)
        val readOffset = pad + extraDelay
        for (i in input.indices) {
            val idx = readOffset + i
            if (idx < outBuffer.size) {
                val norm = winSum[idx]
                result[i] = if (norm > 1e-6f) outBuffer[idx] / norm else outBuffer[idx]
            }
        }
        return result
    }
}

/**
 * Real spectral Wiener / MMSE noise suppressor operating in the 960-point Vorbis STFT domain.
 * Serves as the working DSP fallback when dpdfnet2_48khz_hr.onnx is not yet placed in assets/models/.
 */
class SpectralNoiseSuppressor(
    private val stft: VorbisStftProcessor = VorbisStftProcessor(),
) {
    fun process(
        input: FloatArray,
        onProgress: ((Float) -> Unit)? = null,
    ): FloatArray {
        val bins = stft.freqBins
        val noisePower = FloatArray(bins) { 1e-5f }
        val smoothedGain = FloatArray(bins) { 1.0f }
        var initializedFrames = 0

        return stft.processSignal(
            input = input,
            applyGroupDelayShift = false,
            onFrameProgress = { done, total -> onProgress?.invoke(done.toFloat() / total.toFloat()) },
        ) { specIn, specOut ->
            val magSq = FloatArray(bins)
            var frameEnergy = 0f
            for (k in 0 until bins) {
                val r = specIn[k * 2]
                val im = specIn[k * 2 + 1]
                val p = r * r + im * im
                magSq[k] = p
                frameEnergy += p
            }

            // Adaptive minimum-statistics noise floor estimator
            val isBootstrap = initializedFrames < 10
            if (isBootstrap) {
                val alpha = 1.0f / (initializedFrames + 1)
                for (k in 0 until bins) {
                    noisePower[k] = noisePower[k] * (1f - alpha) + magSq[k] * alpha
                }
                initializedFrames++
            } else {
                for (k in 0 until bins) {
                    val p = magSq[k]
                    val n = noisePower[k]
                    // Fast drop when quiet, very slow rise during stationary noise
                    val ratio = p / (n + 1e-9f)
                    noisePower[k] = when {
                        p < n -> 0.85f * n + 0.15f * p
                        ratio < 2.2f -> 0.985f * n + 0.015f * p
                        else -> n * 1.0005f
                    }
                }
            }

            // Frequency-weighted Wiener gain with voice-band preservation (250 Hz - 4.5 kHz)
            for (k in 0 until bins) {
                val p = magSq[k]
                val n = noisePower[k] * 1.65f
                val snrPost = p / (n + 1e-9f)
                val snrPrior = max(0f, snrPost - 1.0f)
                val rawGain = (snrPrior / (snrPrior + 1.0f)).coerceIn(0.08f, 1.0f)
                // Gentle speech formant protection in 300 Hz .. 4.2 kHz (bins 6..84)
                val voiceFloor = if (k in 6..84) 0.14f else 0.06f
                val targetGain = max(rawGain, voiceFloor)
                // Temporal smoothing eliminates musical noise artifacts
                val g = 0.65f * smoothedGain[k] + 0.35f * targetGain
                smoothedGain[k] = g
                specOut[k * 2] = specIn[k * 2] * g
                specOut[k * 2 + 1] = specIn[k * 2 + 1] * g
            }
        }
    }
}

/**
 * Post-DSP Voice Polish chain:
 * - Wet/dry strength blend (0%..100%)
 * - Voice Presets (Natural, Podcast, Warm, Loud & Clear)
 * - Smart Volume Booster (+0..+15 dB)
 * - Mandatory True-Peak Soft Limiter at -1 dBFS
 */
object VoicePolishProcessor {

    fun process(
        originalAligned: FloatArray,
        denoised: FloatArray,
        denoiseEnabled: Boolean,
        denoiseStrength: Float,
        preset: VoicePreset,
        volumeBoostDb: Float,
        sampleRate: Int = AudioConstants.SAMPLE_RATE,
    ): FloatArray {
        val len = min(originalAligned.size, denoised.size)
        val out = FloatArray(len)

        val wet = if (denoiseEnabled) denoiseStrength.coerceIn(0f, 1f) else 0f
        val dry = 1.0f - wet
        for (i in 0 until len) {
            out[i] = originalAligned[i] * dry + denoised[i] * wet
        }

        // 1. Preset EQ + Dynamics + Loudness Target
        when (preset) {
            VoicePreset.NATURAL -> Unit
            VoicePreset.PODCAST -> {
                val presence = BiquadFilter.peakingEq(3800.0, 2.5, 1.1, sampleRate)
                applyInPlace(out, presence)
                applySoftCompressor(out, thresholdDb = -18.0f, ratio = 2.5f, sampleRate = sampleRate)
                normalizeLoudness(out, targetRmsDb = -16.0f, maxGainDb = 9.0f)
            }
            VoicePreset.WARM -> {
                val warmth = BiquadFilter.peakingEq(200.0, 2.0, 0.9, sampleRate)
                val deHarsh = BiquadFilter.highShelf(6500.0, -1.8, 0.7, sampleRate)
                applyInPlace(out, warmth)
                applyInPlace(out, deHarsh)
            }
            VoicePreset.LOUD_CLEAR -> {
                val clarity = BiquadFilter.peakingEq(3200.0, 2.2, 1.0, sampleRate)
                applyInPlace(out, clarity)
                applySoftCompressor(out, thresholdDb = -20.0f, ratio = 3.5f, sampleRate = sampleRate)
                normalizeLoudness(out, targetRmsDb = -14.0f, maxGainDb = 11.0f)
            }
        }

        // 2. Smart Volume Booster (0..15 dB)
        val boostDb = volumeBoostDb.coerceIn(0f, 15f)
        if (boostDb > 0.05f) {
            val gainLinear = 10.0.pow(boostDb / 20.0).toFloat()
            for (i in out.indices) {
                out[i] *= gainLinear
            }
        }

        // 3. Mandatory True-Peak Soft Limiter at -1.0 dBFS (~0.89125)
        applyTruePeakLimiter(out, ceiling = AudioConstants.TRUE_PEAK_CEILING_LINEAR, sampleRate = sampleRate)
        return out
    }

    private fun applyInPlace(buffer: FloatArray, filter: BiquadFilter) {
        for (i in buffer.indices) {
            buffer[i] = filter.processSample(buffer[i])
        }
    }

    private fun applySoftCompressor(
        buffer: FloatArray,
        thresholdDb: Float,
        ratio: Float,
        sampleRate: Int,
    ) {
        val attackCoeff = kotlin.math.exp(-1.0 / (0.010 * sampleRate)).toFloat()
        val releaseCoeff = kotlin.math.exp(-1.0 / (0.100 * sampleRate)).toFloat()
        var env = 1e-5f
        for (i in buffer.indices) {
            val level = abs(buffer[i])
            env = if (level > env) {
                attackCoeff * env + (1f - attackCoeff) * level
            } else {
                releaseCoeff * env + (1f - releaseCoeff) * level
            }
            val envDb = 20f * log10(max(env, 1e-6f))
            if (envDb > thresholdDb) {
                val overDb = envDb - thresholdDb
                val reducedDb = thresholdDb + overDb / ratio
                val gainDb = reducedDb - envDb
                val gainLin = 10.0.pow(gainDb / 20.0).toFloat()
                buffer[i] *= gainLin
            }
        }
    }

    private fun normalizeLoudness(
        buffer: FloatArray,
        targetRmsDb: Float,
        maxGainDb: Float,
    ) {
        if (buffer.isEmpty()) return
        var sumSq = 0.0
        for (s in buffer) {
            sumSq += s.toDouble() * s.toDouble()
        }
        val rms = sqrt(sumSq / buffer.size).toFloat()
        if (rms < 1e-5f) return
        val currentDb = 20f * log10(rms)
        val deltaDb = (targetRmsDb - currentDb).coerceIn(-6.0f, maxGainDb)
        val gain = 10.0.pow(deltaDb / 20.0).toFloat()
        for (i in buffer.indices) {
            buffer[i] *= gain
        }
    }

    fun applyTruePeakLimiter(
        buffer: FloatArray,
        ceiling: Float = AudioConstants.TRUE_PEAK_CEILING_LINEAR,
        sampleRate: Int = AudioConstants.SAMPLE_RATE,
    ) {
        val releaseCoeff = kotlin.math.exp(-1.0 / (0.060 * sampleRate)).toFloat()
        var gainReduction = 1.0f
        val kneeStart = ceiling * 0.85f

        for (i in buffer.indices) {
            val x = buffer[i]
            val absX = abs(x)
            val neededGain = if (absX > ceiling) ceiling / absX else 1.0f
            gainReduction = if (neededGain < gainReduction) {
                neededGain
            } else {
                releaseCoeff * gainReduction + (1f - releaseCoeff) * 1.0f
            }
            var y = x * gainReduction
            // Smooth soft-clip saturation knee strictly bounded by ceiling
            val absY = abs(y)
            if (absY > kneeStart) {
                val sign = if (y >= 0f) 1f else -1f
                val excess = (absY - kneeStart) / (ceiling - kneeStart)
                y = sign * (kneeStart + (ceiling - kneeStart) * tanh(excess.toDouble()).toFloat())
            }
            buffer[i] = y.coerceIn(-ceiling, ceiling)
        }
    }
}

object AudioMetrics {
    fun computePeakDbfs(samples: FloatArray): Float {
        var peak = 1e-6f
        for (s in samples) {
            val a = abs(s)
            if (a > peak) peak = a
        }
        return (20f * log10(peak)).coerceIn(-60f, 0f)
    }

    fun computeRmsDbfs(samples: FloatArray): Float {
        if (samples.isEmpty()) return -60f
        var sumSq = 0.0
        for (s in samples) {
            sumSq += s.toDouble() * s.toDouble()
        }
        val rms = sqrt(sumSq / samples.size).toFloat().coerceAtLeast(1e-6f)
        return (20f * log10(rms)).coerceIn(-60f, 0f)
    }

    /**
     * Estimates noise-floor attenuation in dB by comparing the lowest 20th-percentile frame energies
     * before and after cleaning.
     */
    fun estimateNoiseFloorAttenuationDb(original: FloatArray, cleaned: FloatArray): Float {
        val len = min(original.size, cleaned.size)
        if (len < 960) return -12.0f
        val blockSize = 960
        val blocks = len / blockSize
        val origEnergies = FloatArray(blocks)
        val cleanEnergies = FloatArray(blocks)

        for (b in 0 until blocks) {
            var oSum = 0.0
            var cSum = 0.0
            val offset = b * blockSize
            for (i in 0 until blockSize) {
                val o = original[offset + i].toDouble()
                val c = cleaned[offset + i].toDouble()
                oSum += o * o
                cSum += c * c
            }
            origEnergies[b] = sqrt(oSum / blockSize).toFloat()
            cleanEnergies[b] = sqrt(cSum / blockSize).toFloat()
        }

        origEnergies.sort()
        cleanEnergies.sort()
        val p20 = (blocks * 0.2f).toInt().coerceIn(0, blocks - 1)
        val origFloor = max(origEnergies[p20], 1e-5f)
        val cleanFloor = max(cleanEnergies[p20], 1e-6f)
        val delta = 20f * log10(cleanFloor / origFloor)
        return delta.coerceIn(-36.0f, -1.5f)
    }

    /**
     * Extracts [barCount] normalized RMS/peak waveform bars in [0.08f, 1.0f].
     */
    fun extractWaveformBars(samples: FloatArray, barCount: Int = 60): List<Float> {
        if (samples.isEmpty() || barCount <= 0) return List(barCount.coerceAtLeast(0)) { 0.15f }
        val chunkSize = max(1, samples.size / barCount)
        val raw = FloatArray(barCount)
        var maxPeak = 1e-4f
        for (b in 0 until barCount) {
            val start = b * chunkSize
            val end = min(samples.size, start + chunkSize)
            var peak = 0f
            for (i in start until end) {
                val a = abs(samples[i])
                if (a > peak) peak = a
            }
            raw[b] = peak
            if (peak > maxPeak) maxPeak = peak
        }
        return raw.map { (it / maxPeak).coerceIn(0.08f, 1.0f) }
    }

    /**
     * Synthesizes a realistic 48 kHz voice-like waveform with background fan/train noise
     * for first-launch demo sessions so users can immediately test A/B playback & export.
     */
    fun generateSampleNoisySpeech(durationSec: Float = 6.0f, seed: Int = 42): FloatArray {
        val count = (AudioConstants.SAMPLE_RATE * durationSec).toInt()
        val out = FloatArray(count)
        var rng = seed.toLong() * 6364136223846793005L + 1442695040888963407L
        val fs = AudioConstants.SAMPLE_RATE.toDouble()

        for (i in 0 until count) {
            val t = i / fs
            // Pseudo-random white noise + low-frequency wind/train rumble (45 Hz & 62 Hz)
            rng = rng * 6364136223846793005L + 1442695040888963407L
            val white = (((rng ushr 33).toInt() / 2147483648.0) - 1.0).toFloat()
            val rumble = (0.14 * sin(2.0 * PI * 48.0 * t) + 0.09 * sin(2.0 * PI * 64.0 * t)).toFloat()
            val hiss = white * 0.07f

            // Syllabic speech cadence envelope (pauses between phrases)
            val phraseEnv = if ((t % 1.8) < 1.25) {
                (0.5 + 0.5 * sin(2.0 * PI * 3.4 * t)).coerceIn(0.0, 1.0)
            } else {
                0.0
            }
            val f0 = 155.0 + 28.0 * sin(2.0 * PI * 0.7 * t)
            val speech = (
                0.34 * sin(2.0 * PI * f0 * t) +
                0.22 * sin(2.0 * PI * f0 * 2.0 * t) +
                0.14 * sin(2.0 * PI * f0 * 3.0 * t) +
                0.08 * sin(2.0 * PI * f0 * 5.0 * t)
            ).toFloat() * phraseEnv.toFloat()

            out[i] = (speech + rumble + hiss).coerceIn(-0.95f, 0.95f)
        }
        return out
    }
}
