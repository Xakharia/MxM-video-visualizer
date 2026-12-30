package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import android.net.Uri
import android.util.Log
import com.example.data.AudioSourceType
import com.example.data.ClubTrackItem
import com.example.data.MusicFeatures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private const val TAG = "AudioEngine"
private const val SPECTRUM_BINS = 128

class AudioEngine(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _features = MutableStateFlow(MusicFeatures())
    val features: StateFlow<MusicFeatures> = _features.asStateFlow()

    private val _positionSec = MutableStateFlow(0f)
    val positionSec: StateFlow<Float> = _positionSec.asStateFlow()

    private val _durationSec = MutableStateFlow(120f)
    val durationSec: StateFlow<Float> = _durationSec.asStateFlow()

    private val _isPlaying = MutableStateFlow(true)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    @Volatile private var currentSource = AudioSourceType.NONE
    @Volatile private var targetFps = 30
    @Volatile private var intensity = 1.0f
    @Volatile private var bassSensitivity = 1.0f
    @Volatile private var beatSensitivity = 1.0f
    @Volatile private var volume = 0.8f
    @Volatile private var playing = true

    private var audioRecord: AudioRecord? = null
    private var mediaPlayer: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    private var audioTrack: AudioTrack? = null
    private var synthPcm: ShortArray? = null
    private var synthStartOffsetFrames = 0
    private var synthPlaybackJob: Job? = null
    private var loopJob: Job? = null
    private var currentTrack: ClubTrackItem? = null

    private val pcmBufferLock = Any()
    private var livePcmSamples = ShortArray(512)
    private var lastLiveSignalMs = 0L
    private var visualizerSpectrum = FloatArray(SPECTRUM_BINS)
    private var visualizerWaveform = FloatArray(SPECTRUM_BINS)
    private var hasVisualizerData = false

    // Beat / BPM tracking
    private val energyHistory = ArrayDeque<Float>(45)
    private var beatPulse = 0f
    private var kickPulse = 0f
    private var beatCount = 0
    private var lastBeatMs = 0L
    private var estimatedBpm = 128f
    private val beatIntervals = ArrayDeque<Long>(10)

    // Autonomous synth state
    private var autoSection = 0 // 0=groove, 1=drop, 2=breakdown
    private var autoSectionSwitchMs = 0L
    private var autoBpm = 126f
    private var autoPhase = 0.0
    private var autoBeatAccum = 0.0

    init {
        startAnalysisLoop()
    }

    @Volatile private var maxDisplayFps = 60

    fun setMaxDisplayFps(fps: Int) {
        this.maxDisplayFps = fps.coerceIn(60, 240)
    }

    fun updateSettings(
        fpsLimit: Int,
        intensity: Float,
        bassSensitivity: Float,
        beatSensitivity: Float,
    ) {
        this.targetFps = when {
            fpsLimit <= 0 -> maxDisplayFps.coerceIn(60, 240)
            fpsLimit >= 60 -> fpsLimit.coerceAtMost(240)
            else -> 30
        }
        this.intensity = intensity
        this.bassSensitivity = bassSensitivity
        this.beatSensitivity = beatSensitivity
    }

    fun setVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1f)
        this.volume = clamped
        runCatching { audioTrack?.setVolume(clamped) }
        runCatching { mediaPlayer?.setVolume(clamped, clamped) }
    }

    fun switchSource(source: AudioSourceType, track: ClubTrackItem? = null): Boolean {
        stopCaptureAndPlayback()
        currentSource = source
        lastLiveSignalMs = System.currentTimeMillis()
        energyHistory.clear()
        beatIntervals.clear()

        return when (source) {
            AudioSourceType.NONE -> {
                playing = true
                _isPlaying.value = true
                true
            }
            AudioSourceType.MIC -> startAudioRecord(useRaw = false)
            AudioSourceType.DEVICE -> startAudioRecord(useRaw = true)
            AudioSourceType.FILE -> {
                if (track != null) loadTrack(track, autoPlay = true)
                true
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioRecord(useRaw: Boolean): Boolean {
        val sampleRate = 44100
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val bufferSize = maxOf(minBuf * 2, 2048)

        val candidates = if (useRaw) {
            listOf(MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.MIC)
        } else {
            listOf(MediaRecorder.AudioSource.MIC)
        }

        for (src in candidates) {
            try {
                val rec = AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    rec.startRecording()
                    audioRecord = rec
                    playing = true
                    _isPlaying.value = true
                    lastLiveSignalMs = System.currentTimeMillis()
                    scope.launch(Dispatchers.IO) {
                        val readBuf = ShortArray(512)
                        while (isActive && audioRecord === rec) {
                            val read = rec.read(readBuf, 0, readBuf.size)
                            if (read > 0) {
                                synchronized(pcmBufferLock) {
                                    readBuf.copyInto(livePcmSamples, 0, 0, minOf(read, livePcmSamples.size))
                                }
                            }
                        }
                    }
                    return true
                } else {
                    rec.release()
                }
            } catch (e: Exception) {
                Log.w(TAG, "AudioRecord source $src unavailable", e)
            }
        }
        return false
    }

    fun loadTrack(track: ClubTrackItem, autoPlay: Boolean = true) {
        stopFilePlayback()
        currentSource = AudioSourceType.FILE
        currentTrack = track
        estimatedBpm = track.bpm.toFloat()
        _durationSec.value = track.durationSec.coerceAtLeast(1f)
        _positionSec.value = 0f
        playing = autoPlay
        _isPlaying.value = autoPlay

        val style = track.style
        if (style != null) {
            // Built-in procedural club track played through AudioTrack
            scope.launch(Dispatchers.Default) {
                val pcm = ClubTrackSynthesizer.synthesizePcm16(style, track.bpm, track.durationSec)
                if (currentTrack?.id != track.id || currentSource != AudioSourceType.FILE) return@launch
                synthPcm = pcm
                synthStartOffsetFrames = 0
                startSynthAudioTrack(pcm, 0)
            }
        } else if (track.externalUri != null) {
            try {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    setDataSource(context, Uri.parse(track.externalUri))
                    setVolume(volume, volume)
                    isLooping = true
                    prepare()
                    _durationSec.value = (duration / 1000f).coerceAtLeast(1f)
                    if (autoPlay) start()
                }
                mediaPlayer = mp
                attachVisualizer(mp.audioSessionId)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load external audio URI", e)
            }
        }
    }

    private fun startSynthAudioTrack(pcm: ShortArray, startFrame: Int) {
        synthPlaybackJob?.cancel()
        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
        }
        val sampleRate = ClubTrackSynthesizer.SAMPLE_RATE
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        track.setVolume(volume)
        audioTrack = track
        synthStartOffsetFrames = startFrame
        if (playing) track.play()

        synthPlaybackJob = scope.launch(Dispatchers.IO) {
            val totalFrames = pcm.size / 2
            var frameCursor = startFrame.coerceIn(0, maxOf(0, totalFrames - 1))
            val chunkShorts = 2048 // 1024 stereo frames
            while (isActive && audioTrack === track) {
                if (!playing) {
                    delay(40)
                    continue
                }
                val startIdx = frameCursor * 2
                val endIdx = minOf(startIdx + chunkShorts, pcm.size)
                val count = endIdx - startIdx
                if (count > 0) {
                    track.write(pcm, startIdx, count)
                    frameCursor += count / 2
                }
                if (frameCursor >= totalFrames) {
                    frameCursor = 0
                }
                val currentFrames = frameCursor
                _positionSec.value = currentFrames.toFloat() / sampleRate
            }
        }
    }

    private fun attachVisualizer(sessionId: Int) {
        hasVisualizerData = false
        try {
            val viz = Visualizer(sessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, sr: Int) {
                        if (waveform != null && waveform.isNotEmpty()) {
                            for (i in 0 until SPECTRUM_BINS) {
                                val idx = (i * waveform.size) / SPECTRUM_BINS
                                visualizerWaveform[i] = ((waveform[idx].toInt() and 0xFF) - 128) / 128f
                            }
                            hasVisualizerData = true
                        }
                    }

                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, sr: Int) {
                        if (fft != null && fft.size >= 4) {
                            val pairs = fft.size / 2
                            for (i in 0 until SPECTRUM_BINS) {
                                val bin = ((i.toFloat() / SPECTRUM_BINS) * (pairs - 1)).toInt().coerceIn(1, pairs - 1)
                                val re = fft[bin * 2].toFloat()
                                val im = fft[bin * 2 + 1].toFloat()
                                val mag = kotlin.math.sqrt(re * re + im * im) / 96f
                                visualizerSpectrum[i] = (mag * (1f + i.toFloat() / SPECTRUM_BINS)).coerceIn(0f, 1f)
                            }
                            hasVisualizerData = true
                        }
                    }
                }, Visualizer.getMaxCaptureRate() / 2, true, true)
                enabled = true
            }
            visualizer = viz
        } catch (e: Exception) {
            Log.w(TAG, "Visualizer unavailable for session $sessionId", e)
        }
    }

    fun togglePlayPause(): Boolean {
        playing = !playing
        _isPlaying.value = playing
        runCatching {
            if (playing) {
                audioTrack?.play()
                mediaPlayer?.start()
            } else {
                audioTrack?.pause()
                mediaPlayer?.pause()
            }
        }
        return playing
    }

    fun seekTo(sec: Float) {
        val dur = _durationSec.value.coerceAtLeast(1f)
        val clamped = sec.coerceIn(0f, dur)
        _positionSec.value = clamped
        val mp = mediaPlayer
        if (mp != null) {
            runCatching { mp.seekTo((clamped * 1000).toInt()) }
        } else {
            val pcm = synthPcm
            if (pcm != null) {
                val frame = (clamped * ClubTrackSynthesizer.SAMPLE_RATE).toInt()
                startSynthAudioTrack(pcm, frame)
            }
        }
    }

    private fun startAnalysisLoop() {
        loopJob = scope.launch {
            var lastTimeMs = System.currentTimeMillis()
            val spectrum = FloatArray(SPECTRUM_BINS)
            val waveform = FloatArray(SPECTRUM_BINS)

            while (isActive) {
                val frameDelayMs = (1000L / targetFps.coerceIn(30, 240)).coerceAtLeast(4L)
                val nowMs = System.currentTimeMillis()
                val dt = ((nowMs - lastTimeMs) / 1000f).coerceIn(0.001f, 0.1f)
                lastTimeMs = nowMs

                var isAutoFallback = false
                var usedRealSignal = false

                when (currentSource) {
                    AudioSourceType.NONE -> {
                        generateAutonomousFrame(nowMs, dt, spectrum, waveform)
                    }
                    AudioSourceType.MIC, AudioSourceType.DEVICE -> {
                        val copy = ShortArray(512)
                        synchronized(pcmBufferLock) {
                            livePcmSamples.copyInto(copy)
                        }
                        FftProcessor.computeSpectrum(copy, copy.size, spectrum, waveform)
                        val peak = spectrum.maxOrNull() ?: 0f
                        if (peak > 0.04f) {
                            lastLiveSignalMs = nowMs
                            usedRealSignal = true
                        } else if (nowMs - lastLiveSignalMs > 5000L) {
                            // Auto-fallback to smooth autonomous visuals when silent > 5s
                            isAutoFallback = true
                            generateAutonomousFrame(nowMs, dt, spectrum, waveform)
                        }
                    }
                    AudioSourceType.FILE -> {
                        val mp = mediaPlayer
                        val pcm = synthPcm
                        if (mp != null) {
                            if (playing) {
                                runCatching { _positionSec.value = mp.currentPosition / 1000f }
                            }
                            if (hasVisualizerData) {
                                visualizerSpectrum.copyInto(spectrum)
                                visualizerWaveform.copyInto(waveform)
                                usedRealSignal = true
                            } else {
                                generateAutonomousFrame(nowMs, dt, spectrum, waveform, fixedBpm = estimatedBpm)
                            }
                        } else if (pcm != null && playing) {
                            val samplePos = (_positionSec.value * ClubTrackSynthesizer.SAMPLE_RATE).toInt() * 2
                            val slice = ShortArray(512)
                            for (i in slice.indices) {
                                val idx = (samplePos + i * 2) % pcm.size
                                slice[i] = pcm[if (idx < 0) 0 else idx]
                            }
                            FftProcessor.computeSpectrum(slice, slice.size, spectrum, waveform)
                            usedRealSignal = true
                        } else {
                            // Idle / paused decay
                            for (i in spectrum.indices) {
                                spectrum[i] *= 0.88f
                                waveform[i] *= 0.85f
                            }
                        }
                    }
                }

                // Compute bands
                val rawBass = averageRange(spectrum, 0, 12)
                val rawMid = averageRange(spectrum, 12, 48)
                val rawHigh = averageRange(spectrum, 48, 120)
                val kickBand = averageRange(spectrum, 1, 7)

                val bass = (rawBass * bassSensitivity * intensity).coerceIn(0f, 1.5f)
                val mid = (rawMid * intensity).coerceIn(0f, 1.5f)
                val high = (rawHigh * intensity).coerceIn(0f, 1.5f)
                val energy = (bass * 0.5f + mid * 0.35f + high * 0.15f).coerceIn(0f, 1.5f)

                val avgEnergy = if (energyHistory.isEmpty()) energy else energyHistory.average().toFloat()
                if (energyHistory.size >= 45) energyHistory.removeFirst()
                energyHistory.addLast(kickBand)

                val beatThreshold = (1.28f / beatSensitivity.coerceAtLeast(0.4f)).coerceIn(1.04f, 1.9f)
                val isKickNow = kickBand > 0.16f && kickBand > avgEnergy * beatThreshold && (nowMs - lastBeatMs) > 250L
                val isBeatNow = if (currentSource == AudioSourceType.NONE || isAutoFallback) {
                    autoBeatAccum >= 1.0
                } else {
                    isKickNow
                }

                if (isBeatNow) {
                    if (autoBeatAccum >= 1.0) autoBeatAccum -= 1.0
                    val interval = nowMs - lastBeatMs
                    if (usedRealSignal && interval in 320L..950L) {
                        if (beatIntervals.size >= 10) beatIntervals.removeFirst()
                        beatIntervals.addLast(interval)
                        val avgMs = beatIntervals.average()
                        if (avgMs > 0) estimatedBpm = (60000.0 / avgMs).toFloat().coerceIn(65f, 185f)
                    }
                    lastBeatMs = nowMs
                    beatPulse = 1f
                    kickPulse = 1f
                    beatCount++
                } else {
                    beatPulse = (beatPulse - dt * 3.8f).coerceAtLeast(0f)
                    kickPulse = (kickPulse - dt * 5.2f).coerceAtLeast(0f)
                }

                val bpmOut = when {
                    currentSource == AudioSourceType.NONE || isAutoFallback -> autoBpm.toInt()
                    else -> estimatedBpm.toInt().coerceIn(65, 185)
                }

                _features.value = MusicFeatures(
                    bass = bass.coerceIn(0f, 1f),
                    mid = mid.coerceIn(0f, 1f),
                    high = high.coerceIn(0f, 1f),
                    energy = energy.coerceIn(0f, 1f),
                    rawBass = rawBass,
                    rawMid = rawMid,
                    rawHigh = rawHigh,
                    isBeat = isBeatNow,
                    beatPulse = beatPulse,
                    isKick = isBeatNow && (kickBand > 0.25f || currentSource == AudioSourceType.NONE || isAutoFallback),
                    kickPulse = kickPulse,
                    beatCount = beatCount,
                    bpm = bpmOut,
                    isQuiet = energy < 0.05f,
                    isAutoFallback = isAutoFallback,
                    frequencyData = spectrum.copyOf(),
                    timeDomainData = waveform.copyOf(),
                )

                delay(frameDelayMs)
            }
        }
    }

    private fun generateAutonomousFrame(
        nowMs: Long,
        dt: Float,
        outSpectrum: FloatArray,
        outWaveform: FloatArray,
        fixedBpm: Float? = null,
    ) {
        if (nowMs >= autoSectionSwitchMs) {
            autoSection = Random.nextInt(3)
            autoSectionSwitchMs = nowMs + Random.nextLong(6000L, 14000L)
            if (fixedBpm == null) {
                autoBpm = Random.nextInt(108, 139).toFloat()
            }
        }
        val bpm = fixedBpm ?: autoBpm
        val beatsPerSec = bpm / 60.0
        autoBeatAccum += dt * beatsPerSec
        autoPhase += dt * beatsPerSec * 2.0 * PI

        val sectionEnergy = when (autoSection) {
            1 -> 1.0f // drop
            2 -> 0.42f // breakdown
            else -> 0.72f // groove
        }
        val beatEnv = exp(-(autoBeatAccum % 1.0) * 5.0).toFloat()
        val halfEnv = exp(-((autoBeatAccum * 2.0) % 1.0) * 6.5).toFloat()

        for (i in outSpectrum.indices) {
            val norm = i.toFloat() / outSpectrum.size
            val lowWeight = exp(-norm * 5.5).toFloat()
            val midWeight = exp(-((norm - 0.32f).pow(2)) * 22f)
            val highWeight = exp(-((norm - 0.76f).pow(2)) * 18f)
            val wave = (sin(autoPhase * (1.0 + norm * 3.0) + i * 0.25) * 0.5 + 0.5).toFloat()
            val value = (
                lowWeight * beatEnv * 0.95f +
                    midWeight * (0.35f + wave * 0.5f) * 0.72f +
                    highWeight * halfEnv * 0.6f +
                    Random.nextFloat() * 0.04f
                ) * sectionEnergy
            outSpectrum[i] = value.coerceIn(0f, 1f)
            outWaveform[i] = (
                sin(autoPhase * 2.0 + norm * 12.0) * (0.25 + beatEnv * 0.45) * sectionEnergy
                ).toFloat().coerceIn(-1f, 1f)
        }
    }

    private fun averageRange(arr: FloatArray, from: Int, to: Int): Float {
        val start = from.coerceIn(0, arr.lastIndex)
        val end = to.coerceIn(start + 1, arr.size)
        var sum = 0f
        for (i in start until end) sum += arr[i]
        return (sum / (end - start)).coerceIn(0f, 1f)
    }

    private fun stopFilePlayback() {
        synthPlaybackJob?.cancel()
        synthPlaybackJob = null
        synthPcm = null
        runCatching { visualizer?.enabled = false; visualizer?.release() }
        visualizer = null
        hasVisualizerData = false
        runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { audioTrack?.stop(); audioTrack?.release() }
        audioTrack = null
    }

    fun stopCaptureAndPlayback() {
        stopFilePlayback()
        val rec = audioRecord
        audioRecord = null
        if (rec != null) {
            runCatching { rec.stop(); rec.release() }
        }
    }

    fun release() {
        loopJob?.cancel()
        stopCaptureAndPlayback()
        scope.cancel()
    }
}
