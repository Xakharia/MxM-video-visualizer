package com.example.visuals

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.data.MusicFeatures
import com.example.data.TvPerformanceProfile
import com.example.data.VisualizerBarsStyle
import kotlin.math.sin

class BackgroundBarsRenderer {
    // Pre-allocated ring buffer for zero-GC animation traces (ghost trails)
    private val maxTrailFrames = 8
    private var trailSlots: Array<FloatArray> = emptyArray()
    private var waveTrailSlots: Array<FloatArray> = emptyArray()
    private var trailHead = 0
    private var trailFilled = 0
    private val waveformPath = Path()
    private val waveformGlowStroke = Stroke(width = 14f, cap = StrokeCap.Round)
    private val waveformStroke = Stroke(width = 5f, cap = StrokeCap.Round)

    fun draw(
        scope: DrawScope,
        features: MusicFeatures,
        style: VisualizerBarsStyle,
        tvProfile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
        globalMotionBlur: Float = 0f,
        primaryColor: Color = Color(0xFF287C8F),
        secondaryColor: Color = Color(0xFF7B2D5C),
        accentColor: Color = Color(0xFF47307A),
    ) {
        val spectrum = features.frequencyData
        if (spectrum.isEmpty()) return

        // Darker, moodier colors matched to the active video at 50% transparency
        val pDark = darkenColor(primaryColor, 0.78f)
        val sDark = darkenColor(secondaryColor, 0.78f)
        val aDark = darkenColor(accentColor, 0.78f)

        val isLowPower = tvProfile == TvPerformanceProfile.SLOW
        val effectiveTrail = if (isLowPower) 0f else globalMotionBlur.coerceIn(0f, 0.95f)
        val useTrails = !isLowPower && effectiveTrail > 0.05f

        if (useTrails) {
            val wave = features.timeDomainData
            val activeCount = (2 + (effectiveTrail * 6f).toInt()).coerceIn(2, maxTrailFrames)
            if (trailSlots.isEmpty() || trailSlots[0].size != spectrum.size) {
                trailSlots = Array(maxTrailFrames) { FloatArray(spectrum.size) }
                trailHead = 0
                trailFilled = 0
            }
            if (waveTrailSlots.isEmpty() || waveTrailSlots[0].size != wave.size) {
                waveTrailSlots = Array(maxTrailFrames) { FloatArray(wave.size) }
            }
            spectrum.copyInto(trailSlots[trailHead])
            if (wave.isNotEmpty()) wave.copyInto(waveTrailSlots[trailHead])
            trailHead = (trailHead + 1) % maxTrailFrames
            if (trailFilled < activeCount) trailFilled++
            else if (trailFilled > activeCount) trailFilled = activeCount

            // Draw oldest animation traces first with exponential fade, latest at 50% opacity
            for (k in trailFilled - 1 downTo 0) {
                val slotIdx = (trailHead - 1 - k + maxTrailFrames) % maxTrailFrames
                val isLatest = k == 0
                val decay = (trailFilled - k).toFloat() / trailFilled.coerceAtLeast(1)
                val alpha = if (isLatest) {
                    0.50f
                } else {
                    (decay * decay * 0.36f * effectiveTrail).coerceIn(0.02f, 0.34f)
                }
                val slotWave = if (waveTrailSlots.isNotEmpty()) waveTrailSlots[slotIdx] else wave
                drawStyle(
                    scope = scope,
                    spectrum = trailSlots[slotIdx],
                    waveform = slotWave,
                    style = style,
                    alpha = alpha,
                    primary = pDark,
                    secondary = sDark,
                    accent = aDark,
                    isLowPower = isLowPower,
                )
            }
        } else {
            trailFilled = 0
            drawStyle(scope, spectrum, features.timeDomainData, style, 0.50f, pDark, sDark, aDark, isLowPower)
        }
    }

    private fun darkenColor(color: Color, factor: Float): Color = Color(
        red = (color.red * factor).coerceIn(0f, 1f),
        green = (color.green * factor).coerceIn(0f, 1f),
        blue = (color.blue * factor).coerceIn(0f, 1f),
        alpha = 1f,
    )

