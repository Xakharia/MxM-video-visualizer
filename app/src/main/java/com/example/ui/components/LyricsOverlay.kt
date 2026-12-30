package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LyricEffect
import com.example.data.LyricFont
import com.example.data.LyricLine
import com.example.data.MusicFeatures
import com.example.lyrics.LyricsService
import com.example.ui.theme.toFontFamily
import kotlin.math.sin

@Composable
fun LyricsOverlay(
    enabled: Boolean,
    lines: List<LyricLine>,
    positionSec: Float,
    activeFonts: List<LyricFont>,
    selectedEffect: LyricEffect,
    features: MusicFeatures,
    elapsedSec: Float,
    modifier: Modifier = Modifier,
) {
    if (!enabled || lines.isEmpty()) return
    val currentIndex = LyricsService.getCurrentLineIndex(lines, positionSec)
    if (currentIndex < 0) return
    val currentLine = lines[currentIndex]

    val font = remember(currentIndex, activeFonts) {
        val pool = activeFonts.ifEmpty { listOf(LyricFont.SYNE) }
        pool[currentIndex % pool.size]
    }
    val effect = remember(currentIndex, selectedEffect) {
        if (selectedEffect == LyricEffect.RANDOM) {
            LyricEffect.CONCRETE_EFFECTS[currentIndex % LyricEffect.CONCRETE_EFFECTS.size]
        } else {
            selectedEffect
        }
    }
    val alignment = remember(currentIndex) {
        when (currentIndex % 3) {
            0 -> Alignment.Center
            1 -> Alignment.BottomCenter
            else -> Alignment.TopCenter
        }
    }

    val (textColor, shadowColor, blur) = when (effect) {
        LyricEffect.FIRE -> Triple(Color(0xFFFFE066), Color(0xFFFF4500), 22f)
        LyricEffect.GLASS -> Triple(Color(0xFFE0F7FF), Color(0xFF80D8FF), 14f)
        LyricEffect.FROZEN -> Triple(Color(0xFFB3E5FC), Color(0xFF00B0FF), 20f)
        LyricEffect.SMOKE -> Triple(Color(0xFFE2E8F0), Color(0xFF64748B), 24f)
        LyricEffect.GLITCH -> Triple(Color(0xFF00FF88), Color(0xFFFF007F), 16f)
        LyricEffect.NEON -> Triple(Color.White, Color(0xFF00F0FF), 26f)
        LyricEffect.HOLOGRAM -> Triple(Color(0xFF7DF9FF), Color(0xFF7928CA), 22f)
        LyricEffect.CHROME -> Triple(Color(0xFFF1F5F9), Color(0xFF94A3B8), 18f)
        LyricEffect.ELECTRIC -> Triple(Color(0xFFFFFF99), Color(0xFF00F0FF), 26f)
        LyricEffect.PERSPECTIVE -> Triple(Color(0xFFFF99CC), Color(0xFFFF007F), 20f)
        LyricEffect.SHATTER -> Triple(Color.White, Color(0xFFFF1744), 18f)
        LyricEffect.LIQUID -> Triple(Color(0xFF64FFDA), Color(0xFF00B8D4), 22f)
        LyricEffect.RANDOM -> Triple(Color.White, Color(0xFF00F0FF), 24f)
    }

    val pulseScale = 1f + features.beatPulse * 0.055f
    val driftY = sin(elapsedSec * 1.4f + currentIndex) * 8f
    val tiltX = if (effect == LyricEffect.PERSPECTIVE) 14f else sin(elapsedSec * 0.9f) * 5f
    val glitchX = if (effect == LyricEffect.GLITCH && features.high > 0.45f) {
        sin(elapsedSec * 48f) * 8f
    } else 0f

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 96.dp),
        contentAlignment = alignment
    ) {
        AnimatedContent(
            targetState = currentLine.text,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.9f)) togetherWith (fadeOut() + scaleOut(targetScale = 1.06f)) },
            label = "lyric_line_anim"
        ) { text ->
            Text(
                text = text,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontFamily = font.toFontFamily(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    lineHeight = 36.sp,
                    color = textColor,
                    letterSpacing = 1.2.sp,
                    shadow = Shadow(
                        color = shadowColor.copy(alpha = 0.9f),
                        offset = Offset(0f, 0f),
                        blurRadius = blur + features.bass * 12f
                    )
                ),
                modifier = Modifier.graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                    translationY = driftY
                    translationX = glitchX
                    rotationX = tiltX
                    cameraDistance = 12f * density
                }
            )
        }
    }
}
