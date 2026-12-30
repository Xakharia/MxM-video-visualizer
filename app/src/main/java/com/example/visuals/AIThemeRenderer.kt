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
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.data.AIThemeConfig
import com.example.data.AIThemeGeometry
import com.example.data.MusicFeatures
import com.example.ui.theme.parseHexColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class AiParticle(
    var angle: Float,
    var orbit: Float,
    var speed: Float,
    var size: Float,
    var phase: Float,
    var colorIdx: Int,
)

/**
 * Renders all 9 generative AI Visualizer geometries using the structured
 * AIThemeConfig returned by Gemini via Firebase AI Logic.
 */
class AIThemeRenderer {
    private val particles = mutableListOf<AiParticle>()
    private var lastCount = 0

    private fun ensureParticles(count: Int, paletteSize: Int) {
        val safe = count.coerceIn(16, 180)
        if (lastCount == safe && particles.isNotEmpty()) return
        particles.clear()
        val rng = Random(42)
        for (i in 0 until safe) {
            particles.add(
                AiParticle(
                    angle = (i.toFloat() / safe) * 2f * PI.toFloat(),
                    orbit = 0.08f + rng.nextFloat() * 0.44f,
                    speed = 0.4f + rng.nextFloat() * 1.2f,
                    size = 2.5f + rng.nextFloat() * 6f,
                    phase = rng.nextFloat() * 2f * PI.toFloat(),
                    colorIdx = i % maxOf(1, paletteSize),
                )
            )
        }
        lastCount = safe
    }

    fun draw(
        scope: DrawScope,
        config: AIThemeConfig,
        features: MusicFeatures,
        elapsedSec: Float,
    ) = with(scope) {
        val palette = config.palette.map { parseHexColor(it) }.ifEmpty {
            listOf(Color(0xFF00F0FF), Color(0xFFFF007F), Color(0xFF7928CA), Color(0xFF00FF88), Color(0xFFFFE600))
        }
        val bg = parseHexColor(config.backgroundColor, Color(0xFF04020A))
        drawRect(color = bg)

        ensureParticles(config.elementCount, palette.size)

        val bass = (features.bass * config.audioScale).coerceIn(0f, 1.8f)
        val mid = (features.mid * config.audioScale).coerceIn(0f, 1.8f)
        val high = (features.high * config.audioScale).coerceIn(0f, 1.8f)
        val kick = (features.kickPulse * config.audioScale).coerceIn(0f, 1.8f)
        val beat = (features.beatPulse * config.audioScale).coerceIn(0f, 1.8f)

        val shakeX = if (config.kickReaction == "camera_shake" && kick > 0.25f) {
            sin(elapsedSec * 90f) * kick * 12f
        } else 0f
        val shakeY = if (config.kickReaction == "camera_shake" && kick > 0.25f) {
            cos(elapsedSec * 77f) * kick * 10f
        } else 0f
        val zoom = if (config.kickReaction == "zoom_punch") 1f + kick * 0.08f else 1f

        val t = elapsedSec * config.speed.coerceIn(0.2f, 4f)

        withTransform({
            translate(shakeX, shakeY)
            scale(zoom, zoom, Offset(size.width / 2f, size.height / 2f))
        }) {
            when (config.geometry) {
                AIThemeGeometry.TUNNEL -> drawTunnel(this, palette, config, bass, beat, t)
                AIThemeGeometry.PARTICLES_ORBIT -> drawOrbit(this, palette, config, bass, mid, beat, t)
                AIThemeGeometry.WAVEFORM_MESH -> drawWaveMesh(this, palette, config, features, bass, t)
                AIThemeGeometry.MANDALA_FRACTAL -> drawMandala(this, palette, config, bass, mid, beat, t)
                AIThemeGeometry.MATRIX_CASCADE -> drawMatrix(this, palette, config, high, beat, t)
                AIThemeGeometry.AURORA_WAVES -> drawAurora(this, palette, config, bass, mid, t)
                AIThemeGeometry.PLASMA_BLOBS -> drawPlasmaBlobs(this, palette, config, bass, mid, t)
                AIThemeGeometry.EQUALIZER_PILLARS -> drawEqPillars(this, palette, config, features, t)
                AIThemeGeometry.SOUND_RINGS -> drawSoundRings(this, palette, config, bass, beat, t)
            }

            if (config.trebleReaction == "sparkle" && high > 0.12f) {
                val sparkCount = (10 + (high * 22).toInt()).coerceAtMost(36)
                for (i in 0 until sparkCount) {
                    val sx = ((sin(i * 19.7f + t * 1.9f) * 0.5f + 0.5f) * size.width)
                    val sy = ((cos(i * 11.3f - t * 1.4f) * 0.5f + 0.5f) * size.height)
                    val sc = palette[i % palette.size]
                    drawCircle(
                        color = sc.copy(alpha = (0.35f + high * 0.5f).coerceIn(0f, 1f)),
                        radius = 2f + high * 4f,
                        center = Offset(sx, sy)
                    )
                }
            }
        }
    }

