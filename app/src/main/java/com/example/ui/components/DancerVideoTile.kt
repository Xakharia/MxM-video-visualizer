package com.example.ui.components

import android.net.Uri
import android.os.Build
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.example.R
import com.example.data.DancerClip

@Composable
fun DancerVideoTile(
    tileIndex: Int,
    clip: DancerClip,
    fitMode: String,
    zoomTarget: String, // "upper" | "lower" | "none"
    controlsVisible: Boolean,
    onCycleClip: () -> Unit,
    onOpenChooser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val zoomScale = animateFloatAsState(
        targetValue = if (zoomTarget == "none") 1f else 1.85f,
        animationSpec = tween(durationMillis = 650),
        label = "dancer_zoom_scale"
    )
    val zoomOffsetFraction = animateFloatAsState(
        targetValue = when (zoomTarget) {
            "upper" -> 0.28f
            "lower" -> -0.28f
            else -> 0f
        },
        animationSpec = tween(durationMillis = 650),
        label = "dancer_zoom_offset"
    )

    val mediaUri = remember(clip.id, clip.uriString, clip.rawResId) {
        if (clip.rawResId != null) {
            Uri.parse("android.resource://${context.packageName}/${clip.rawResId}")
        } else {
            Uri.parse(clip.uriString)
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.25f))
            .testTag("dancer_tile_$tileIndex")
    ) {
        if (clip.isGif) {
            val imageLoader = remember(context) {
                ImageLoader.Builder(context)
                    .components {
                        if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory())
                        else add(GifDecoder.Factory())
                    }
                    .build()
            }
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(mediaUri)
                    .crossfade(true)
                    .build(),
                imageLoader = imageLoader,
                contentDescription = clip.name,
                contentScale = if (fitMode == "fill") ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale.value
                        scaleY = zoomScale.value
                        translationY = size.height * zoomOffsetFraction.value
                    }
            )
        } else {
            val exoPlayer = remember(context, tileIndex) {
                ExoPlayer.Builder(context).build().apply {
                    repeatMode = Player.REPEAT_MODE_ALL
                    volume = 0f
                    playWhenReady = true
                }
            }

            LaunchedEffect(mediaUri) {
                exoPlayer.setMediaItem(MediaItem.fromUri(mediaUri))
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            }

            DisposableEffect(exoPlayer) {
                onDispose {
                    exoPlayer.release()
                }
            }

            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        exoPlayer.setVideoTextureView(this)
                    }
                },
                update = { view ->
                    exoPlayer.setVideoTextureView(view)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale.value
                        scaleY = zoomScale.value
                        translationY = size.height * zoomOffsetFraction.value
                    }
            )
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
