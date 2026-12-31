package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.content.Intent
import android.net.Uri
import android.os.Build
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
private const val PCM_WINDOW_SIZE = 1024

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
    private var mediaProjection: MediaProjection? = null
    private var mediaPlayer: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    private var audioTrack: AudioTrack? = null
    private var synthPcm: ShortArray? = null
    private var synthStartOffsetFrames = 0
    private var synthPlaybackJob: Job? = null
    private var loopJob: Job? = null
    private var currentTrack: ClubTrackItem? = null

    private val pcmBufferLock = Any()
    private val pcmRing = ShortArray(PCM_WINDOW_SIZE)
    private var pcmRingHead = 0
    private var lastLiveSignalMs = 0L
    private var visualizerSpectrum = FloatArray(SPECTRUM_BINS)
    private var visualizerWaveform = FloatArray(SPECTRUM_BINS)
    private var hasVisualizerData = false

    // Adaptive gain control (AGC) & temporal smoothing
    private var agcGain = 1.6f
    private var waveGain = 2.2f
    private val smoothedSpectrum = FloatArray(SPECTRUM_BINS)
    private val smoothedWaveform = FloatArray(SPECTRUM_BINS)

    // Beat / BPM tracking
    private val energyHistory = ArrayDeque<Float>(45)
    private var energyHistorySum = 0f
    private var beatPulse = 0f
    private var kickPulse = 0f
    private var beatCount = 0
    private var lastBeatMs = 0L
    private var estimatedBpm = 128f
    private val beatIntervals = ArrayDeque<Long>(10)
    private var beatIntervalsSum = 0L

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
        energyHistorySum = 0f
        beatIntervals.clear()
        beatIntervalsSum = 0L

        return when (source) {
            AudioSourceType.NONE -> {
                playing = true
                _isPlaying.value = true
                true
            }
            AudioSourceType.SYSTEM_AUDIO -> false // Activated via startInternalAudioCapture after MediaProjection consent
            AudioSourceType.MIC -> startAudioRecord(useRaw = false)
            AudioSourceType.DEVICE -> startAudioRecord(useRaw = true)
            AudioSourceType.FILE -> {
                if (track != null) loadTrack(track, autoPlay = true)
                true
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startInternalAudioCapture(resultCode: Int, data: Intent): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        stopCaptureAndPlayback()
        return try {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                ?: return false
            val projection = mgr.getMediaProjection(resultCode, data) ?: return false
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    if (mediaProjection === projection) {
                        stopCaptureAndPlayback()
                        currentSource = AudioSourceType.NONE
                    }
                }
            }, null)
            mediaProjection = projection

            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val sampleRate = 44100
            val audioFormat = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = maxOf(minBuf * 2, 2048)

            val rec = AudioRecord.Builder()
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(bufferSize)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()

            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                projection.stop()
                mediaProjection = null
                MediaProjectionCaptureService.stop(context)
                return false
            }

            rec.startRecording()
            audioRecord = rec
            currentSource = AudioSourceType.SYSTEM_AUDIO
            playing = true
            _isPlaying.value = true
            lastLiveSignalMs = System.currentTimeMillis()
            energyHistory.clear()
            energyHistorySum = 0f
            beatIntervals.clear()
            beatIntervalsSum = 0L

            scope.launch(Dispatchers.IO) {
                val readBuf = ShortArray(512)
                while (isActive && audioRecord === rec) {
                    val read = rec.read(readBuf, 0, readBuf.size)
                    if (read > 0) {
                        pushPcmSamples(readBuf, read)
                    }
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Internal device audio capture failed", e)
            stopCaptureAndPlayback()
            false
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
                                pushPcmSamples(readBuf, read)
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
                            val logMin = kotlin.math.ln(1f)
                            val logMax = kotlin.math.ln(maxOf(2f, (pairs - 1).toFloat()))
                            for (i in 0 until SPECTRUM_BINS) {
                                val t = i.toFloat() / maxOf(1, SPECTRUM_BINS - 1)
                                val bin = kotlin.math.exp(logMin + (logMax - logMin) * t).toInt().coerceIn(1, pairs - 1)
                                val re = fft[bin * 2].toFloat()
                                val im = fft[bin * 2 + 1].toFloat()
                                val rawMag = (kotlin.math.sqrt(re * re + im * im) / 48f) * (0.9f + t * 1.9f)
                                val db = 20f * kotlin.math.log10(rawMag.coerceAtLeast(1e-4f))
                                visualizerSpectrum[i] = ((db + 42f) / 42f).coerceIn(0f, 1f).pow(1.1f)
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

    private fun pushPcmSamples(src: ShortArray, count: Int) {
        synchronized(pcmBufferLock) {
            for (i in 0 until count) {
                pcmRing[pcmRingHead] = src[i]
                pcmRingHead = (pcmRingHead + 1) % PCM_WINDOW_SIZE
            }
        }
    }

    private fun copyLatestPcm(dst: ShortArray) {
        synchronized(pcmBufferLock) {
            val head = pcmRingHead
            val firstPart = PCM_WINDOW_SIZE - head
            pcmRing.copyInto(dst, 0, head, PCM_WINDOW_SIZE)
            if (head > 0) {
                pcmRing.copyInto(dst, firstPart, 0, head)
            }
        }
    }

    private fun startAnalysisLoop() {
        loopJob = scope.launch {
            var lastTimeMs = System.currentTimeMillis()
            val spectrum = FloatArray(SPECTRUM_BINS)
            val waveform = FloatArray(SPECTRUM_BINS)
            val pcmSlice = ShortArray(PCM_WINDOW_SIZE)
            val outSpectrumA = FloatArray(SPECTRUM_BINS)
            val outSpectrumB = FloatArray(SPECTRUM_BINS)
            val outWaveformA = FloatArray(SPECTRUM_BINS)
            val outWaveformB = FloatArray(SPECTRUM_BINS)
            var flip = false

            while (isActive) {
                val frameDelayMs = (1000L / targetFps.coerceIn(30, 240)).coerceAtLeast(4L)
                val nowMs = System.currentTimeMillis()
                val dt = ((nowMs - lastTimeMs) / 1000f).coerceIn(0.001f, 0.1f)
                lastTimeMs = nowMs

                var isAutoFallback = false
                var usedRealSignal = false
                var measuredRms = 0f

                when (currentSource) {
                    AudioSourceType.NONE -> {
                        generateAutonomousFrame(nowMs, dt, spectrum, waveform)
                    }
                    AudioSourceType.SYSTEM_AUDIO, AudioSourceType.MIC, AudioSourceType.DEVICE -> {
                        copyLatestPcm(pcmSlice)
                        measuredRms = FftProcessor.computeSpectrum(pcmSlice, pcmSlice.size, spectrum, waveform, PCM_WINDOW_SIZE)
                        var specPeak = 0f
                        for (i in spectrum.indices) {
                            if (spectrum[i] > specPeak) specPeak = spectrum[i]
                        }
                        if (measuredRms > 0.002f || specPeak > 0.08f) {
                            lastLiveSignalMs = nowMs
                            usedRealSignal = true
                        } else if (nowMs - lastLiveSignalMs > 5000L) {
                            // Auto-fallback to smooth autonomous visuals only after 5s of true silence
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
                                measuredRms = 0.2f
                                usedRealSignal = true
                            } else {
                                generateAutonomousFrame(nowMs, dt, spectrum, waveform, fixedBpm = estimatedBpm)
                            }
                        } else if (pcm != null && playing) {
                            val samplePos = (_positionSec.value * ClubTrackSynthesizer.SAMPLE_RATE).toInt() * 2
                            for (i in pcmSlice.indices) {
                                val idx = (samplePos + i * 2) % pcm.size
                                pcmSlice[i] = pcm[if (idx < 0) 0 else idx]
                            }
                            measuredRms = FftProcessor.computeSpectrum(pcmSlice, pcmSlice.size, spectrum, waveform, PCM_WINDOW_SIZE)
                            usedRealSignal = true
                        } else {
                            // Idle / paused decay
                            for (i in spectrum.indices) {
                                spectrum[i] *= 0.85f
                                waveform[i] *= 0.82f
                            }
                        }
                    }
                }

                // Adaptive Gain Control (AGC) for real audio so quiet & loud tracks hit full club energy
                if (usedRealSignal) {
                    var frameMax = 0f
                    var waveMax = 0f
                    for (i in spectrum.indices) {
                        if (spectrum[i] > frameMax) frameMax = spectrum[i]
                        val aw = abs(waveform[i])
                        if (aw > waveMax) waveMax = aw
                    }
                    val targetGain = (0.94f / frameMax.coerceAtLeast(0.18f)).coerceIn(0.85f, 3.6f)
                    val gainLerp = if (targetGain < agcGain) 0.28f else 0.035f
                    agcGain += (targetGain - agcGain) * gainLerp

                    val targetWaveGain = (0.85f / waveMax.coerceAtLeast(0.06f)).coerceIn(1.0f, 8.0f)
                    val waveLerp = if (targetWaveGain < waveGain) 0.30f else 0.04f
                    waveGain += (targetWaveGain - waveGain) * waveLerp
                } else {
                    agcGain += (1.0f - agcGain) * 0.08f
                    waveGain += (1.2f - waveGain) * 0.08f
                }

                // Scale spectrum/waveform by AGC + user sensitivity sliders + smooth club attack/release
                val decayFactor = (1f - dt * 5.8f).coerceIn(0.55f, 0.92f)
                for (i in spectrum.indices) {
                    val normPos = i.toFloat() / (SPECTRUM_BINS - 1)
                    val bandGain = if (normPos < 0.28f) bassSensitivity else 1.0f
                    val rawScaled = (spectrum[i] * agcGain * bandGain * intensity).coerceIn(0f, 1f)
                    val prev = smoothedSpectrum[i]
                    smoothedSpectrum[i] = if (rawScaled > prev) {
                        prev * 0.28f + rawScaled * 0.72f // Fast punchy attack
                    } else {
                        maxOf(rawScaled, prev * decayFactor) // Smooth club falloff
                    }

                    val scaledWave = (waveform[i] * waveGain * intensity).coerceIn(-1f, 1f)
                    smoothedWaveform[i] = smoothedWaveform[i] * 0.35f + scaledWave * 0.65f
                }

                // Compute musical bands from smoothed, AGC-normalized spectrum
                val rawBass = averageRange(smoothedSpectrum, 0, 26)
                val rawMid = averageRange(smoothedSpectrum, 26, 78)
                val rawHigh = averageRange(smoothedSpectrum, 78, 126)
                val kickBand = averageRange(smoothedSpectrum, 2, 18)

                val bass = rawBass.coerceIn(0f, 1f)
                val mid = rawMid.coerceIn(0f, 1f)
                val high = rawHigh.coerceIn(0f, 1f)
                val energy = (bass * 0.5f + mid * 0.35f + high * 0.15f).coerceIn(0f, 1f)

                val avgEnergy = if (energyHistory.isEmpty()) kickBand else (energyHistorySum / energyHistory.size)
                if (energyHistory.size >= 45) energyHistorySum -= energyHistory.removeFirst()
                energyHistory.addLast(kickBand)
                energyHistorySum += kickBand

                // Adaptive kick threshold works reliably across quiet mic, loud club speakers & internal capture
                val beatThreshold = (1.18f / beatSensitivity.coerceAtLeast(0.4f)).coerceIn(1.03f, 1.65f)
                val isKickNow = kickBand > 0.14f && kickBand > avgEnergy * beatThreshold && (nowMs - lastBeatMs) > 240L
                val isBeatNow = if (currentSource == AudioSourceType.NONE || isAutoFallback) {
                    autoBeatAccum >= 1.0
                } else {
                    isKickNow
                }

                if (isBeatNow) {
                    if (autoBeatAccum >= 1.0) autoBeatAccum -= 1.0
                    val interval = nowMs - lastBeatMs
                    if (usedRealSignal && interval in 300L..980L) {
                        if (beatIntervals.size >= 10) beatIntervalsSum -= beatIntervals.removeFirst()
                        beatIntervals.addLast(interval)
                        beatIntervalsSum += interval
                        val avgMs = beatIntervalsSum.toDouble() / beatIntervals.size
                        if (avgMs > 0) estimatedBpm = (60000.0 / avgMs).toFloat().coerceIn(65f, 185f)
                    }
                    lastBeatMs = nowMs
                    beatPulse = 1f
                    kickPulse = 1f
                    beatCount++
                } else {
                    beatPulse = (beatPulse - dt * 3.6f).coerceAtLeast(0f)
                    kickPulse = (kickPulse - dt * 5.0f).coerceAtLeast(0f)
                }

                val bpmOut = when {
                    currentSource == AudioSourceType.NONE || isAutoFallback -> autoBpm.toInt()
                    else -> estimatedBpm.toInt().coerceIn(65, 185)
                }

                val outSpec = if (flip) outSpectrumA else outSpectrumB
                val outWave = if (flip) outWaveformA else outWaveformB
                flip = !flip
                smoothedSpectrum.copyInto(outSpec)
                smoothedWaveform.copyInto(outWave)

                _features.value = MusicFeatures(
                    bass = bass,
                    mid = mid,
                    high = high,
                    energy = energy,
                    rawBass = rawBass,
                    rawMid = rawMid,
                    rawHigh = rawHigh,
                    isBeat = isBeatNow,
                    beatPulse = beatPulse,
                    isKick = isBeatNow && (kickBand > 0.18f || currentSource == AudioSourceType.NONE || isAutoFallback),
                    kickPulse = kickPulse,
                    beatCount = beatCount,
                    bpm = bpmOut,
                    isQuiet = energy < 0.04f && measuredRms < 0.002f,
                    isAutoFallback = isAutoFallback,
                    frequencyData = outSpec,
                    timeDomainData = outWave,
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
        val proj = mediaProjection
        mediaProjection = null
        if (proj != null) {
            runCatching { proj.stop() }
            MediaProjectionCaptureService.stop(context)
        }
    }

    fun release() {
        loopJob?.cancel()
        stopCaptureAndPlayback()
        scope.cancel()
    }
}