    private fun drawTunnel(scope: DrawScope, palette: List<Color>, cfg: AIThemeConfig, bass: Float, beat: Float, t: Float) = with(scope) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = size.minDimension * 0.65f
        val rings = 14
        val sides = cfg.symmetry.coerceIn(3, 12)
        for (i in 0 until rings) {
            val z = ((i.toFloat() / rings) + (t * 0.25f)) % 1f
            val r = z * z * maxR * (1f + bass * 0.25f)
            val rot = t * 0.4f + i * 0.22f
            val color = palette[i % palette.size].copy(alpha = (0.15f + z * 0.85f).coerceIn(0f, 1f))
            val path = Path()
            for (s in 0..sides) {
                val a = rot + (s.toFloat() / sides) * 2f * PI.toFloat()
                val px = cx + cos(a) * r
                val py = cy + sin(a) * r
                if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(path, color = color, style = Stroke(width = cfg.lineThickness + z * 2.5f + beat * 1.5f))
        }
    }

    private fun drawOrbit(scope: DrawScope, palette: List<Color>, cfg: AIThemeConfig, bass: Float, mid: Float, beat: Float, t: Float) = with(scope) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val scale = size.minDimension
        for (p in particles) {
            val a = p.angle + t * p.speed * (0.4f + mid * 0.6f)
            val r = p.orbit * scale * (0.85f + bass * 0.35f)
            val x = cx + cos(a) * r
            val y = cy + sin(a + sin(t + p.phase) * 0.25f) * r
            val c = palette[p.colorIdx % palette.size]
            val radius = p.size * (1f + beat * 0.6f)
            drawCircle(color = c.copy(alpha = 0.28f), radius = radius * 2.2f, center = Offset(x, y))
            drawCircle(color = c.copy(alpha = 0.95f), radius = radius, center = Offset(x, y))
        }
    }

    private fun drawWaveMesh(scope: DrawScope, palette: List<Color>, cfg: AIThemeConfig, features: MusicFeatures, bass: Float, t: Float) = with(scope) {
        val rows = 10
        val cols = 36
        for (r in 0 until rows) {
            val path = Path()
            val yBase = size.height * (0.18f + r * 0.072f)
            for (c in 0..cols) {
                val frac = c.toFloat() / cols
                val bin = (frac * features.frequencyData.lastIndex).toInt().coerceIn(0, features.frequencyData.lastIndex)
                val amp = features.frequencyData[bin] * (45f + bass * 60f)
                val x = frac * size.width
                val y = yBase + sin(frac * 10f + t * 1.4f + r * 0.55f) * (18f + amp)
                if (c == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val color = palette[r % palette.size].copy(alpha = 0.35f + (r.toFloat() / rows) * 0.6f)
            drawPath(path, color = color, style = Stroke(width = cfg.lineThickness))
        }
    }

    private fun drawMandala(scope: DrawScope, palette: List<Color>, cfg: AIThemeConfig, bass: Float, mid: Float, beat: Float, t: Float) = with(scope) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val sym = cfg.symmetry.coerceIn(4, 12)
        val layers = 5
        for (l in 1..layers) {
            val r = size.minDimension * 0.08f * l * (1f + bass * 0.18f)
            val color = palette[(l - 1) % palette.size].copy(alpha = 0.85f)
            for (s in 0 until sym) {
                val ang = (s.toFloat() / sym) * 2f * PI.toFloat() + t * (if (l % 2 == 0) 0.45f else -0.45f)
                val px = cx + cos(ang) * r
                val py = cy + sin(ang) * r
                drawCircle(
                    color = color,
                    radius = (r * 0.28f) * (0.85f + mid * 0.4f + beat * 0.2f),
                    center = Offset(px, py),
                    style = Stroke(width = cfg.lineThickness)
                )
            }
        }
    }

    private fun drawMatrix(scope: DrawScope, palette: List<Color>, cfg: AIThemeConfig, high: Float, beat: Float, t: Float) = with(scope) {
        val cols = 22
        val colW = size.width / cols
        for (i in 0 until cols) {
            val speed = 0.5f + (i % 5) * 0.22f
            val headY = ((t * speed * 0.45f + i * 0.31f) % 1.2f) * size.height
            val c = palette[i % palette.size]
            for (s in 0 until 8) {
                val y = headY - s * 28f
                if (y in -20f..size.height + 20f) {
                    val alpha = ((1f - s / 8f) * (0.65f + high * 0.35f)).coerceIn(0f, 1f)
                    drawRoundRect(
                        color = if (s == 0) Color.White.copy(alpha = 0.9f) else c.copy(alpha = alpha),
                        topLeft = Offset(i * colW + colW * 0.25f, y),
                        size = Size(colW * 0.45f, 16f + beat * 6f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
            }
        }
    }

    private fun drawAurora(scope: DrawScope, palette: List<Color>, cfg: AIThemeConfig, bass: Float, mid: Float, t: Float) = with(scope) {
        for (band in 0 until 4) {
            val path = Path()
            val yBase = size.height * (0.25f + band * 0.16f)
            val c = palette[band % palette.size]
            val steps = 32
            for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val x = frac * size.width
                val y = yBase + sin(frac * 6f + t + band * 1.4f) * (45f + bass * 65f) +
                    cos(frac * 11f - t * 0.7f) * (20f + mid * 30f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, c.copy(alpha = 0.65f), palette[(band + 1) % palette.size].copy(alpha = 0.55f), Color.Transparent)
                ),
                style = Stroke(width = 24f + cfg.glowIntensity * 30f, cap = StrokeCap.Round)
            )
        }
    }

    private fun drawPlasmaBlobs(scope: DrawScope, palette: List<Color>, cfg: AIThemeConfig, bass: Float, mid: Float, t: Float) = with(scope) {
        val blobs = 6
        for (i in 0 until blobs) {
            val cx = size.width * (0.5f + sin(t * (0.4f + i * 0.09f) + i * 2.1f) * 0.34f)
            val cy = size.height * (0.5f + cos(t * (0.35f + i * 0.11f) + i * 1.4f) * 0.3f)
            val r = size.minDimension * (0.14f + bass * 0.1f + (i % 2) * 0.04f + mid * 0.03f)
            val c = palette[i % palette.size]
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.copy(alpha = 0.68f * cfg.glowIntensity.coerceIn(0.4f, 1f)), c.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r
                ),
                radius = r,
                center = Offset(cx, cy)
            )
        }
    }

    private fun drawEqPillars(scope: DrawScope, palette: List<Color>, cfg: AIThemeConfig, features: MusicFeatures, t: Float) = with(scope) {
        val count = 24
        val w = size.width / count
        for (i in 0 until count) {
            val bin = (i * features.frequencyData.size) / count
            val v = features.frequencyData.getOrElse(bin) { 0f }.coerceIn(0.04f, 1f)
            val h = v * size.height * 0.72f
            val c = palette[i % palette.size]
            val pulse = 0.75f + 0.25f * sin(t * 2f + i)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(c.copy(alpha = 0.92f * pulse), c.copy(alpha = 0.15f)),
                    startY = size.height - h,
                    endY = size.height
                ),
                topLeft = Offset(i * w + 4f, size.height - h),
                size = Size((w - 8f).coerceAtLeast(3f), h),
                cornerRadius = CornerRadius(6f, 6f)
            )
        }
    }

    private fun drawSoundRings(scope: DrawScope, palette: List<Color>, cfg: AIThemeConfig, bass: Float, beat: Float, t: Float) = with(scope) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val count = 10
        for (i in 0 until count) {
            val phase = ((i.toFloat() / count) + t * 0.3f) % 1f
            val r = phase * size.minDimension * 0.62f * (1f + bass * 0.25f)
            val c = palette[i % palette.size].copy(alpha = (1f - phase).coerceIn(0f, 1f))
            drawCircle(
                color = c,
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = cfg.lineThickness + beat * 4f)
            )
        }
    }
}
