package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.view.SurfaceView
import android.view.TextureView
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.example.R
import com.example.data.DancerClip
import com.example.data.VideoDecoderMode
import com.example.visuals.VideoMotionField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class VideoPalette(
    val primary: Color = Color(0xFF287C8F),
    val secondary: Color = Color(0xFF7B2D5C),
    val accent: Color = Color(0xFF47307A),
)

private object SharedGifImageLoader {
    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        return instance ?: synchronized(this) {
            instance ?: ImageLoader.Builder(context.applicationContext)
                .components {
                    if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory())
                    else add(GifDecoder.Factory())
                }
                .build()
                .also { instance = it }
        }
    }
}

/**
 * Prefers GPU / hardware-accelerated MediaCodec video decoders first,
 * prioritizing multi-instance hardware decoders when multiple video tiles
 * play concurrently on Android TV.
 */
@OptIn(UnstableApi::class)
private fun buildGpuExoPlayer(
    context: Context,
    decoderMode: VideoDecoderMode,
    preferMultiInstance: Boolean,
    fitMode: String,
): ExoPlayer {
    val hwFirstSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val decoders = MediaCodecSelector.DEFAULT.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder
        )
        if (decoders.size <= 1 || decoderMode == VideoDecoderMode.AUTO_COMPAT) decoders
        else {
            decoders.sortedWith(
                compareBy<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> { info ->
                    val isSoftware = info.name.startsWith("OMX.google.", ignoreCase = true) ||
                        info.name.startsWith("c2.android.", ignoreCase = true) ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !info.hardwareAccelerated)
                    if (isSoftware) 1 else 0
                }.thenBy { info ->
                    if (!preferMultiInstance) 0
                    else {
                        val maxInstances = runCatching { info.capabilities?.maxSupportedInstances ?: 1 }.getOrDefault(1)
                        if (maxInstances >= 2) 0 else 1
                    }
                }
            )
        }
    }

    val renderersFactory = DefaultRenderersFactory(context)
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        .setEnableDecoderFallback(true)
        .setEnableAudioTrackPlaybackParams(false)
        .forceEnableMediaCodecAsynchronousQueueing()
        .setMediaCodecSelector(hwFirstSelector)

    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            /* minBufferMs = */ 4000,
            /* maxBufferMs = */ 12000,
            /* bufferForPlaybackMs = */ 600,
            /* bufferForPlaybackAfterRebufferMs = */ 1200
        )
        .setBackBuffer(2000, /* retainBackBufferFromKeyframe = */ true)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    return ExoPlayer.Builder(context, renderersFactory)
        .setLoadControl(loadControl)
        .setHandleAudioBecomingNoisy(false)
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            // Disable audio & text tracks completely so muted video tiles never consume
            // audio decoders, AudioTrack mixer slots, or cause A/V clock stutter on TV.
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
            videoScalingMode = if (fitMode == "fill") {
                C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
            } else {
                C.VIDEO_SCALING_MODE_SCALE_TO_FIT
            }
            playWhenReady = true
        }
}

private data class VideoAspectState(
    var videoWidth: Int = 0,
    var videoHeight: Int = 0,
    var pixelRatio: Float = 1f,
    var fitMode: String = "fit",
    var attachedView: TextureView? = null,
    var attachedSurfaceView: SurfaceView? = null,
)

private fun applyAspectTransform(view: TextureView, state: VideoAspectState) {
    val viewW = view.width.toFloat()
    val viewH = view.height.toFloat()
    if (viewW <= 0f || viewH <= 0f || state.videoWidth <= 0 || state.videoHeight <= 0) return

    val videoRatio = (state.videoWidth * state.pixelRatio) / state.videoHeight.toFloat()
    val viewRatio = viewW / viewH

    val scaleX: Float
    val scaleY: Float
    if (state.fitMode == "fill") {
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        }
    } else {
        // Exact native aspect ratio with no cropping or stretching
        if (videoRatio > viewRatio) {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        } else {
            scaleX = videoRatio / viewRatio
            scaleY = 1f
        }
    }

    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewW * 0.5f, viewH * 0.5f)
    view.setTransform(matrix)
}

