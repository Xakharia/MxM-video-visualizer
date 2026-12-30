package com.example.visuals

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.data.MusicFeatures
import com.example.data.StrobeTriggerMode
import com.example.data.TvPerformanceProfile
import kotlin.random.Random

private data class BoltSegment(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val isBranch: Boolean,
)

private data class LightningBolt(
    val segments: List<BoltSegment>,
    val originX: Float,
    val spawnSec: Float,
    val durationSec: Float,
)

private class LightningRuntimeState {
    val bolts = mutableListOf<LightningBolt>()
    var lastStrikeSec = -10f
    var nextManualStrikeSec = 0f
    val mainPath = Path()
    val branchPath = Path()
}

private fun generateLightningBolt(
    spawnSec: Float,
    isLowPower: Boolean,
): LightningBolt {
    val segments = mutableListOf<BoltSegment>()
    val startX = 0.08f + Random.nextFloat() * 0.84f
    val mainSteps = if (isLowPower) 9 else 16
    var curX = startX
    var curY = 0f

    for (i in 1..mainSteps) {
        val nextY = i.toFloat() / mainSteps
        val jitter = (Random.nextFloat() - 0.5f) * 0.14f
        val drift = (startX - 0.5f) * -0.02f
        val nextX = (curX + jitter + drift).coerceIn(0.02f, 0.98f)
        segments.add(BoltSegment(curX, curY, nextX, nextY, isBranch = false))

        // Spawn occasional jagged forks branching off the main bolt
        val branchChance = if (isLowPower) 0.18f else 0.34f
        if (i in 2 until mainSteps - 1 && Random.nextFloat() < branchChance) {
            var bx = nextX
            var by = nextY
            val dir = if (Random.nextBoolean()) 1f else -1f
            val branchSteps = if (isLowPower) 2 else Random.nextInt(3, 6)
            for (b in 1..branchSteps) {
                val nbx = (bx + dir * (0.02f + Random.nextFloat() * 0.055f) + (Random.nextFloat() - 0.5f) * 0.03f).coerceIn(0.01f, 0.99f)
                val nby = (by + 0.045f + Random.nextFloat() * 0.055f).coerceAtMost(1f)
                segments.add(BoltSegment(bx, by, nbx, nby, isBranch = true))
                bx = nbx
                by = nby
                if (by >= 1f) break
            }
        }
        curX = nextX
        curY = nextY
    }

    return LightningBolt(
        segments = segments,
        originX = startX,
        spawnSec = spawnSec,
        durationSec = 0.22f + Random.nextFloat() * 0.22f,
    )
}

