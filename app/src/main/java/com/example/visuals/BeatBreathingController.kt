package com.example.visuals

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.data.BeatBreathStyle
import com.example.data.BeatCadence
import com.example.data.BeatColorMode
import com.example.data.BeatRhythmConfig
import com.example.data.MusicFeatures
import com.example.ui.theme.ClubNeonPaletteHex
import com.example.ui.theme.parseHexColor
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

data class BeatBreathFrame(
    val scale: Float = 1f,
    val pulseAlpha: Float = 0f,
    val activeColor: Color = Color(0xFF00F0FF),
    val breathPhase: Float = 0f,
)

class BeatBreathingController {
    private val paletteColors = ClubNeonPaletteHex.map { parseHexColor(it) }
    private var lastTriggerSec = 0f
    private var currentPulseAlpha = 0f
    private var beatCounter = 0
    private var lastBeatFlag = false
    private var cycleIndex = 0
    private var activeColor = paletteColors.first()
    private var currentScale = 1f

    fun update(
        features: MusicFeatures,
        config: BeatRhythmConfig,
        elapsedSec: Float,
        deltaSec: Float,
    ): BeatBreathFrame {
        if (!config.enabled) {
            return BeatBreathFrame(1f, 0f, activeColor, 0f)
        }

        val bpm = features.bpm.coerceIn(60, 220)
        val secPerBeat = 60f / bpm
        val isNewBeat = features.isBeat && !lastBeatFlag
        lastBeatFlag = features.isBeat
        if (isNewBeat) beatCounter++

        val triggerInterval = when (config.cadence) {
            BeatCadence.EVERY_BEAT -> secPerBeat
            BeatCadence.EVERY_OTHER_BEAT -> secPerBeat * 2f
            BeatCadence.QUARTER_BEAT -> secPerBeat * 0.25f
            BeatCadence.SOFT_BREATH -> maxOf(0.4f, secPerBeat * 1.5f)
        }

        val isHit = when (config.cadence) {
            BeatCadence.EVERY_BEAT -> isNewBeat
            BeatCadence.EVERY_OTHER_BEAT -> isNewBeat && beatCounter % 2 == 0
            BeatCadence.QUARTER_BEAT -> {
                val qPhase = (elapsedSec % triggerInterval) / triggerInterval
                qPhase < 0.16f && (elapsedSec - lastTriggerSec) > triggerInterval * 0.7f
            }
            BeatCadence.SOFT_BREATH -> (elapsedSec - lastTriggerSec) >= triggerInterval
        }

        if (isHit && (elapsedSec - lastTriggerSec) >= triggerInterval * 0.45f) {
            lastTriggerSec = elapsedSec
            currentPulseAlpha = config.intensity
            when (config.colorMode) {
                BeatColorMode.RANDOM -> {
                    val nextIdx = Random.nextInt(paletteColors.size)
                    cycleIndex = if (nextIdx == cycleIndex && paletteColors.size > 1) {
                        (nextIdx + 1) % paletteColors.size
                    } else nextIdx
                    activeColor = paletteColors[cycleIndex]
                }
                BeatColorMode.CYCLE -> {
                    cycleIndex = (cycleIndex + 1) % paletteColors.size
                    activeColor = paletteColors[cycleIndex]
                }
            }
        } else {
            currentPulseAlpha = (currentPulseAlpha - deltaSec * 3.5f).coerceAtLeast(0f)
        }

        val freqMult = when (config.cadence) {
            BeatCadence.EVERY_OTHER_BEAT -> 0.5f
            BeatCadence.QUARTER_BEAT -> 4f
            else -> 1f
        }
        val breathFreq = (bpm / 60f) * freqMult
        val breathSine = ((sin(elapsedSec * breathFreq * 2f * PI.toFloat() - (PI / 2f).toFloat()) + 1f) / 2f)

        val targetScale = when {
            config.style == BeatBreathStyle.BREATH || config.cadence == BeatCadence.SOFT_BREATH ->
                1f + (breathSine * 0.04f * config.intensity) + (currentPulseAlpha * 0.02f)
            config.style == BeatBreathStyle.PULSE ->
                1f + (currentPulseAlpha * 0.06f)
            else -> 1f + (currentPulseAlpha * 0.025f)
        }
        currentScale += (targetScale - currentScale) * 0.25f

        return BeatBreathFrame(
            scale = currentScale,
            pulseAlpha = currentPulseAlpha,
            activeColor = activeColor,
            breathPhase = breathSine,
        )
    }

    fun drawOverlay(
        scope: DrawScope,
        frame: BeatBreathFrame,
        config: BeatRhythmConfig,
    ) = with(scope) {
        if (!config.enabled) return@with
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = maxOf(size.width, size.height) * 0.75f
        val c = frame.activeColor

        val vignetteAlpha = if (
            config.style == BeatBreathStyle.VIGNETTE ||
            config.style == BeatBreathStyle.BREATH ||
            config.cadence == BeatCadence.SOFT_BREATH
        ) {
            0.05f + frame.breathPhase * 0.12f * config.intensity + frame.pulseAlpha * 0.15f
        } else {
            frame.pulseAlpha * 0.18f
        }

        if (vignetteAlpha > 0.01f) {
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.38f to Color.Transparent,
                        0.72f to c.copy(alpha = (vignetteAlpha * 0.45f).coerceIn(0f, 1f)),
                        1.0f to c.copy(alpha = vignetteAlpha.coerceIn(0f, 1f)),
                    ),
                    center = Offset(cx, cy),
                    radius = maxR
                )
            )
        }

        if (config.style == BeatBreathStyle.GLOW_AURA && frame.pulseAlpha > 0.02f) {
            val norm = (frame.pulseAlpha / config.intensity.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
            val auraR = (1f - norm) * (maxR * 0.5f) + (maxR * 0.2f)
            drawCircle(
                color = c.copy(alpha = (frame.pulseAlpha * 0.45f).coerceIn(0f, 1f)),
                radius = auraR,
                center = Offset(cx, cy),
                style = Stroke(width = 4f + frame.pulseAlpha * 10f)
            )
        }
    }
}