private fun extractDarkVideoPalette(bitmap: Bitmap): VideoPalette {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

    val buckets = 12
    val weightSum = FloatArray(buckets)
    val satSum = FloatArray(buckets)
    val valSum = FloatArray(buckets)
    val count = IntArray(buckets)
    val hsv = FloatArray(3)
    var totalLum = 0f

    for (px in pixels) {
        android.graphics.Color.colorToHSV(px, hsv)
        val s = hsv[1]
        val v = hsv[2]
        totalLum += v
        if (v < 0.08f) continue
        val bucket = ((hsv[0] / 30f).toInt()).coerceIn(0, buckets - 1)
        val weight = (0.15f + s * s) * v
        weightSum[bucket] += weight
        satSum[bucket] += s
        valSum[bucket] += v
        count[bucket]++
    }

    val ranked = (0 until buckets)
        .filter { count[it] > 0 }
        .sortedByDescending { weightSum[it] }

    if (ranked.isEmpty()) {
        val baseV = (0.35f + (totalLum / pixels.size.coerceAtLeast(1)) * 0.25f).coerceIn(0.32f, 0.58f)
        return VideoPalette(
            primary = Color.hsv(200f, 0.48f, baseV),
            secondary = Color.hsv(265f, 0.42f, baseV * 0.9f),
            accent = Color.hsv(320f, 0.45f, baseV * 0.85f),
        )
    }

    fun bucketToDarkColor(bucket: Int, dimFactor: Float): Color {
        val avgS = (satSum[bucket] / count[bucket]).coerceIn(0.38f, 0.82f)
        val avgV = (valSum[bucket] / count[bucket]).coerceIn(0.40f, 0.68f) * dimFactor
        val hue = (bucket * 30f + 15f) % 360f
        return Color.hsv(hue, avgS, avgV.coerceIn(0.28f, 0.68f))
    }

    val primaryBucket = ranked[0]
    val secondaryBucket = ranked.firstOrNull { kotlin.math.abs(it - primaryBucket).let { d -> minOf(d, buckets - d) >= 2 } }
        ?: ((primaryBucket + 3) % buckets)
    val accentBucket = ranked.firstOrNull {
        val d1 = kotlin.math.abs(it - primaryBucket).let { d -> minOf(d, buckets - d) }
        val d2 = kotlin.math.abs(it - secondaryBucket).let { d -> minOf(d, buckets - d) }
        d1 >= 2 && d2 >= 2
    } ?: ((primaryBucket + 6) % buckets)

    val secondaryColor = if (count[secondaryBucket] > 0) bucketToDarkColor(secondaryBucket, 0.88f)
    else Color.hsv((secondaryBucket * 30f + 15f) % 360f, 0.55f, 0.52f)
    val accentColor = if (count[accentBucket] > 0) bucketToDarkColor(accentBucket, 0.82f)
    else Color.hsv((accentBucket * 30f + 15f) % 360f, 0.50f, 0.48f)

    return VideoPalette(
        primary = bucketToDarkColor(primaryBucket, 0.95f),
        secondary = secondaryColor,
        accent = accentColor,
    )
}

private fun extractMotionField(bitmap: Bitmap, prevLuma: FloatArray): VideoMotionField {
    val cols = 8
    val rows = 6
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    val cellW = (w / cols).coerceAtLeast(1)
    val cellH = (h / rows).coerceAtLeast(1)
    val out = FloatArray(cols * rows)

    for (ry in 0 until rows) {
        val y0 = ry * cellH
        val y1 = if (ry == rows - 1) h else minOf(h, y0 + cellH)
        for (cx in 0 until cols) {
            val x0 = cx * cellW
            val x1 = if (cx == cols - 1) w else minOf(w, x0 + cellW)
            var sum = 0f
            var count = 0
            for (y in y0 until y1) {
                val rowOff = y * w
                for (x in x0 until x1) {
                    val px = pixels[rowOff + x]
                    val r = ((px shr 16) and 0xFF) / 255f
                    val g = ((px shr 8) and 0xFF) / 255f
                    val b = (px and 0xFF) / 255f
                    sum += 0.299f * r + 0.587f * g + 0.114f * b
                    count++
                }
            }
            val luma = if (count > 0) sum / count else 0f
            val idx = ry * cols + cx
            val delta = kotlin.math.abs(luma - prevLuma[idx])
            prevLuma[idx] = luma
            // Combine bright silhouette + frame-to-frame motion delta
            out[idx] = (luma * 0.45f + delta * 3.8f).coerceIn(0f, 1f)
        }
    }
    return VideoMotionField(cols = cols, rows = rows, values = out)
}

