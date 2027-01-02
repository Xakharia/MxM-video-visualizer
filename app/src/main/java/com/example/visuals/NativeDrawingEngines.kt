package com.example.visuals

import android.app.ActivityManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.os.Build
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.MusicFeatures
import com.example.data.TvPerformanceProfile
import com.example.data.VisualThemeType
import com.example.data.VisualizerBarsStyle
import kotlinx.coroutines.flow.StateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

private const val TAG = "NativeDrawingEngines"
private const val BAR_COUNT = 32

private fun deviceSupportsGles3(context: Context): Boolean {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
    return am.deviceConfigurationInfo.reqGlEsVersion >= 0x30000
}

private val FULLSCREEN_QUAD = floatArrayOf(
    -1f, -1f,
     1f, -1f,
    -1f,  1f,
     1f,  1f,
)

private const val VERT_SHADER_ES2 = """
attribute vec2 aPos;
varying vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

private const val FRAG_SHADER_ES2 = """
precision mediump float;
varying vec2 vUv;
uniform vec2 uRes;
uniform float uTime;
uniform float uBass;
uniform float uMid;
uniform float uHigh;
uniform float uBeat;
uniform int uOverlay;
uniform int uStyle;
uniform vec3 uPrimary;
uniform vec3 uSecondary;
uniform vec3 uBg;
uniform float uBars[32];

float sampleBar(float x) {
    float f = clamp(x, 0.0, 0.999) * 31.0;
    int idx = int(f);
    float val = 0.0;
    for (int i = 0; i < 32; i++) {
        if (i == idx) val = uBars[i];
    }
    return val;
}

void main() {
    vec2 uv = vUv;
    float barGap = fract(uv.x * 32.0);
    float barMask = smoothstep(0.08, 0.22, barGap) * (1.0 - smoothstep(0.78, 0.92, barGap));
    float barH = clamp(sampleBar(uv.x), 0.02, 1.0);

    if (uOverlay == 1) {
        float col = 0.0;
        if (uStyle == 1) {
            // Mirrored
            float d = abs(uv.y - 0.5) * 2.0;
            float h = barH * 0.72;
            col = smoothstep(h + 0.06, h - 0.04, d) * barMask;
        } else if (uStyle == 2) {
            // Waveform ribbon
            float wave = 0.5 + sin(uv.x * 18.0 + uTime * 3.0) * (0.08 + uBass * 0.14) * barH;
            col = smoothstep(0.055, 0.008, abs(uv.y - wave));
        } else {
            // Bottom spectrum / glow pillars
            float h = barH * 0.62;
            col = smoothstep(h + 0.05, h - 0.04, uv.y) * barMask;
        }
        vec3 rgb = mix(uPrimary, uSecondary, uv.x) * (0.65 + uBeat * 0.35);
        gl_FragColor = vec4(rgb, clamp(col * 0.50, 0.0, 0.55));
    } else {
        vec2 p = (uv - 0.5) * vec2(uRes.x / max(uRes.y, 1.0), 1.0);
        float dist = length(p);
        float ring = smoothstep(0.05, 0.0, abs(dist - (0.22 + uBass * 0.24 + 0.06 * sin(uTime * 2.2))));
        float glow = exp(-dist * (2.6 - uMid * 0.9)) * (0.45 + uBeat * 0.35);
        float eq = smoothstep(barH * 0.42 + 0.03, barH * 0.42 - 0.02, uv.y) * barMask * 0.55;
        vec3 tint = mix(uPrimary, uSecondary, uv.y + sin(uTime * 0.7) * 0.2);
        vec3 col = uBg + tint * (glow + ring * 0.85 + eq);
        gl_FragColor = vec4(col * 0.65, 1.0);
    }
}
"""

private const val VERT_SHADER_ES3 = """#version 300 es
in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

private const val FRAG_SHADER_ES3 = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform vec2 uRes;
uniform float uTime;
uniform float uBass;
uniform float uMid;
uniform float uHigh;
uniform float uBeat;
uniform int uOverlay;
uniform int uStyle;
uniform vec3 uPrimary;
uniform vec3 uSecondary;
uniform vec3 uBg;
uniform float uBars[32];

float sampleSmoothBar(float x) {
    float f = clamp(x, 0.0, 0.999) * 31.0;
    int i0 = int(floor(f));
    int i1 = min(i0 + 1, 31);
    float t = fract(f);
    return mix(uBars[i0], uBars[i1], t);
}

