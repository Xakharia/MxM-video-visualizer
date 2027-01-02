package com.example.visuals

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.example.data.MusicFeatures
import com.example.data.TvPerformanceProfile
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Normalized bounding rectangle (0..1) of a video tile in the stage layout,
 * used so smoke flows naturally around edges and breaks apart across frames.
 */
data class NormalizedTileRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/**
 * Low-resolution (8x6) luminance + frame-to-frame motion delta grid extracted
 * from the active video texture so bright/moving video regions break smoke apart.
 */
data class VideoMotionField(
    val cols: Int = 8,
    val rows: Int = 6,
    val values: FloatArray = FloatArray(cols * rows),
) {
    fun sample(nx: Float, ny: Float): Float {
        if (values.isEmpty()) return 0f
        val cx = (nx * cols).toInt().coerceIn(0, cols - 1)
        val cy = (ny * rows).toInt().coerceIn(0, rows - 1)
        return values[cy * cols + cx]
    }
}

enum class SmokeLayer {
    BACK,
    FRONT,
}

private class SmokePuff(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var baseRadius: Float,
    var aspect: Float,
    var rotation: Float,
    var rotSpeed: Float,
    var phase: Float,
    var alphaScale: Float,
    var splitOffset: Float,
    var breakup: Float = 0f,
)

private class SmokeSimulationState(
    val layer: SmokeLayer,
    count: Int,
) {
    val puffs = Array(count) { i ->
        val rng = Random(if (layer == SmokeLayer.BACK) 101 + i * 37 else 907 + i * 53)
        SmokePuff(
            x = rng.nextFloat() * 1.2f - 0.1f,
            y = if (layer == SmokeLayer.BACK) rng.nextFloat() else 0.12f + rng.nextFloat() * 0.88f,
            vx = (rng.nextFloat() - 0.5f) * 0.032f + if (layer == SmokeLayer.FRONT) 0.012f else -0.008f,
            vy = -(0.008f + rng.nextFloat() * 0.018f),
            baseRadius = if (layer == SmokeLayer.BACK) {
                0.28f + rng.nextFloat() * 0.24f
            } else {
                0.20f + rng.nextFloat() * 0.19f
            },
            aspect = 1.15f + rng.nextFloat() * 0.55f,
            rotation = rng.nextFloat() * 360f,
            rotSpeed = (rng.nextFloat() - 0.5f) * 8f,
            phase = rng.nextFloat() * (2f * PI.toFloat()),
            alphaScale = 0.65f + rng.nextFloat() * 0.55f,
            splitOffset = 0f,
        )
    }

    var lastFrameNanos = 0L
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val dstRect = RectF()
    var lastTintArgb = 0
}

/**
 * Generates a single soft organic smoke-cloud sprite once using smooth harmonic fBM
 * noise and soft radial falloff — gives realistic heavy smoke at very low GPU cost.
 */
private object SharedSmokeSprite {
    @Volatile
    private var cached: Bitmap? = null

    fun get(): Bitmap {
        return cached ?: synchronized(this) {
            cached ?: createOrganicSmokeBitmap(128).also { cached = it }
        }
    }

