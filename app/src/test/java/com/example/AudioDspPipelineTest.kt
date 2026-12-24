package com.example

import com.example.audio.dsp.AudioConstants
import com.example.audio.dsp.AudioMetrics
import com.example.audio.dsp.BiquadFilter
import com.example.audio.dsp.SpectralNoiseSuppressor
import com.example.audio.dsp.VoicePolishProcessor
import com.example.audio.dsp.VorbisStftProcessor
import com.example.audio.media.WavCodec
import com.example.model.VoicePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class AudioDspPipelineTest {

    @Test
    fun butterworth80Hz_attenuatesSubBassRumbleAndPassesVoice() {
        val sr = AudioConstants.SAMPLE_RATE
        val n = sr / 2 // 0.5 s
        val rumble30Hz = FloatArray(n) { i -> (0.5 * sin(2.0 * PI * 30.0 * i / sr)).toFloat() }
        val speech1kHz = FloatArray(n) { i -> (0.5 * sin(2.0 * PI * 1000.0 * i / sr)).toFloat() }

        val hpfRumble = BiquadFilter.butterworthHighPass(80.0, sr).processBuffer(rumble30Hz)
        val hpfSpeech = BiquadFilter.butterworthHighPass(80.0, sr).processBuffer(speech1kHz)

        val rumbleInDb = AudioMetrics.computeRmsDbfs(rumble30Hz.copyOfRange(n / 4, n))
        val rumbleOutDb = AudioMetrics.computeRmsDbfs(hpfRumble.copyOfRange(n / 4, n))
        val speechInDb = AudioMetrics.computeRmsDbfs(speech1kHz.copyOfRange(n / 4, n))
        val speechOutDb = AudioMetrics.computeRmsDbfs(hpfSpeech.copyOfRange(n / 4, n))

        assertTrue("Expected > 12 dB attenuation at 30 Hz, got ${rumbleOutDb - rumbleInDb} dB", rumbleOutDb < rumbleInDb - 12f)
        assertTrue("Expected < 0.5 dB loss at 1 kHz, got ${speechOutDb - speechInDb} dB", abs(speechOutDb - speechInDb) < 0.5f)
    }

    @Test
    fun vorbisStft960_reconstructsIdentitySignalAccurately() {
        val sr = AudioConstants.SAMPLE_RATE
        val input = FloatArray(sr / 4) { i ->
            (0.4 * sin(2.0 * PI * 440.0 * i / sr) + 0.2 * sin(2.0 * PI * 1200.0 * i / sr)).toFloat()
        }
        val stft = VorbisStftProcessor()
        val recon = stft.processSignal(input, applyGroupDelayShift = false) { specIn, specOut ->
            System.arraycopy(specIn, 0, specOut, 0, specIn.size)
        }

        // Compare interior region away from reflect edges
        var sigSq = 0.0
        var errSq = 0.0
        for (i in 1000 until input.size - 1000) {
            val s = input[i].toDouble()
            val e = (input[i] - recon[i]).toDouble()
            sigSq += s * s
            errSq += e * e
        }
        val snrDb = 10.0 * kotlin.math.log10(sigSq / (errSq + 1e-12))
        assertTrue("Expected STFT identity SNR > 40 dB, got $snrDb dB", snrDb > 40.0)
    }

    @Test
    fun spectralSuppressorAndVoicePolish_lowersNoiseAndRespectsTruePeakCeiling() {
        val noisy = AudioMetrics.generateSampleNoisySpeech(durationSec = 1.5f, seed = 7)
        val hpf = BiquadFilter.butterworthHighPass(80.0).processBuffer(noisy)
        val denoised = SpectralNoiseSuppressor().process(hpf)

        val attenuationDb = AudioMetrics.estimateNoiseFloorAttenuationDb(noisy, denoised)
        assertTrue("Expected measurable noise attenuation, got $attenuationDb dB", attenuationDb < -2.0f)

        // Apply max +15 dB boost + Loud & Clear preset and verify strict -1 dBFS ceiling
        val boosted = VoicePolishProcessor.process(
            originalAligned = hpf,
            denoised = denoised,
            denoiseEnabled = true,
            denoiseStrength = 1.0f,
            preset = VoicePreset.LOUD_CLEAR,
            volumeBoostDb = 15.0f,
        )

        var maxPeak = 0f
        var energy = 0.0
        for (s in boosted) {
            val a = abs(s)
            if (a > maxPeak) maxPeak = a
            energy += s.toDouble() * s.toDouble()
        }
        assertTrue("Output must be non-silent", sqrt(energy / boosted.size) > 0.02)
        assertTrue(
            "Peak $maxPeak exceeded -1 dBFS ceiling (${AudioConstants.TRUE_PEAK_CEILING_LINEAR})",
            maxPeak <= AudioConstants.TRUE_PEAK_CEILING_LINEAR + 1e-4f,
        )
    }

    @Test
    fun wavCodec_roundTrip48kMonoPcm() {
        val tmp = File.createTempFile("hush_test_", ".wav")
        try {
            val src = FloatArray(4800) { i -> (0.5 * sin(2.0 * PI * 300.0 * i / 48000.0)).toFloat() }
            WavCodec.writeFloatPcmAsWav(src, tmp, 48_000)
            val (readBack, sr) = WavCodec.readWavAsFloatPcm(tmp)
            assertEquals(48_000, sr)
            assertEquals(src.size, readBack.size)
            for (i in src.indices) {
                assertTrue(abs(src[i] - readBack[i]) < 0.001f)
            }
        } finally {
            tmp.delete()
        }
    }
}