@Composable
fun LightningStrobeOverlay(
    enabled: Boolean,
    strobeMode: StrobeTriggerMode,
    strobeColor: Color,
    strobeIntensity: Float,
    strobeSensitivity: Float,
    strobeSpeedHz: Float,
    reducedFlashMode: Boolean,
    features: MusicFeatures,
    elapsedSec: Float,
    tvProfile: TvPerformanceProfile,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return

    val isLowPower = tvProfile == TvPerformanceProfile.SLOW
    val runtime = remember { LightningRuntimeState() }
    val minCooldownSec = if (reducedFlashMode) 0.50f else 0.14f
    val maxAlpha = if (reducedFlashMode) (strobeIntensity * 0.55f).coerceAtMost(0.45f) else strobeIntensity.coerceIn(0.1f, 0.95f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val sinceLast = elapsedSec - runtime.lastStrikeSec
        if (sinceLast < 0f) {
            runtime.lastStrikeSec = elapsedSec - 1f
            runtime.nextManualStrikeSec = elapsedSec
            runtime.bolts.clear()
        }

        val effectiveSinceLast = elapsedSec - runtime.lastStrikeSec
        runtime.bolts.removeAll { (elapsedSec - it.spawnSec) > it.durationSec }

        val shouldStrike = when (strobeMode) {
            StrobeTriggerMode.BASS_BPM -> {
                val threshold = 1.0f - strobeSensitivity.coerceIn(0.05f, 0.9f)
                (features.isKick || features.bass >= threshold) && effectiveSinceLast >= minCooldownSec
            }
            StrobeTriggerMode.MANUAL_SPEED -> {
                val hz = (if (reducedFlashMode) minOf(2f, strobeSpeedHz) else strobeSpeedHz).coerceIn(0.5f, 20f)
                if (elapsedSec >= runtime.nextManualStrikeSec && effectiveSinceLast >= minCooldownSec) {
                    val baseInterval = 1f / hz
                    runtime.nextManualStrikeSec = elapsedSec + baseInterval * (0.55f + Random.nextFloat() * 0.95f)
                    true
                } else false
            }
        }

        if (shouldStrike) {
            runtime.lastStrikeSec = elapsedSec
            val maxSimultaneous = if (isLowPower) 1 else 2
            val strikeCount = if (!isLowPower && Random.nextFloat() < 0.35f) 2 else 1
            repeat(strikeCount) {
                if (runtime.bolts.size >= maxSimultaneous) runtime.bolts.removeAt(0)
                runtime.bolts.add(generateLightningBolt(elapsedSec, isLowPower))
            }
        }

        if (runtime.bolts.isEmpty()) return@Canvas

        val w = size.width
        val h = size.height
        val mainPath = runtime.mainPath
        val branchPath = runtime.branchPath

        runtime.bolts.forEach { bolt ->
            val age = (elapsedSec - bolt.spawnSec).coerceAtLeast(0f)
            val norm = (age / bolt.durationSec).coerceIn(0f, 1f)
            // Quick bright strike, brief secondary flicker, smooth exponential fade
            val flicker = if (norm < 0.15f) 1f else if (norm in 0.25f..0.38f) 0.72f else (1f - norm) * (1f - norm)
            val alpha = (flicker * maxAlpha).coerceIn(0f, 1f)
            if (alpha <= 0.02f) return@forEach

            // Soft localized radial sky glow at the strike origin (no harsh full-screen whiteout)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        strobeColor.copy(alpha = (alpha * 0.26f).coerceIn(0f, 0.28f)),
                        Color.Transparent
                    ),
                    center = Offset(bolt.originX * w, h * 0.18f),
                    radius = maxOf(w, h) * 0.65f
                )
            )

            mainPath.reset()
            branchPath.reset()
            bolt.segments.forEach { seg ->
                val sx1 = seg.x1 * w
                val sy1 = seg.y1 * h
                val sx2 = seg.x2 * w
                val sy2 = seg.y2 * h
                if (seg.isBranch) {
                    branchPath.moveTo(sx1, sy1)
                    branchPath.lineTo(sx2, sy2)
                } else {
                    mainPath.moveTo(sx1, sy1)
                    mainPath.lineTo(sx2, sy2)
                }
            }

            // Outer electric halo glow
            drawPath(
                path = mainPath,
                color = strobeColor.copy(alpha = (alpha * 0.42f).coerceIn(0f, 1f)),
                style = Stroke(width = if (isLowPower) 14f else 24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            if (!isLowPower) {
                drawPath(
                    path = branchPath,
                    color = strobeColor.copy(alpha = (alpha * 0.30f).coerceIn(0f, 1f)),
                    style = Stroke(width = 10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                // Mid glow
                drawPath(
                    path = mainPath,
                    color = strobeColor.copy(alpha = (alpha * 0.72f).coerceIn(0f, 1f)),
                    style = Stroke(width = 9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            // Crisp bright core
            val coreColor = Color(
                red = (strobeColor.red * 0.35f + 0.65f).coerceIn(0f, 1f),
                green = (strobeColor.green * 0.35f + 0.65f).coerceIn(0f, 1f),
                blue = (strobeColor.blue * 0.35f + 0.65f).coerceIn(0f, 1f),
                alpha = alpha,
            )
            drawPath(
                path = mainPath,
                color = coreColor,
                style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = branchPath,
                color = coreColor.copy(alpha = alpha * 0.75f),
                style = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