    private fun hash2(x: Int, y: Int): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n shl 13)) * 1274126177
        return ((n xor (n shr 16)) and 0x7fffffff).toFloat() / 0x7fffffff.toFloat()
    }

    private fun smoothNoise(x: Float, y: Float): Float {
        val ix = kotlin.math.floor(x).toInt()
        val iy = kotlin.math.floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)

        val a = hash2(ix, iy)
        val b = hash2(ix + 1, iy)
        val c = hash2(ix, iy + 1)
        val d = hash2(ix + 1, iy + 1)

        val top = a + (b - a) * ux
        val bottom = c + (d - c) * ux
        return top + (bottom - top) * uy
    }

    private fun fbm(x: Float, y: Float): Float {
        var sum = 0f
        var amp = 0.52f
        var freq = 1f
        for (o in 0 until 4) {
            sum += amp * smoothNoise(x * freq, y * freq)
            freq *= 2.02f
            amp *= 0.5f
        }
        return sum
    }

    private fun createOrganicSmokeBitmap(size: Int): Bitmap {
        val pixels = IntArray(size * size)
        val half = size * 0.5f
        for (py in 0 until size) {
            val dy = (py - half) / half
            for (px in 0 until size) {
                val dx = (px - half) / half
                val dist = sqrt(dx * dx + dy * dy)
                if (dist >= 1f) {
                    pixels[py * size + px] = 0
                    continue
                }
                // Soft Gaussian radial envelope warped by multi-octave fBM turbulence
                val n1 = fbm(px * 0.045f + 3.1f, py * 0.045f + 7.4f)
                val n2 = fbm(px * 0.095f + n1 * 2.1f, py * 0.095f - n1 * 1.7f)
                val radial = exp(-dist * dist * 3.15f)
                val edgeFade = (1f - dist) * (1f - dist)
                val density = ((n1 * 0.55f + n2 * 0.65f) * radial * (0.45f + 0.75f * edgeFade))
                    .coerceIn(0f, 1f)
                val a = (density * density * 235f).toInt().coerceIn(0, 255)
                // Soft low-brightness grayscale cloud base (tinted gently at draw time)
                pixels[py * size + px] = (a shl 24) or 0x00D8DDE6
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}

/**
 * Very soft, heavy, low-brightness natural smoke drifting behind and between videos.
 * Video tile edges and live video frame motion actively push and break the smoke apart.
 */
@Composable
fun NaturalSmokeOverlay(
    enabled: Boolean,
    layer: SmokeLayer,
    intensity: Float,
    tileRects: List<NormalizedTileRect>,
    motionField: VideoMotionField?,
    features: MusicFeatures,
    primaryColor: Color,
    secondaryColor: Color,
    tvProfile: TvPerformanceProfile,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return

    val puffCount = when (tvProfile) {
        TvPerformanceProfile.SLOW -> if (layer == SmokeLayer.BACK) 7 else 8
        TvPerformanceProfile.STANDARD -> if (layer == SmokeLayer.BACK) 13 else 15
        TvPerformanceProfile.HIGH -> if (layer == SmokeLayer.BACK) 16 else 18
    }

    val sim = remember(layer, puffCount) { SmokeSimulationState(layer, puffCount) }
    val sprite = remember { SharedSmokeSprite.get() }
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(enabled, layer) {
        while (true) {
            withFrameNanos { nanos ->
                frameTick = nanos
            }
        }
    }

    // Heavy low-brightness charcoal/slate tint softly influenced by the active videos
    val tintColor = remember(primaryColor, secondaryColor, layer) {
        val mixP = if (layer == SmokeLayer.BACK) 0.24f else 0.18f
        val mixS = if (layer == SmokeLayer.BACK) 0.16f else 0.12f
        val base = if (layer == SmokeLayer.BACK) 0.15f else 0.20f
        val r = (base + primaryColor.red * mixP + secondaryColor.red * mixS).coerceIn(0.08f, 0.36f)
        val g = (base + primaryColor.green * mixP + secondaryColor.green * mixS).coerceIn(0.08f, 0.36f)
        val b = (base + 0.03f + primaryColor.blue * mixP + secondaryColor.blue * mixS).coerceIn(0.10f, 0.40f)
        android.graphics.Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val now = frameTick
        if (now == 0L) return@Canvas
        val rawDt = if (sim.lastFrameNanos == 0L) 0.016f else ((now - sim.lastFrameNanos) / 1_000_000_000f)
        val dt = rawDt.coerceIn(0.004f, 0.05f)
        sim.lastFrameNanos = now
        val timeSec = (now / 1_000_000_000.0).toFloat()

        val w = size.width
        val h = size.height
        val minDim = minOf(w, h)
        val clampedIntensity = intensity.coerceIn(0.15f, 1f)
        val bassCurl = 0.6f + features.bass * 1.15f + features.kickPulse * 0.85f

        val paint = sim.paint
        if (sim.lastTintArgb != tintColor) {
            paint.colorFilter = PorterDuffColorFilter(tintColor, PorterDuff.Mode.MULTIPLY)
            sim.lastTintArgb = tintColor
        }

        drawIntoCanvas { composeCanvas ->
            val nativeCanvas = composeCanvas.nativeCanvas
            val dst = sim.dstRect

            for (i in sim.puffs.indices) {
                val p = sim.puffs[i]

                // Slow organic curl turbulence drift
                val curlX = sin(timeSec * 0.32f + p.phase + p.y * 4.2f) * 0.014f * bassCurl
                val curlY = cos(timeSec * 0.24f + p.phase * 1.3f + p.x * 3.8f) * 0.009f * bassCurl

                var targetBreakup = 0f
                var deflectX = 0f
                var deflectY = 0f

                if (layer == SmokeLayer.FRONT && tileRects.isNotEmpty()) {
                    // Check how each video frame affects the smoke puff:
                    // smoke parts naturally around video borders and pools richly inside gaps!
                    for (t in tileRects.indices) {
                        val r = tileRects[t]
                        val cx = (r.left + r.right) * 0.5f
                        val cy = (r.top + r.bottom) * 0.5f
                        val hw = ((r.right - r.left) * 0.5f).coerceAtLeast(0.01f)
                        val hh = ((r.bottom - r.top) * 0.5f).coerceAtLeast(0.01f)

                        val dx = p.x - cx
                        val dy = p.y - cy
                        val normDx = dx / hw
                        val normDy = dy / hh
                        val inside = kotlin.math.abs(normDx) < 1f && kotlin.math.abs(normDy) < 1f

                        if (inside) {
                            // Smoke inside a video frame softens and breaks into separated wisps
                            val edgeDist = minOf(1f - kotlin.math.abs(normDx), 1f - kotlin.math.abs(normDy))
                            val videoActivity = (motionField?.sample(p.x, p.y) ?: 0.38f).coerceIn(0f, 1f)
                            val localBreak = (0.35f + videoActivity * 0.65f) * (0.45f + edgeDist * 0.75f)
                            if (localBreak > targetBreakup) targetBreakup = localBreak

                            val pushDirX = if (dx >= 0f) 1f else -1f
                            val pushMag = (0.012f + videoActivity * 0.036f + features.kickPulse * 0.018f) *
                                (1f - edgeDist * 0.35f)
                            deflectX += pushDirX * pushMag
                            deflectY -= videoActivity * 0.010f
                        } else if (kotlin.math.abs(normDx) < 1.28f && kotlin.math.abs(normDy) < 1.15f) {
                            // Right along the edge / gap between videos: curl around smoothly
                            val edgeProximity = 1f - (kotlin.math.abs(normDx) - 1f).coerceIn(0f, 0.28f) / 0.28f
                            deflectY -= 0.008f * edgeProximity * (0.6f + features.bass)
                            // Slow down slightly in the gap so smoke lingers between videos
                            targetBreakup = maxOf(targetBreakup, 0.08f * edgeProximity)
                        }
                    }
                }

                // Smoothly interpolate breakup / parting state so smoke shears organically
                p.breakup += (targetBreakup - p.breakup) * (dt * 3.8f).coerceAtMost(1f)
                val targetSplit = p.breakup * (0.065f + features.bass * 0.035f)
                p.splitOffset += (targetSplit - p.splitOffset) * (dt * 3.2f).coerceAtMost(1f)

                p.x += (p.vx + curlX + deflectX) * dt
                p.y += (p.vy + curlY + deflectY) * dt
                p.rotation = (p.rotation + (p.rotSpeed + p.breakup * 10f) * dt) % 360f

                // Wrap softly off-screen so heavy smoke flows endlessly with no pops
                val margin = p.baseRadius * 0.9f
                if (p.x < -margin) p.x = 1f + margin * 0.9f
                if (p.x > 1f + margin) p.x = -margin * 0.9f
                if (p.y < -margin * 0.7f) {
                    p.y = 1f + margin * 0.75f
                    p.x = (p.x + 0.37f) % 1.1f - 0.05f
                }
                if (p.y > 1f + margin) p.y = -margin * 0.5f

                // Very soft, heavy, low-brightness alpha (heavier at lower half & between videos)
                val baseLayerAlpha = if (layer == SmokeLayer.BACK) 0.24f else 0.19f
                val verticalWeight = if (layer == SmokeLayer.BACK) {
                    0.55f + 0.55f * p.y.coerceIn(0f, 1f)
                } else {
                    0.45f + 0.65f * p.y.coerceIn(0f, 1f)
                }
                val visibilityAfterBreak = (1f - p.breakup * 0.48f).coerceIn(0.28f, 1f)
                val drawAlpha = (baseLayerAlpha * clampedIntensity * p.alphaScale * verticalWeight * visibilityAfterBreak)
                    .coerceIn(0.02f, 0.34f)
                paint.alpha = (drawAlpha * 255f).toInt()

                val px = p.x * w
                val py = p.y * h
                val radiusPx = p.baseRadius * minDim * (0.95f + 0.10f * sin(timeSec * 0.5f + p.phase))
                val rx = radiusPx * p.aspect
                val ry = radiusPx

                if (layer == SmokeLayer.FRONT && p.breakup > 0.22f) {
                    // Draw split wispy halves drifting apart when a video frame breaks through the smoke
                    val shift = p.splitOffset * w
                    val splitAlpha = (paint.alpha * 0.74f).toInt().coerceIn(8, 255)
                    paint.alpha = splitAlpha

                    nativeCanvas.save()
                    nativeCanvas.translate(px - shift, py)
                    nativeCanvas.rotate(p.rotation - 14f * p.breakup)
                    dst.set(-rx * 0.78f, -ry * 0.68f, rx * 0.78f, ry * 0.68f)
                    nativeCanvas.drawBitmap(sprite, null, dst, paint)
                    nativeCanvas.restore()

                    nativeCanvas.save()
                    nativeCanvas.translate(px + shift, py + shift * 0.12f)
                    nativeCanvas.rotate(p.rotation + 16f * p.breakup)
                    dst.set(-rx * 0.72f, -ry * 0.64f, rx * 0.72f, ry * 0.64f)
                    nativeCanvas.drawBitmap(sprite, null, dst, paint)
                    nativeCanvas.restore()
                } else {
                    nativeCanvas.save()
                    nativeCanvas.translate(px, py)
                    nativeCanvas.rotate(p.rotation)
                    dst.set(-rx, -ry, rx, ry)
                    nativeCanvas.drawBitmap(sprite, null, dst, paint)
                    nativeCanvas.restore()
                }
            }
        }
    }
}
