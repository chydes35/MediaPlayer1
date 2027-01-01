package dev.collin.mediaplayer.ui.player

import android.app.Activity
import android.media.AudioManager
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import dev.collin.mediaplayer.MediaPlayerApp
import dev.collin.mediaplayer.ui.formatDuration

@UnstableApi
@Composable
fun VideoPlayerScreen(
    player: Player?,
    inPip: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
) {
    val state = rememberPlayerUiState(player)
    val connection = MediaPlayerApp.instance.playerConnection
    var controls by remember { mutableStateOf(true) }
    var overlay by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val activity = context as? Activity
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var brightness by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0 } ?: 0.5f,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(player) {
                detectTapGestures(
                    onTap = { if (!inPip) controls = !controls },
                    onDoubleTap = { offset ->
                        val width = size.width
                        val delta = if (offset.x < width / 2f) -10_000L else 10_000L
                        val target = ((player?.currentPosition ?: 0L) + delta).coerceAtLeast(0L)
                        connection.seekTo(target)
                        overlay = if (delta < 0) "-10s" else "+10s"
                    },
                )
            }
            .pointerInput(player) {
                detectVerticalDragGestures(
                    onDragEnd = { overlay = null },
                    onVerticalDrag = { change, dragAmount ->
                        if (inPip) return@detectVerticalDragGestures
                        change.consume()
                        val left = change.position.x < size.width / 2f
                        if (left) {
                            brightness = (brightness - dragAmount / size.height).coerceIn(0.01f, 1f)
                            activity?.window?.let { window ->
                                val attrs = window.attributes
                                attrs.screenBrightness = brightness
                                window.attributes = attrs
                            }
                            overlay = "Brightness ${(brightness * 100).toInt()}%"
                        } else {
                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val next = (current - (dragAmount / size.height * max)).toInt().coerceIn(0, max)
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                            overlay = "Volume ${(next * 100 / max.coerceAtLeast(1))}%"
                        }
                    },
                )
            },
    ) {
        if (player != null) {
            ContentFrame(
                player = player,
                modifier = Modifier.fillMaxSize(),
                surfaceType = SURFACE_TYPE_SURFACE_VIEW,
            )
        }
        if (!inPip && controls) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Text(state.title, color = Color.White, modifier = Modifier.weight(1f))
                    IconButton(onClick = onEnterPip) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Picture in picture", tint = Color.White)
                    }
                }
                Box(Modifier.weight(1f))
                Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(12.dp)) {
                    Slider(
                        value = state.positionMs.toFloat().coerceIn(0f, state.durationMs.coerceAtLeast(1).toFloat()),
                        onValueChange = { connection.seekTo(it.toLong()) },
                        valueRange = 0f..state.durationMs.coerceAtLeast(1).toFloat(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatDuration(state.positionMs), color = Color.White)
                        Text(if (state.isPlaying) "Playing" else "Paused", color = Color.White)
                        Text(formatDuration(state.durationMs), color = Color.White)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        androidx.compose.material3.TextButton(onClick = { connection.skipPrevious() }) { Text("Prev", color = Color.White) }
                        androidx.compose.material3.TextButton(onClick = { connection.playPause() }) {
                            Text(if (state.isPlaying) "Pause" else "Play", color = Color.White)
                        }
                        androidx.compose.material3.TextButton(onClick = { connection.skipNext() }) { Text("Next", color = Color.White) }
                    }
                    TrackPickers(player)
                }
            }
        }
        overlay?.let {
            Text(
                it,
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.4f)).padding(12.dp),
            )
        }
    }
}
