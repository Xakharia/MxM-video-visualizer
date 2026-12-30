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
    private val trailBuffer = ArrayDeque<FloatArray>(5)

    fun draw(
        scope: DrawScope,
        features: MusicFeatures,
        style: VisualizerBarsStyle,
        motionBlur: Boolean,
        motionBlurAmount: Float,
        tvProfile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
        globalMotionBlur: Float = 0f,
        primaryColor: Color = Color(0xFF00F0FF),
        secondaryColor: Color = Color(0xFFFF007F),
        accentColor: Color = Color(0xFF7928CA),
    ) {
        val spectrum = features.frequencyData
        if (spectrum.isEmpty()) return

        val isLowPower = tvProfile == TvPerformanceProfile.SLOW
        val effectiveBlur = if (isLowPower) 0f else if (motionBlur) maxOf(motionBlurAmount, globalMotionBlur) else globalMotionBlur
        val useTrails = !isLowPower && effectiveBlur > 0.05f

        if (useTrails) {
            val maxTrails = (1 + (effectiveBlur * 4f).toInt()).coerceIn(1, 5)
            while (trailBuffer.size >= maxTrails) trailBuffer.removeFirst()
            trailBuffer.addLast(spectrum.copyOf())
        } else {
            trailBuffer.clear()
        }

        val trails = if (useTrails && trailBuffer.size > 1) trailBuffer.toList() else listOf(spectrum)
        trails.forEachIndexed { idx, frame ->
            val isLatest = idx == trails.lastIndex
            val alpha = if (isLatest) 0.9f else ((idx + 1).toFloat() / trails.size) * 0.35f * effectiveBlur
            when (style) {
                VisualizerBarsStyle.SPECTRUM -> drawSpectrum(scope, frame, alpha, primaryColor, secondaryColor, isLowPower)
                VisualizerBarsStyle.MIRRORED -> drawMirrored(scope, frame, alpha, primaryColor, secondaryColor, accentColor, isLowPower)
                VisualizerBarsStyle.WAVEFORM -> drawWaveform(scope, features.timeDomainData, alpha, primaryColor, secondaryColor)
                VisualizerBarsStyle.GLOW_PILLARS -> drawGlowPillars(scope, frame, alpha, primaryColor, secondaryColor, accentColor, isLowPower)
            }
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
        val count = if (isLowPower) 24 else 48
        val gap = size.width * 0.004f
        val barW = (size.width / count) - gap
        for (i in 0 until count) {
            val bin = (i * data.size) / count
            val v = data[bin].coerceIn(0.02f, 1f)
            val barH = v * size.height * 0.55f
            val x = i * (barW + gap)
            val color = if (i % 2 == 0) primary else secondary
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.15f)),
                    startY = size.height - barH,
                    endY = size.height
                ),
                topLeft = Offset(x, size.height - barH),
                size = Size(barW.coerceAtLeast(2f), barH),
                cornerRadius = CornerRadius(4f, 4f)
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
        val count = if (isLowPower) 26 else 52
        val midY = size.height / 2f
        val gap = 3f
        val barW = ((size.width - gap * count) / count).coerceAtLeast(2f)
        for (i in 0 until count) {
            val sym = if (i < count / 2) (count / 2 - i) else (i - count / 2)
            val bin = (sym * (data.size / 2)) / (count / 2)
            val v = data.getOrElse(bin) { 0f }.coerceIn(0.03f, 1f)
            val halfH = v * size.height * 0.34f
            val x = i * (barW + gap)
            val frac = i.toFloat() / count
            val barColor = when {
                frac < 0.33f -> primary
                frac < 0.66f -> accent
                else -> secondary
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        barColor.copy(alpha = alpha * 0.15f),
                        barColor.copy(alpha = alpha),
                        barColor.copy(alpha = alpha * 0.15f)
                    ),
                    startY = midY - halfH,
                    endY = midY + halfH
                ),
                topLeft = Offset(x, midY - halfH),
                size = Size(barW, halfH * 2f),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }

    private fun drawWaveform(
        scope: DrawScope,
        wave: FloatArray,
        alpha: Float,
        primary: Color,
        secondary: Color,
    ) = with(scope) {
        if (wave.isEmpty()) return@with
        val path = Path()
        val midY = size.height / 2f
        val step = size.width / (wave.size - 1).coerceAtLeast(1)
        for (i in wave.indices) {
            val x = i * step
            val y = midY + wave[i] * size.height * 0.32f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            brush = Brush.horizontalGradient(
                listOf(primary.copy(alpha = alpha), secondary.copy(alpha = alpha), primary.copy(alpha = alpha))
            ),
            style = Stroke(width = 5f, cap = StrokeCap.Round)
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
        val pillars = if (isLowPower) 12 else 20
        val slot = size.width / pillars
        for (i in 0 until pillars) {
            val bin = (i * data.size) / pillars
            val v = data.getOrElse(bin) { 0f }.coerceIn(0.05f, 1f)
            val h = v * size.height * 0.85f
            val x = i * slot + slot * 0.25f
            val w = slot * 0.5f
            val c = when (i % 3) {
                0 -> primary
                1 -> secondary
                else -> accent
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(c.copy(alpha = alpha * 0.05f), c.copy(alpha = alpha * 0.65f)),
                    startY = size.height - h,
                    endY = size.height
                ),
                topLeft = Offset(x, size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f, w / 2f)
            )
            if (!isLowPower) {
                // Top cap glow
                val pulse = 0.7f + 0.3f * sin(i.toFloat() * 1.1f)
                drawCircle(
                    color = c.copy(alpha = alpha * pulse),
                    radius = w * 0.45f,
                    center = Offset(x + w / 2f, size.height - h)
                )
            }
        }
    }
}