    private fun drawStyle(
        scope: DrawScope,
        spectrum: FloatArray,
        waveform: FloatArray,
        style: VisualizerBarsStyle,
        alpha: Float,
        primary: Color,
        secondary: Color,
        accent: Color,
        isLowPower: Boolean,
    ) {
        when (style) {
            VisualizerBarsStyle.SPECTRUM -> drawSpectrum(scope, spectrum, alpha, primary, secondary, isLowPower)
            VisualizerBarsStyle.MIRRORED -> drawMirrored(scope, spectrum, alpha, primary, secondary, accent, isLowPower)
            VisualizerBarsStyle.WAVEFORM -> drawWaveform(scope, waveform, alpha, primary, secondary, isLowPower)
            VisualizerBarsStyle.GLOW_PILLARS -> drawGlowPillars(scope, spectrum, alpha, primary, secondary, accent, isLowPower)
        }
    }

    private fun drawSpectrum(
        scope: DrawScope,
        data: FloatArray,
        alpha: Float,
        primary: Color,
        secondary: Color,
        isLowPower: Boolean,
    ) = with(scope) {
        // Reduced by 50% (12 low-power / 24 standard)
        val count = if (isLowPower) 12 else 24
        val gap = size.width * 0.008f
        val barW = ((size.width / count) - gap).coerceAtLeast(3f)
        val c1 = primary.copy(alpha = alpha)
        val c2 = secondary.copy(alpha = alpha)
        val halo1 = primary.copy(alpha = alpha * 0.28f)
        val halo2 = secondary.copy(alpha = alpha * 0.28f)
        val radius = CornerRadius(barW * 0.45f, barW * 0.45f)
        val haloPad = 4f
        for (i in 0 until count) {
            val bin = (i * data.size) / count
            val v = data[bin].coerceIn(0.02f, 1f)
            val barH = v * size.height * 0.50f
            val x = i * (barW + gap)
            val topY = size.height - barH
            if (!isLowPower) {
                drawRoundRect(
                    color = if (i % 2 == 0) halo1 else halo2,
                    topLeft = Offset(x - haloPad, topY - haloPad),
                    size = Size(barW + haloPad * 2f, barH + haloPad),
                    cornerRadius = CornerRadius(barW * 0.6f, barW * 0.6f)
                )
            }
            drawRoundRect(
                color = if (i % 2 == 0) c1 else c2,
                topLeft = Offset(x, topY),
                size = Size(barW, barH),
                cornerRadius = radius
            )
        }
    }

