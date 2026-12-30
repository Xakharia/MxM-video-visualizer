package com.example.audio

import com.example.data.SynthTrackStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Procedural electronic club track synthesizer ported from src/audio/clubTracks.ts.
 * Generates 16-bit stereo PCM for instant built-in track playback via AudioTrack.
 */
object ClubTrackSynthesizer {
    const val SAMPLE_RATE = 44100

    fun synthesizePcm16(style: SynthTrackStyle, bpm: Int, durationSec: Float): ShortArray {
        val clampedDuration = durationSec.coerceIn(10f, 140f)
        val frames = (SAMPLE_RATE * clampedDuration).toInt()
        val left = FloatArray(frames)
        val right = FloatArray(frames)

        val secondsPerBeat = 60.0 / bpm.coerceIn(70, 180)
        val samplesPerBeat = (SAMPLE_RATE * secondsPerBeat).toInt()
        val totalBeats = (clampedDuration / secondsPerBeat).toInt()
        val rng = Random(style.ordinal * 1337 + bpm)

        val bassScale = when (style) {
            SynthTrackStyle.TECHNO -> doubleArrayOf(43.65, 48.99, 55.0, 58.27)
            SynthTrackStyle.CYBER -> doubleArrayOf(55.0, 65.41, 49.0, 43.65)
            SynthTrackStyle.BASS -> doubleArrayOf(36.71, 41.2, 43.65, 32.7)
        }
        val melodyScale = when (style) {
            SynthTrackStyle.TECHNO -> doubleArrayOf(220.0, 261.63, 293.66, 329.63, 392.0, 440.0, 523.25)
            SynthTrackStyle.CYBER -> doubleArrayOf(261.63, 311.13, 392.0, 466.16, 523.25, 622.25)
            SynthTrackStyle.BASS -> doubleArrayOf(146.83, 174.61, 220.0, 261.63, 293.66)
        }

        // Loop a 16-bar phrase internally or synthesize full length quickly
        for (beat in 0 until totalBeats) {
            val beatStart = beat * samplesPerBeat
            val isQuarter = beat % 4
            val bar = beat / 4

            // 1. Kick drum
            val kickLen = minOf((SAMPLE_RATE * 0.34).toInt(), frames - beatStart)
            for (i in 0 until kickLen) {
                val t = i.toDouble() / SAMPLE_RATE
                val freq = 45.0 + 105.0 * exp(-t * 28.0)
                val amp = exp(-t * 9.5) * 0.95
                val click = if (i < 120) (rng.nextDouble() * 2.0 - 1.0) * exp(-i / 30.0) * 0.35 else 0.0
                val out = (sin(2.0 * PI * freq * t) * amp + click).toFloat() * 0.68f
                left[beatStart + i] += out
                right[beatStart + i] += out
            }

            // 2. Snare / clap on 2 & 4
            if (isQuarter == 1 || isQuarter == 3) {
                val snareLen = minOf((SAMPLE_RATE * 0.22).toInt(), frames - beatStart)
                for (i in 0 until snareLen) {
                    val t = i.toDouble() / SAMPLE_RATE
                    val noise = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 18.0) * 0.45
                    val tone = sin(2.0 * PI * 180.0 * t) * exp(-t * 25.0) * 0.28
                    val out = (noise + tone).toFloat() * 0.52f
                    left[beatStart + i] += out
                    right[beatStart + i] += out
                }
            }

            // 3. Hi-hat off-beats
            val hatOffset = beatStart + (samplesPerBeat * 0.5).toInt()
            val hatLen = minOf((SAMPLE_RATE * 0.08).toInt(), frames - hatOffset)
            if (hatOffset < frames && hatLen > 0) {
                for (i in 0 until hatLen) {
                    val t = i.toDouble() / SAMPLE_RATE
                    val noise = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 45.0) * 0.22
                    left[hatOffset + i] += (noise * 0.5).toFloat()
                    right[hatOffset + i] += (noise * 0.45).toFloat()
                }
            }

            // 4. Rolling 16th-note sub-bass
            val bassNote = bassScale[(bar + beat / 2) % bassScale.size]
            val sixteenth = samplesPerBeat / 4
            for (sub in 0 until 4) {
                val subStart = beatStart + sub * sixteenth
                if (subStart >= frames) break
                val subLen = minOf((sixteenth * 0.88).toInt(), frames - subStart)
                val subFreq = if (sub == 2 || sub == 3) bassNote * 1.5 else bassNote
                for (i in 0 until subLen) {
                    val t = i.toDouble() / SAMPLE_RATE
                    val amp = exp(-t * 12.0) * 0.5
                    val wave = tanh(sin(2.0 * PI * subFreq * t) * 1.8)
                    val out = (wave * amp * 0.55).toFloat()
                    left[subStart + i] += out
                    right[subStart + i] += out
                }
            }

            // 5. Lead synth arpeggio
            val leadNote = melodyScale[(bar * 3 + beat * 2) % melodyScale.size]
            val synthLen = minOf((samplesPerBeat * 0.42).toInt(), frames - beatStart)
            val pan = sin(beat * 0.8) * 0.35
            for (i in 0 until synthLen) {
                val t = i.toDouble() / SAMPLE_RATE
                val amp = exp(-t * 6.5) * 0.26
                val saw = (sin(2.0 * PI * leadNote * t) +
                    0.5 * sin(4.0 * PI * leadNote * t) +
                    0.25 * sin(6.0 * PI * leadNote * t)) / 1.75
                left[beatStart + i] += (saw * amp * (0.5 - pan * 0.4)).toFloat()
                right[beatStart + i] += (saw * amp * (0.5 + pan * 0.4)).toFloat()
            }
        }

        // Normalize with soft limiter
        var maxPeak = 0f
        for (i in 0 until frames) {
            val p = maxOf(abs(left[i]), abs(right[i]))
            if (p > maxPeak) maxPeak = p
        }
        val gain = if (maxPeak > 0.85f) 0.85f / maxPeak else 1f
        val pcm = ShortArray(frames * 2)
        for (i in 0 until frames) {
            val l = tanh((left[i] * gain).toDouble()).coerceIn(-1.0, 1.0)
            val r = tanh((right[i] * gain).toDouble()).coerceIn(-1.0, 1.0)
            pcm[i * 2] = (l * 32767.0).toInt().toShort()
            pcm[i * 2 + 1] = (r * 32767.0).toInt().toShort()
        }
        return pcm
    }
}
