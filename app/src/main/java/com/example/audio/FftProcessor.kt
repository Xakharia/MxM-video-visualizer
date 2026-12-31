package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Reusable zero-allocation Cooley-Tukey radix-2 FFT processor with logarithmic
 * musical frequency binning (40 Hz - 15 kHz) and perceptual dB compression so
 * quiet songs, AudioPlaybackCapture, and microphone audio all drive vibrant,
 * accurate club visuals.
 */
object FftProcessor {
    private const val DEFAULT_FFT_SIZE = 1024
    private const val SAMPLE_RATE = 44100f
    private const val MIN_FREQ_HZ = 40f
    private const val MAX_FREQ_HZ = 15_000f

    private var cachedFftSize = 0
    private var real = FloatArray(0)
    private var imag = FloatArray(0)
    private var hannWindow = FloatArray(0)
    private var binStart = IntArray(0)
    private var binEnd = IntArray(0)
    private var cachedBins = 0

    private fun ensureBuffers(fftSize: Int, outBins: Int) {
        if (cachedFftSize != fftSize) {
            cachedFftSize = fftSize
            real = FloatArray(fftSize)
            imag = FloatArray(fftSize)
            hannWindow = FloatArray(fftSize) { i ->
                0.5f * (1f - cos(2.0 * PI * i / (fftSize - 1)).toFloat())
            }
            cachedBins = 0
        }
        if (cachedBins != outBins) {
            cachedBins = outBins
            binStart = IntArray(outBins)
            binEnd = IntArray(outBins)
            val half = fftSize / 2
            val logMin = ln(MIN_FREQ_HZ)
            val logMax = ln(MAX_FREQ_HZ)
            val binHz = SAMPLE_RATE / fftSize
            for (i in 0 until outBins) {
                val t0 = i.toFloat() / outBins
                val t1 = (i + 1).toFloat() / outBins
                val f0 = kotlin.math.exp(logMin + (logMax - logMin) * t0)
                val f1 = kotlin.math.exp(logMin + (logMax - logMin) * t1)
                val s = (f0 / binHz).toInt().coerceIn(1, half - 1)
                val e = kotlin.math.max(s + 1, (f1 / binHz).toInt().coerceIn(2, half))
                binStart[i] = s
                binEnd[i] = e
            }
        }
    }

    /**
     * Returns raw normalized RMS amplitude (0f..1f) of the PCM slice.
     */
    fun computeSpectrum(
        pcmSamples: ShortArray,
        sampleCount: Int,
        outSpectrum: FloatArray,
        outWaveform: FloatArray,
        fftSize: Int = DEFAULT_FFT_SIZE,
    ): Float {
        val bins = outSpectrum.size
        ensureBuffers(fftSize, bins)

        val n = minOf(sampleCount, fftSize)
        var sumSq = 0.0
        for (i in 0 until fftSize) {
            if (i < n) {
                val s = pcmSamples[i] / 32768f
                sumSq += (s * s).toDouble()
                real[i] = s * hannWindow[i]
            } else {
                real[i] = 0f
            }
            imag[i] = 0f
        }
        val rms = sqrt(sumSq / maxOf(1, n)).toFloat()

        // Waveform output downsampled to outWaveform.size
        val waveLen = outWaveform.size
        for (i in 0 until waveLen) {
            val idx = (i * n) / maxOf(1, waveLen)
            outWaveform[i] = if (idx < n) (pcmSamples[idx] / 32768f).coerceIn(-1f, 1f) else 0f
        }

        // Bit reversal permutation
        var j = 0
        for (i in 1 until fftSize) {
            var bit = fftSize shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        // In-place butterfly passes
        var len = 2
        while (len <= fftSize) {
            val ang = -2.0 * PI / len
            val wLenR = cos(ang).toFloat()
            val wLenI = sin(ang).toFloat()
            var i = 0
            while (i < fftSize) {
                var wR = 1f
                var wI = 0f
                val halfLen = len / 2
                for (k in 0 until halfLen) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val p = i + k + halfLen
                    val vR = real[p] * wR - imag[p] * wI
                    val vI = real[p] * wI + imag[p] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[p] = uR - vR
                    imag[p] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }

        // Compensate Hann window coherent gain (~0.5) so amplitudes match true level
        val normFactor = 1f / (fftSize * 0.25f)
        for (i in 0 until bins) {
            val s = binStart[i]
            val e = binEnd[i]
            var peakMag = 0f
            for (k in s until e) {
                val m = sqrt(real[k] * real[k] + imag[k] * imag[k]) * normFactor
                if (m > peakMag) peakMag = m
            }
            // Perceptual tilt: slightly lift upper mids/highs so full club spectrum dances evenly
            val normPos = i.toFloat() / maxOf(1, bins - 1)
            val tilt = 0.85f + normPos.pow(0.75f) * 2.1f
            val tilted = peakMag * tilt

            // Noise gate + soft dB perceptual compression (maps -56 dB .. 0 dB -> 0 .. 1)
            val db = 20f * log10(tilted.coerceAtLeast(1e-5f))
            val compressed = ((db + 56f) / 56f).coerceIn(0f, 1f)
            // Slight curve for punchy contrast between quiet passages and kicks
            outSpectrum[i] = compressed.pow(1.18f)
        }
        return rms
    }
}
