package com.example.visuals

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
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonYellow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object ClassicVisualThemes {
    private val upperPath = Path()
    private val lowerPath = Path()
    private val liquidPath = Path()

    fun drawMinimal(
        scope: DrawScope,
        features: MusicFeatures,
        elapsedSec: Float,
        profile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
    ) = with(scope) {
        val midY = size.height / 2f
        val data = features.frequencyData
        val bins = when (profile) {
            TvPerformanceProfile.SLOW -> 32
            TvPerformanceProfile.STANDARD -> 64
            TvPerformanceProfile.HIGH -> 96
        }
        val stepX = size.width / bins
        val bassScale = 1f + features.bass * 0.4f

        // Center baseline
        drawLine(
            color = Color.White.copy(alpha = 0.22f + features.beatPulse * 0.35f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 2f
        )

        upperPath.reset()
        lowerPath.reset()
        for (i in 0..bins) {
            val idx = ((i * data.size) / bins).coerceIn(0, data.lastIndex)
            val amp = data[idx] * size.height * 0.28f * bassScale
            val x = i * stepX
            if (i == 0) {
                upperPath.moveTo(x, midY - amp)
                lowerPath.moveTo(x, midY + amp)
            } else {
                upperPath.lineTo(x, midY - amp)
                lowerPath.lineTo(x, midY + amp)
            }
            if (i % 4 == 0) {
                drawLine(
                    color = NeonCyan.copy(alpha = 0.35f + data[idx] * 0.6f),
                    start = Offset(x, midY - amp * 1.15f),
                    end = Offset(x, midY + amp * 1.15f),
                    strokeWidth = if (features.isKick) 4f else 2f,
                    cap = StrokeCap.Round
                )
            }
        }
        drawPath(upperPath, color = NeonCyan.copy(alpha = 0.9f), style = Stroke(width = 4f))
        drawPath(lowerPath, color = Color.White.copy(alpha = 0.7f), style = Stroke(width = 3f))

        if (profile != TvPerformanceProfile.SLOW && features.kickPulse > 0.1f) {
            val kickR = size.minDimension * (0.12f + (1f - features.kickPulse) * 0.22f)
            drawCircle(
                color = NeonCyan.copy(alpha = features.kickPulse * 0.45f),
                radius = kickR,
                center = Offset(size.width / 2f, midY),
                style = Stroke(width = 3f + features.kickPulse * 5f)
            )
        }
        // Subtle tick sweep
        val sweepX = ((elapsedSec * 90f) % size.width)
        drawLine(
            color = NeonMagenta.copy(alpha = 0.25f),
            start = Offset(sweepX, midY - 24f),
            end = Offset(sweepX, midY + 24f),
            strokeWidth = 2f
        )
    }

    fun drawStrobe(
        scope: DrawScope,
        features: MusicFeatures,
        elapsedSec: Float,
        profile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
    ) = with(scope) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val pulse = features.beatPulse

        // Shutter blinds background
        val blindCount = if (profile == TvPerformanceProfile.SLOW) 6 else 12
        val blindH = size.height / blindCount
        for (i in 0 until blindCount) {
            val open = (0.15f + features.bass * 0.65f + if (i % 2 == 0) pulse * 0.2f else 0f).coerceIn(0.05f, 0.9f)
            drawRect(
                color = Color.White.copy(alpha = 0.05f + pulse * 0.09f),
                topLeft = Offset(0f, i * blindH),
                size = Size(size.width, blindH * open * 0.55f)
            )
        }

        // Crosshair laser lines
        drawLine(
            color = NeonCyan.copy(alpha = 0.35f + pulse * 0.65f),
            start = Offset(0f, cy),
            end = Offset(size.width, cy),
            strokeWidth = 2f + pulse * 6f
        )
        drawLine(
            color = NeonMagenta.copy(alpha = 0.35f + pulse * 0.65f),
            start = Offset(cx, 0f),
            end = Offset(cx, size.height),
            strokeWidth = 2f + pulse * 6f
        )

        // EQ shutter columns
        val cols = if (profile == TvPerformanceProfile.SLOW) 8 else 16
        val colW = size.width / cols
        for (i in 0 until cols) {
            val bin = (i * features.frequencyData.size) / cols
            val v = features.frequencyData.getOrElse(bin) { 0f }
            val h = v * size.height * 0.42f
            drawRect(
                color = if (i % 2 == 0) Color.White.copy(alpha = 0.45f) else NeonCyan.copy(alpha = 0.4f),
                topLeft = Offset(i * colW + 4f, cy - h / 2f),
                size = Size(colW - 8f, h)
            )
        }

        // Rotating center strobe ring
        val r = size.minDimension * (0.18f + pulse * 0.14f)
        drawCircle(
            color = Color.White.copy(alpha = 0.6f + pulse * 0.4f),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 3f + features.kickPulse * 8f)
        )
        val ang = elapsedSec * 2.5f
        drawCircle(
            color = NeonMagenta,
            radius = 8f + pulse * 10f,
            center = Offset(cx + cos(ang) * r, cy + sin(ang) * r)
        )
    }

    fun drawCyber(
        scope: DrawScope,
        features: MusicFeatures,
        elapsedSec: Float,
        profile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
    ) = with(scope) {
        val w = size.width
        val h = size.height
        val horizonY = h * 0.56f
        val cx = w / 2f

        // Sky glow
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF0A0218), Color(0xFF2B0A3D), Color(0xFF090212)),
                startY = 0f,
                endY = horizonY
            ),
            size = Size(w, horizonY)
        )

        // Retro synthwave sun with horizontal blind slices
        val sunR = size.minDimension * (0.21f + features.bass * 0.05f)
        val sunCenter = Offset(cx, horizonY - sunR * 0.35f)
        drawCircle(
            brush = Brush.verticalGradient(
                colors = listOf(NeonYellow, Color(0xFFFF5E00), NeonMagenta),
                startY = sunCenter.y - sunR,
                endY = sunCenter.y + sunR
            ),
            radius = sunR,
            center = sunCenter
        )
        // Cutouts on lower sun
        val sliceCount = if (profile == TvPerformanceProfile.SLOW) 3 else 5
        for (i in 0..sliceCount) {
            val sliceY = sunCenter.y + sunR * (0.1f + i * 0.15f)
            val sliceH = (3f + i * 2.2f)
            drawRect(
                color = Color(0xFF1A0526),
                topLeft = Offset(cx - sunR, sliceY),
                size = Size(sunR * 2f, sliceH)
            )
        }

        // Horizon EQ pillars
        val eqCount = if (profile == TvPerformanceProfile.SLOW) 16 else 32
        val eqW = w / eqCount
        for (i in 0 until eqCount) {
            val bin = (i * features.frequencyData.size) / eqCount
            val v = features.frequencyData.getOrElse(bin) { 0f }
            val barH = v * h * 0.22f
            drawRect(
                color = if (i % 2 == 0) NeonCyan.copy(alpha = 0.72f) else NeonMagenta.copy(alpha = 0.68f),
                topLeft = Offset(i * eqW + 2f, horizonY - barH),
                size = Size(eqW - 4f, barH)
            )
        }

        // Perspective scrolling 3D grid
        val gridCols = if (profile == TvPerformanceProfile.SLOW) 6 else 12
        for (i in -gridCols..gridCols) {
            val topX = cx + i * (w * 0.028f)
            val botX = cx + i * (w * 0.14f)
            drawLine(
                color = NeonCyan.copy(alpha = 0.55f + features.beatPulse * 0.35f),
                start = Offset(topX, horizonY),
                end = Offset(botX, h),
                strokeWidth = 2f
            )
        }
        val rows = if (profile == TvPerformanceProfile.SLOW) 5 else 10
        val scroll = (elapsedSec * (1.2f + features.bass * 1.4f)) % 1f
        for (i in 0..rows) {
            val t = ((i + scroll) / rows).let { it * it }
            val y = horizonY + t * (h - horizonY)
            drawLine(
                color = NeonMagenta.copy(alpha = 0.25f + t * 0.65f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.5f + t * 2.5f
            )
        }
    }

    fun drawLiquid(
        scope: DrawScope,
        features: MusicFeatures,
        elapsedSec: Float,
        profile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
    ) = with(scope) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseR = size.minDimension * (0.24f + features.bass * 0.12f)
        val segments = when (profile) {
            TvPerformanceProfile.SLOW -> 40
            TvPerformanceProfile.STANDARD -> 84
            TvPerformanceProfile.HIGH -> 120
        }

        liquidPath.reset()
        for (i in 0..segments) {
            val ang = (i.toFloat() / segments) * 2f * PI.toFloat()
            val bin = ((i * features.frequencyData.size) / segments).coerceIn(0, features.frequencyData.lastIndex)
            val harmonic =
                sin(ang * 3f + elapsedSec * 2.2f) * (12f + features.bass * 45f) +
                    cos(ang * 5f - elapsedSec * 1.8f) * (8f + features.mid * 36f) +
                    features.frequencyData[bin] * (20f + features.high * 40f)
            val r = baseR + harmonic
            val x = cx + cos(ang) * r
            val y = cy + sin(ang) * r
            if (i == 0) liquidPath.moveTo(x, y) else liquidPath.lineTo(x, y)
        }
        liquidPath.close()

        // Outer ambient halo skipped on Low-Power TV
        if (profile != TvPerformanceProfile.SLOW) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(NeonViolet.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = baseR * 2.1f
                ),
                radius = baseR * 2.1f,
                center = Offset(cx, cy)
            )
        }

        // Plasma orb fill
        drawPath(
            path = liquidPath,
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.85f),
                    NeonCyan.copy(alpha = 0.78f),
                    NeonMagenta.copy(alpha = 0.72f),
                    NeonViolet.copy(alpha = 0.35f)
                ),
                center = Offset(cx - baseR * 0.2f, cy - baseR * 0.2f),
                radius = baseR * 1.6f
            )
        )
        drawPath(
            path = liquidPath,
            color = NeonCyan.copy(alpha = 0.9f),
            style = Stroke(width = 4f + features.beatPulse * 4f)
        )
    }

    fun drawSilhouette(
        scope: DrawScope,
        features: MusicFeatures,
        elapsedSec: Float,
        profile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
    ) = with(scope) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h * 0.42f

        val hue = (elapsedSec * 28f + features.bass * 45f) % 360f
        val bgTop = Color.hsv(hue, 0.85f, 0.55f)
        val bgMid = Color.hsv((hue + 55f) % 360f, 0.9f, 0.35f)

        // Radial club backlight
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(bgTop.copy(alpha = 0.85f + features.beatPulse * 0.15f), bgMid, Color.Black),
                center = Offset(cx, cy),
                radius = maxOf(w, h) * 0.75f
            )
        )

        // Radiating light rays
        val rays = if (profile == TvPerformanceProfile.SLOW) 6 else 18
        for (i in 0 until rays) {
            val ang = (i.toFloat() / rays) * 2f * PI.toFloat() + elapsedSec * 0.25f
            val end = Offset(cx + cos(ang) * maxOf(w, h), cy + sin(ang) * maxOf(w, h))
            drawLine(
                color = Color.White.copy(alpha = 0.06f + features.high * 0.12f),
                start = Offset(cx, cy),
                end = end,
                strokeWidth = 18f + features.bass * 24f
            )
        }

        // Bouncing club crowd silhouettes
        val people = if (profile == TvPerformanceProfile.SLOW) 7 else 11
        val slot = w / people
        for (i in 0 until people) {
            val bouncePhase = elapsedSec * (features.bpm / 60f) * PI.toFloat() + i * 0.9f
            val bounce = kotlin.math.abs(sin(bouncePhase)) * (18f + features.bass * 52f)
            val headX = i * slot + slot / 2f
            val baseHeight = h * (0.18f + (i % 3) * 0.05f)
            val shoulderY = h - baseHeight - bounce
            val headR = slot * 0.24f

            // Head
            drawCircle(color = Color.Black, radius = headR, center = Offset(headX, shoulderY - headR * 1.15f))
            // Torso
            drawOval(
                color = Color.Black,
                topLeft = Offset(headX - slot * 0.38f, shoulderY - headR * 0.2f),
                size = Size(slot * 0.76f, h - shoulderY + 60f)
            )
            // Raised arms on energetic beats
            if (i % 2 == 0 || features.energy > 0.55f) {
                val wave = sin(elapsedSec * 5f + i) * 22f
                drawLine(
                    color = Color.Black,
                    start = Offset(headX - slot * 0.26f, shoulderY + 12f),
                    end = Offset(headX - slot * 0.42f + wave * 0.3f, shoulderY - 90f - bounce * 0.5f),
                    strokeWidth = slot * 0.13f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.Black,
                    start = Offset(headX + slot * 0.26f, shoulderY + 12f),
                    end = Offset(headX + slot * 0.42f - wave * 0.3f, shoulderY - 82f - bounce * 0.5f),
                    strokeWidth = slot * 0.13f,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