@OptIn(UnstableApi::class)
@Composable
fun DancerVideoTile(
    tileIndex: Int,
    tileCount: Int,
    clip: DancerClip,
    fitMode: String,
    controlsVisible: Boolean,
    decoderMode: VideoDecoderMode = VideoDecoderMode.HARDWARE_TEXTURE,
    sampleColors: Boolean = false,
    onAspectRatioResolved: (tileIndex: Int, aspectRatio: Float) -> Unit,
    onPaletteSampled: (VideoPalette) -> Unit = {},
    onMotionFieldSampled: (VideoMotionField) -> Unit = {},
    onCycleClip: () -> Unit,
    onOpenChooser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val useSurfaceView = !clip.isGif && decoderMode == VideoDecoderMode.HARDWARE_SURFACE

    val mediaUri = remember(clip.id, clip.uriString, clip.rawResId) {
        if (clip.rawResId != null) {
            Uri.parse("android.resource://${context.packageName}/${clip.rawResId}")
        } else {
            Uri.parse(clip.uriString)
        }
    }

    Box(
        modifier = modifier
            .then(if (useSurfaceView) Modifier else Modifier.clip(RoundedCornerShape(8.dp)))
            .background(Color.Black)
            .testTag("dancer_tile_$tileIndex")
    ) {
        if (clip.isGif) {
            val imageLoader = remember(context) { SharedGifImageLoader.get(context) }
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(mediaUri)
                    .crossfade(true)
                    .build(),
                imageLoader = imageLoader,
                contentDescription = clip.name,
                contentScale = if (fitMode == "fill") ContentScale.Crop else ContentScale.Fit,
                onSuccess = { state ->
                    val d = state.result.drawable
                    if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                        onAspectRatioResolved(tileIndex, d.intrinsicWidth.toFloat() / d.intrinsicHeight.toFloat())
                    }
                    if (sampleColors) {
                        runCatching {
                            val bmp = d.toBitmap(32, 32)
                            onPaletteSampled(extractDarkVideoPalette(bmp))
                            bmp.recycle()
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val aspectState = remember(tileIndex) { VideoAspectState(fitMode = fitMode) }
            val preferMultiInstance = tileCount > 1
            val exoPlayer = remember(context, tileIndex, decoderMode, preferMultiInstance) {
                buildGpuExoPlayer(context, decoderMode, preferMultiInstance, fitMode)
            }
            var errorRetryTrigger by remember(exoPlayer, mediaUri) { mutableIntStateOf(0) }

            DisposableEffect(exoPlayer) {
                val listener = object : Player.Listener {
                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            aspectState.videoWidth = videoSize.width
                            aspectState.videoHeight = videoSize.height
                            aspectState.pixelRatio = videoSize.pixelWidthHeightRatio
                            val actualRatio = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                            onAspectRatioResolved(tileIndex, actualRatio)
                            aspectState.attachedView?.let { tv ->
                                applyAspectTransform(tv, aspectState)
                            }
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        // Transient codec contention recovery on multi-video TV hardware
                        if (errorRetryTrigger < 2) {
                            errorRetryTrigger += 1
                        }
                    }
                }
                exoPlayer.addListener(listener)
                onDispose {
                    exoPlayer.removeListener(listener)
                    aspectState.attachedView = null
                    aspectState.attachedSurfaceView = null
                    exoPlayer.release()
                }
            }

            LaunchedEffect(exoPlayer, fitMode) {
                exoPlayer.videoScalingMode = if (fitMode == "fill") {
                    C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                } else {
                    C.VIDEO_SCALING_MODE_SCALE_TO_FIT
                }
            }

            LaunchedEffect(exoPlayer, mediaUri, errorRetryTrigger) {
                if (errorRetryTrigger > 0) {
                    delay(400L * errorRetryTrigger)
                } else if (tileIndex > 0) {
                    // Stagger secondary tile initialization to avoid codec allocation spikes on TV
                    delay(tileIndex * 220L)
                }
                exoPlayer.setMediaItem(MediaItem.fromUri(mediaUri))
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            }

            if (useSurfaceView) {
                // Zero-copy direct hardware overlay plane — lowest CPU/GPU usage on Android TV
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            holder.setFormat(PixelFormat.OPAQUE)
                            setZOrderMediaOverlay(false)
                            aspectState.attachedSurfaceView = this
                            exoPlayer.setVideoSurfaceView(this)
                        }
                    },
                    update = { view ->
                        if (aspectState.attachedSurfaceView !== view) {
                            aspectState.attachedSurfaceView = view
                            exoPlayer.setVideoSurfaceView(view)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Lightweight throttled palette + smoke-breakup motion sampler (32x32 read every 850ms)
                if (sampleColors) {
                    LaunchedEffect(mediaUri) {
                        val sampleBmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                        val prevLuma = FloatArray(8 * 6)
                        try {
                            while (true) {
                                val view = aspectState.attachedView
                                if (view != null && view.isAvailable && view.width > 0 && view.height > 0) {
                                    val got = runCatching { view.getBitmap(sampleBmp) }.getOrNull()
                                    if (got != null) {
                                        val (palette, motion) = withContext(Dispatchers.Default) {
                                            extractDarkVideoPalette(got) to extractMotionField(got, prevLuma)
                                        }
                                        onPaletteSampled(palette)
                                        onMotionFieldSampled(motion)
                                    }
                                }
                                delay(850L)
                            }
                        } finally {
                            sampleBmp.recycle()
                        }
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                                applyAspectTransform(v as TextureView, aspectState)
                            }
                            aspectState.attachedView = this
                            exoPlayer.setVideoTextureView(this)
                        }
                    },
                    update = { view ->
                        if (aspectState.attachedView !== view) {
                            aspectState.attachedView = view
                            exoPlayer.setVideoTextureView(view)
                        }
                        if (aspectState.fitMode != fitMode) {
                            aspectState.fitMode = fitMode
                            applyAspectTransform(view, aspectState)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Per-tile quick controls (auto-fade with HUD)
        if (controlsVisible) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.6f)
                ) {
                    IconButton(
                        onClick = onCycleClip,
                        modifier = Modifier.testTag("cycle_dancer_$tileIndex")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.cd_cycle_dancer),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.6f)
                ) {
                    IconButton(
                        onClick = onOpenChooser,
                        modifier = Modifier.testTag("choose_dancer_$tileIndex")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoLibrary,
                            contentDescription = stringResource(R.string.cd_choose_dancer),
                            tint = Color(0xFF00F0FF),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable(onClick = onOpenChooser)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = clip.name,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }
    }
}