void main() {
    vec2 uv = vUv;
    float barGap = fract(uv.x * 32.0);
    float barMask = smoothstep(0.06, 0.20, barGap) * (1.0 - smoothstep(0.80, 0.94, barGap));
    float barH = clamp(sampleSmoothBar(uv.x), 0.02, 1.0);

    if (uOverlay == 1) {
        float core = 0.0;
        float halo = 0.0;
        if (uStyle == 1) {
            float d = abs(uv.y - 0.5) * 2.0;
            float h = barH * 0.72;
            core = smoothstep(h + 0.02, h - 0.02, d) * barMask;
            halo = exp(-max(d - h, 0.0) * 14.0) * barMask * 0.45;
        } else if (uStyle == 2) {
            float wave = 0.5 + sin(uv.x * 20.0 + uTime * 3.4) * (0.08 + uBass * 0.16) * barH;
            float d = abs(uv.y - wave);
            core = smoothstep(0.026, 0.004, d);
            halo = exp(-d * 26.0) * 0.55;
        } else {
            float h = barH * 0.62;
            core = smoothstep(h + 0.02, h - 0.02, uv.y) * barMask;
            halo = exp(-max(uv.y - h, 0.0) * 14.0) * barMask * 0.42;
        }
        vec3 rgb = mix(uPrimary, uSecondary, uv.x + 0.15 * sin(uTime + uv.y * 4.0));
        rgb += uPrimary * halo * (0.55 + uBeat * 0.45);
        float a = clamp((core * 0.50 + halo * 0.30), 0.0, 0.55);
        fragColor = vec4(rgb * 0.85, a);
    } else {
        vec2 p = (uv - 0.5) * vec2(uRes.x / max(uRes.y, 1.0), 1.0);
        float dist = length(p);
        float ang = atan(p.y, p.x);
        float waveRing = 0.015 * sin(ang * 6.0 + uTime * 2.8) * (0.3 + uMid);
        float r1 = smoothstep(0.032, 0.0, abs(dist - (0.20 + uBass * 0.25 + waveRing)));
        float r2 = smoothstep(0.045, 0.0, abs(dist - (0.38 + uHigh * 0.16 - waveRing)));
        float plasma = 0.5 + 0.5 * sin(p.x * 5.0 + uTime) * cos(p.y * 5.0 - uTime * 0.7);
        float glow = exp(-dist * (2.2 - uBeat * 0.6)) * (0.48 + plasma * 0.22);
        float eq = smoothstep(barH * 0.45 + 0.025, barH * 0.45 - 0.015, uv.y) * barMask * 0.6;
        vec3 c1 = mix(uPrimary, uSecondary, plasma);
        vec3 col = uBg + c1 * (glow + r1 * 0.9 + eq) + uSecondary * r2 * 0.5;
        fragColor = vec4(col * 0.65, 1.0);
    }
}
"""

private class ClubGlRenderer(
    private val useEs3: Boolean,
    private val featuresFlow: StateFlow<MusicFeatures>,
) : GLSurfaceView.Renderer {
    @Volatile var overlayMode: Boolean = true
    @Volatile var barsStyle: VisualizerBarsStyle = VisualizerBarsStyle.MIRRORED
    @Volatile var primaryColor: Color = Color(0xFF287C8F)
    @Volatile var secondaryColor: Color = Color(0xFF7B2D5C)
    @Volatile var bgColor: Color = Color.Black
    @Volatile var tvProfile: TvPerformanceProfile = TvPerformanceProfile.STANDARD
    @Volatile var motionBlur: Float = 0.55f

    private var program = 0
    private var uRes = -1
    private var uTime = -1
    private var uBass = -1
    private var uMid = -1
    private var uHigh = -1
    private var uBeat = -1
    private var uOverlay = -1
    private var uStyle = -1
    private var uPrimary = -1
    private var uSecondary = -1
    private var uBg = -1
    private var uBars = -1
    private var aPos = -1
    private var startNs = 0L
    private var viewW = 1f
    private var viewH = 1f
    private val barsBuffer = FloatArray(BAR_COUNT)
    private val quadBuffer: FloatBuffer = ByteBuffer.allocateDirect(FULLSCREEN_QUAD.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(FULLSCREEN_QUAD)
            position(0)
        }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        startNs = System.nanoTime()
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val vsSrc = if (useEs3) VERT_SHADER_ES3 else VERT_SHADER_ES2
        val fsSrc = if (useEs3) FRAG_SHADER_ES3 else FRAG_SHADER_ES2
        program = compileProgram(vsSrc, fsSrc)
        if (program == 0 && useEs3) {
            // Safe fallback if driver fails ES 3.00 shader compilation
            program = compileProgram(VERT_SHADER_ES2, FRAG_SHADER_ES2)
        }
        if (program != 0) {
            aPos = GLES20.glGetAttribLocation(program, "aPos")
            uRes = GLES20.glGetUniformLocation(program, "uRes")
            uTime = GLES20.glGetUniformLocation(program, "uTime")
            uBass = GLES20.glGetUniformLocation(program, "uBass")
            uMid = GLES20.glGetUniformLocation(program, "uMid")
            uHigh = GLES20.glGetUniformLocation(program, "uHigh")
            uBeat = GLES20.glGetUniformLocation(program, "uBeat")
            uOverlay = GLES20.glGetUniformLocation(program, "uOverlay")
            uStyle = GLES20.glGetUniformLocation(program, "uStyle")
            uPrimary = GLES20.glGetUniformLocation(program, "uPrimary")
            uSecondary = GLES20.glGetUniformLocation(program, "uSecondary")
            uBg = GLES20.glGetUniformLocation(program, "uBg")
            uBars = GLES20.glGetUniformLocation(program, "uBars")
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1).toFloat()
        viewH = height.coerceAtLeast(1).toFloat()
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (program == 0) return

        val f = featuresFlow.value
        val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000f)
        val freq = f.frequencyData
        val step = (freq.size.toFloat() / BAR_COUNT).coerceAtLeast(1f)
        val trailRelease = (0.45f + motionBlur.coerceIn(0f, 0.95f) * 0.48f).coerceIn(0.45f, 0.93f)
        for (i in 0 until BAR_COUNT) {
            val idx = (i * step).toInt().coerceIn(0, freq.lastIndex)
            val prev = barsBuffer[i]
            val target = freq[idx].coerceIn(0.02f, 1f)
            barsBuffer[i] = if (target >= prev) {
                prev * 0.25f + target * 0.75f
            } else {
                prev * trailRelease + target * (1f - trailRelease)
            }
        }

        val styleInt = when (barsStyle) {
            VisualizerBarsStyle.MIRRORED -> 1
            VisualizerBarsStyle.WAVEFORM -> 2
            else -> 0
        }

        if (useEs3) {
            GLES30.glUseProgram(program)
        } else {
            GLES20.glUseProgram(program)
        }
        GLES20.glUniform2f(uRes, viewW, viewH)
        GLES20.glUniform1f(uTime, elapsed)
        GLES20.glUniform1f(uBass, f.bass.coerceIn(0f, 1f))
        GLES20.glUniform1f(uMid, f.mid.coerceIn(0f, 1f))
        GLES20.glUniform1f(uHigh, f.high.coerceIn(0f, 1f))
        GLES20.glUniform1f(uBeat, f.beatPulse.coerceIn(0f, 1f))
        GLES20.glUniform1i(uOverlay, if (overlayMode) 1 else 0)
        GLES20.glUniform1i(uStyle, styleInt)
        GLES20.glUniform3f(uPrimary, primaryColor.red, primaryColor.green, primaryColor.blue)
        GLES20.glUniform3f(uSecondary, secondaryColor.red, secondaryColor.green, secondaryColor.blue)
        GLES20.glUniform3f(uBg, bgColor.red, bgColor.green, bgColor.blue)
        GLES20.glUniform1fv(uBars, BAR_COUNT, barsBuffer, 0)

        quadBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quadBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos)
    }

    private fun compileProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        if (fs == 0) {
            GLES20.glDeleteShader(vs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            Log.e(TAG, "GL link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "GL shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}

@Composable
fun GlVisualizerOverlay(
    requestEs3: Boolean,
    overlayMode: Boolean,
    featuresFlow: StateFlow<MusicFeatures>,
    barsStyle: VisualizerBarsStyle = VisualizerBarsStyle.MIRRORED,
    primaryColor: Color = Color(0xFF287C8F),
    secondaryColor: Color = Color(0xFF7B2D5C),
    bgColor: Color = Color.Black,
    tvProfile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
    motionBlur: Float = 0.55f,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val actualEs3 = remember(requestEs3, context) { requestEs3 && deviceSupportsGles3(context) }
    val renderer = remember(actualEs3, featuresFlow) { ClubGlRenderer(actualEs3, featuresFlow) }

    renderer.overlayMode = overlayMode
    renderer.barsStyle = barsStyle
    renderer.primaryColor = primaryColor
    renderer.secondaryColor = secondaryColor
    renderer.bgColor = bgColor
    renderer.tvProfile = tvProfile
    renderer.motionBlur = motionBlur

    val glView = remember(actualEs3) {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(if (actualEs3) 3 else 2)
            setEGLConfigChooser(8, 8, 8, 8, 0, 0)
            holder.setFormat(PixelFormat.TRANSLUCENT)
            setZOrderMediaOverlay(true)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { glView.onPause() }
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier.fillMaxSize()
    )
}

/**
 * Dedicated SurfaceView hardware canvas visualizer that draws outside Compose recomposition
 * for minimal CPU overhead on older Android TV devices.
 */
@Composable
fun SurfaceHardwareVisualizerOverlay(
    overlayMode: Boolean,
    featuresFlow: StateFlow<MusicFeatures>,
    theme: VisualThemeType = VisualThemeType.VIDEO_DANCERS,
    barsStyle: VisualizerBarsStyle = VisualizerBarsStyle.MIRRORED,
    primaryColor: Color = Color(0xFF287C8F),
    secondaryColor: Color = Color(0xFF7B2D5C),
    bgColor: Color = Color.Black,
    fpsLimit: Int = 60,
    blurAmount: Float = 4f,
    motionBlur: Float = 0.55f,
    modifier: Modifier = Modifier,
) {
    val stateHolder = remember {
        SurfaceVisualizerState()
    }
    stateHolder.overlayMode = overlayMode
    stateHolder.barsStyle = barsStyle
    stateHolder.primaryColor = primaryColor
    stateHolder.secondaryColor = secondaryColor
    stateHolder.bgColor = bgColor
    stateHolder.fpsLimit = fpsLimit
    stateHolder.theme = theme
    stateHolder.blurAmount = blurAmount
    stateHolder.motionBlur = motionBlur

    val context = LocalContext.current
    val surfaceView = remember {
        SurfaceView(context).apply {
            holder.setFormat(PixelFormat.TRANSLUCENT)
            setZOrderMediaOverlay(true)
        }
    }

    DisposableEffect(surfaceView, featuresFlow) {
        var running = false
        var worker: Thread? = null

        val callback = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                running = true
                worker = Thread {
                    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
                    val smoothed = FloatArray(BAR_COUNT)
                    while (running) {
                        val frameStart = System.nanoTime()
                        val canvas: Canvas? = runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) holder.lockHardwareCanvas()
                            else holder.lockCanvas()
                        }.getOrNull()

                        if (canvas != null) {
                            try {
                                val w = canvas.width.toFloat()
                                val h = canvas.height.toFloat()
                                if (stateHolder.overlayMode) {
                                    canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                                } else {
                                    val bg = stateHolder.bgColor
                                    canvas.drawARGB(
                                        255,
                                        (bg.red * 255).toInt(),
                                        (bg.green * 255).toInt(),
                                        (bg.blue * 255).toInt(),
                                    )
                                }

                                val f = featuresFlow.value
                                val freq = f.frequencyData
                                val step = (freq.size.toFloat() / BAR_COUNT).coerceAtLeast(1f)
                                val slotW = w / BAR_COUNT
                                val barW = slotW * 0.62f
                                val pCol = stateHolder.primaryColor
                                val sCol = stateHolder.secondaryColor
                                val alpha = if (stateHolder.overlayMode) 128 else 160
                                val trailDecay = (0.48f + stateHolder.motionBlur.coerceIn(0f, 0.95f) * 0.46f).coerceIn(0.48f, 0.94f)
                                val haloPad = (stateHolder.blurAmount.coerceIn(0f, 16f) * 1.15f)

                                for (i in 0 until BAR_COUNT) {
                                    val idx = (i * step).toInt().coerceIn(0, freq.lastIndex)
                                    val target = freq[idx].coerceIn(0.03f, 1f)
                                    val prev = smoothed[i]
                                    val valH = if (target >= prev) {
                                        prev * 0.25f + target * 0.75f
                                    } else {
                                        prev * trailDecay + target * (1f - trailDecay)
                                    }
                                    smoothed[i] = valH
                                    val t = i.toFloat() / (BAR_COUNT - 1)
                                    val cr = ((pCol.red + (sCol.red - pCol.red) * t) * 255).toInt().coerceIn(0, 255)
                                    val cg = ((pCol.green + (sCol.green - pCol.green) * t) * 255).toInt().coerceIn(0, 255)
                                    val cb = ((pCol.blue + (sCol.blue - pCol.blue) * t) * 255).toInt().coerceIn(0, 255)
                                    val left = i * slotW + (slotW - barW) * 0.5f

                                    if (haloPad > 1f) {
                                        barPaint.setARGB((alpha * 0.34f).toInt().coerceIn(0, 120), cr, cg, cb)
                                        if (stateHolder.barsStyle == VisualizerBarsStyle.MIRRORED) {
                                            val halfH = h * valH * 0.36f
                                            val cy = h * 0.5f
                                            canvas.drawRoundRect(
                                                left - haloPad, cy - halfH - haloPad,
                                                left + barW + haloPad, cy + halfH + haloPad,
                                                8f + haloPad, 8f + haloPad, barPaint
                                            )
                                        } else {
                                            val barHeight = h * valH * 0.58f
                                            canvas.drawRoundRect(
                                                left - haloPad, h - barHeight - haloPad,
                                                left + barW + haloPad, h,
                                                8f + haloPad, 8f + haloPad, barPaint
                                            )
                                        }
                                    }

                                    barPaint.setARGB(alpha, cr, cg, cb)
                                    if (stateHolder.barsStyle == VisualizerBarsStyle.MIRRORED) {
                                        val halfH = h * valH * 0.36f
                                        val cy = h * 0.5f
                                        canvas.drawRoundRect(left, cy - halfH, left + barW, cy + halfH, 6f, 6f, barPaint)
                                    } else {
                                        val barHeight = h * valH * 0.58f
                                        canvas.drawRoundRect(left, h - barHeight, left + barW, h, 6f, 6f, barPaint)
                                    }
                                }

                                if (!stateHolder.overlayMode) {
                                    val radius = minOf(w, h) * (0.14f + f.bass * 0.14f)
                                    barPaint.setARGB(
                                        (80 + abs(f.beatPulse) * 90).toInt().coerceIn(0, 180),
                                        (pCol.red * 255).toInt(),
                                        (pCol.green * 255).toInt(),
                                        (pCol.blue * 255).toInt(),
                                    )
                                    canvas.drawCircle(w * 0.5f, h * 0.5f, radius, barPaint)
                                }
                            } finally {
                                runCatching { holder.unlockCanvasAndPost(canvas) }
                            }
                        }

                        val targetMs = when {
                            stateHolder.fpsLimit <= 0 -> 8L
                            stateHolder.fpsLimit <= 30 -> 33L
                            else -> 16L
                        }
                        val elapsedMs = (System.nanoTime() - frameStart) / 1_000_000L
                        val sleepMs = targetMs - elapsedMs
                        if (sleepMs > 0L) {
                            runCatching { Thread.sleep(sleepMs) }
                        }
                    }
                }.apply {
                    isDaemon = true
                    name = "ClubVizSurfaceThread"
                    start()
                }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                running = false
                runCatching { worker?.join(300L) }
                worker = null
            }
        }

        surfaceView.holder.addCallback(callback)
        onDispose {
            running = false
            surfaceView.holder.removeCallback(callback)
            runCatching { worker?.join(300L) }
        }
    }

    AndroidView(
        factory = { surfaceView },
        modifier = modifier.fillMaxSize()
    )
}

private class SurfaceVisualizerState {
    @Volatile var overlayMode: Boolean = true
    @Volatile var barsStyle: VisualizerBarsStyle = VisualizerBarsStyle.MIRRORED
    @Volatile var primaryColor: Color = Color(0xFF287C8F)
    @Volatile var secondaryColor: Color = Color(0xFF7B2D5C)
    @Volatile var bgColor: Color = Color.Black
    @Volatile var fpsLimit: Int = 60
    @Volatile var theme: VisualThemeType = VisualThemeType.VIDEO_DANCERS
    @Volatile var blurAmount: Float = 4f
    @Volatile var motionBlur: Float = 0.55f
}
