package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight in-place Cooley-Tukey radix-2 FFT processor for extracting
 * normalized frequency spectrum and waveform samples from live PCM audio.
 */
object FftProcessor {
    fun computeSpectrum(
        pcmSamples: ShortArray,
        sampleCount: Int,
        outSpectrum: FloatArray,
        outWaveform: FloatArray,
        fftSize: Int = 512,
    ) {
        val real = FloatArray(fftSize)
        val imag = FloatArray(fftSize)
        val n = minOf(sampleCount, fftSize)
        for (i in 0 until n) {
            val window = 0.5f * (1f - cos(2.0 * PI * i / (fftSize - 1)).toFloat())
            real[i] = (pcmSamples[i] / 32768f) * window
        }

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

        // Butterfly passes
        var len = 2
        while (len <= fftSize) {
            val ang = -2.0 * PI / len
            val wLenR = cos(ang).toFloat()
            val wLenI = sin(ang).toFloat()
            var i = 0
            while (i < fftSize) {
                var wR = 1f
                var wI = 0f
                for (k in 0 until len / 2) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + len / 2] * wR - imag[i + k + len / 2] * wI
                    val vI = real[i + k + len / 2] * wI + imag[i + k + len / 2] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + len / 2] = uR - vR
                    imag[i + k + len / 2] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }

        val half = fftSize / 2
        val bins = outSpectrum.size
        for (i in 0 until bins) {
            val fftIdx = ((i.toFloat() / bins) * (half - 1)).toInt().coerceIn(0, half - 1)
            val mag = sqrt(real[fftIdx] * real[fftIdx] + imag[fftIdx] * imag[fftIdx]) / (fftSize * 0.25f)
            // Boost highs slightly for visually balanced club spectrum
            val boost = 1f + (i.toFloat() / bins) * 1.6f
            outSpectrum[i] = (mag * boost).coerceIn(0f, 1f)
        }
    }
}