    private fun drawMirrored(
        scope: DrawScope,
        data: FloatArray,
        alpha: Float,
        primary: Color,
        secondary: Color,
        accent: Color,
        isLowPower: Boolean,
    ) = with(scope) {
        // Reduced by 50% (14 low-power / 26 standard)
        val count = if (isLowPower) 14 else 26
        val halfCount = count / 2
        val midY = size.height / 2f
        val gap = 6f
        val barW = ((size.width - gap * count) / count).coerceAtLeast(3f)
        val radius = CornerRadius(barW / 2f, barW / 2f)
        val pColor = primary.copy(alpha = alpha)
        val aColor = accent.copy(alpha = alpha)
        val sColor = secondary.copy(alpha = alpha)
        val pHalo = primary.copy(alpha = alpha * 0.28f)
        val aHalo = accent.copy(alpha = alpha * 0.28f)
        val sHalo = secondary.copy(alpha = alpha * 0.28f)
        val haloPad = 4f
        for (i in 0 until count) {
            val sym = if (i < halfCount) (halfCount - i) else (i - halfCount)
            val bin = (sym * (data.size - 1)) / halfCount
            val v = data[bin.coerceIn(0, data.lastIndex)].coerceIn(0.03f, 1f)
            val halfH = v * size.height * 0.30f
            val x = i * (barW + gap)
            val barColor = when {
                i < count / 3 -> pColor
                i < (count * 2) / 3 -> aColor
                else -> sColor
            }
            if (!isLowPower) {
                val haloColor = when {
                    i < count / 3 -> pHalo
                    i < (count * 2) / 3 -> aHalo
                    else -> sHalo
                }
                drawRoundRect(
                    color = haloColor,
                    topLeft = Offset(x - haloPad, midY - halfH - haloPad),
                    size = Size(barW + haloPad * 2f, halfH * 2f + haloPad * 2f),
                    cornerRadius = CornerRadius((barW + haloPad * 2f) / 2f, (barW + haloPad * 2f) / 2f)
                )
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, midY - halfH),
                size = Size(barW, halfH * 2f),
                cornerRadius = radius
            )
        }
    }

    private fun drawWaveform(
        scope: DrawScope,
        wave: FloatArray,
        alpha: Float,
        primary: Color,
        secondary: Color,
        isLowPower: Boolean,
    ) = with(scope) {
        if (wave.isEmpty()) return@with
        waveformPath.reset()
        val midY = size.height / 2f
        val step = size.width / (wave.size - 1).coerceAtLeast(1)
        for (i in wave.indices) {
            val x = i * step
            val y = midY + wave[i] * size.height * 0.30f
            if (i == 0) waveformPath.moveTo(x, y) else waveformPath.lineTo(x, y)
        }
        val brush = Brush.horizontalGradient(
            listOf(primary.copy(alpha = alpha), secondary.copy(alpha = alpha), primary.copy(alpha = alpha))
        )
        if (!isLowPower) {
            drawPath(
                path = waveformPath,
                brush = Brush.horizontalGradient(
                    listOf(
                        primary.copy(alpha = alpha * 0.32f),
                        secondary.copy(alpha = alpha * 0.32f),
                        primary.copy(alpha = alpha * 0.32f)
                    )
                ),
                style = waveformGlowStroke
            )
        }
        drawPath(
            path = waveformPath,
            brush = brush,
            style = waveformStroke
        )
    }

    private fun drawGlowPillars(
        scope: DrawScope,
        data: FloatArray,
        alpha: Float,
        primary: Color,
        secondary: Color,
        accent: Color,
        isLowPower: Boolean,
    ) = with(scope) {
        // Reduced by 50% (6 low-power / 10 standard)
        val pillars = if (isLowPower) 6 else 10
        val slot = size.width / pillars
        val c0 = primary.copy(alpha = alpha * 0.72f)
        val c1 = secondary.copy(alpha = alpha * 0.72f)
        val c2 = accent.copy(alpha = alpha * 0.72f)
        val g0 = primary.copy(alpha = alpha * 0.32f)
        val g1 = secondary.copy(alpha = alpha * 0.32f)
        val g2 = accent.copy(alpha = alpha * 0.32f)
        for (i in 0 until pillars) {
            val bin = (i * data.size) / pillars
            val v = data[bin.coerceIn(0, data.lastIndex)].coerceIn(0.05f, 1f)
            val h = v * size.height * 0.75f
            val x = i * slot + slot * 0.25f
            val w = slot * 0.5f
            val topY = size.height - h
            val body = when (i % 3) { 0 -> c0; 1 -> c1; else -> c2 }
            val glow = when (i % 3) { 0 -> g0; 1 -> g1; else -> g2 }
            if (!isLowPower) {
                drawRoundRect(
                    color = glow,
                    topLeft = Offset(x - 6f, topY - 6f),
                    size = Size(w + 12f, h + 6f),
                    cornerRadius = CornerRadius((w + 12f) / 2f, (w + 12f) / 2f)
                )
            }
            drawRoundRect(
                color = body,
                topLeft = Offset(x, topY),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f, w / 2f)
            )
            if (!isLowPower) {
                val pulse = 0.65f + 0.35f * sin(i.toFloat() * 1.1f)
                drawCircle(
                    color = glow.copy(alpha = (alpha * 0.55f * pulse).coerceIn(0f, 1f)),
                    radius = w * 0.52f,
                    center = Offset(x + w / 2f, topY)
                )
            }
        }
    }
}
