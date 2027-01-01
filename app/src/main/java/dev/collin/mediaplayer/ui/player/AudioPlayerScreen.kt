package dev.collin.mediaplayer.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.collin.mediaplayer.MediaPlayerApp
import dev.collin.mediaplayer.ui.formatDuration
import androidx.media3.common.C
import androidx.media3.common.Player

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerScreen(
    player: Player?,
    onBack: () -> Unit,
) {
    val state = rememberPlayerUiState(player)
    val connection = MediaPlayerApp.instance.playerConnection
    var dragging by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableFloatStateOf(0f) }
    var showSpeed by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    var eqEnabled by remember { mutableStateOf(false) }
    var eqPreset by remember { mutableIntStateOf(0) }
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    val sleepOptions = listOf(5, 15, 30, 45, 60)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Now playing") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AsyncImage(
                model = state.artworkUri,
                contentDescription = state.title,
                modifier = Modifier
                    .size(280.dp)
                    .clip(RoundedCornerShape(24.dp)),
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.height(24.dp))
            Text(state.title.ifBlank { "Nothing playing" }, style = MaterialTheme.typography.headlineSmall)
            Text(state.artist, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            val sliderValue = if (dragging) dragPosition else state.positionMs.toFloat()
            Slider(
                value = sliderValue.coerceIn(0f, state.durationMs.coerceAtLeast(1).toFloat()),
                onValueChange = {
                    dragging = true
                    dragPosition = it
                },
                onValueChangeFinished = {
                    connection.seekTo(dragPosition.toLong())
                    dragging = false
                },
                valueRange = 0f..state.durationMs.coerceAtLeast(1).toFloat(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDuration(if (dragging) dragPosition.toLong() else state.positionMs))
                Text(formatDuration(state.durationMs))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { connection.skipPrevious() }) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = { connection.seekTo((state.positionMs - 10_000).coerceAtLeast(0)) }) {
                    Icon(Icons.Default.Replay10, contentDescription = "Back 10 seconds")
                }
                IconButton(onClick = { connection.playPause() }) {
                    Icon(
                        if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play or pause",
                        modifier = Modifier.size(48.dp),
                    )
                }
                IconButton(onClick = { connection.seekTo(state.positionMs + 10_000) }) {
                    Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds")
                }
                IconButton(onClick = { connection.skipNext() }) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(36.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { showSpeed = !showSpeed }, label = { Text("${state.speed}x") }, leadingIcon = {
                    Icon(Icons.Default.Speed, contentDescription = null)
                })
                AssistChip(onClick = { showSleep = !showSleep }, label = { Text("Sleep") }, leadingIcon = {
                    Icon(Icons.Default.Bedtime, contentDescription = null)
                })
                AssistChip(onClick = { showEq = !showEq }, label = { Text("EQ") }, leadingIcon = {
                    Icon(Icons.Default.Equalizer, contentDescription = null)
                })
            }
            if (showSpeed) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    speeds.forEach { speed ->
                        AssistChip(onClick = { connection.setSpeed(speed) }, label = { Text("${speed}x") })
                    }
                }
            }
            if (showSleep) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sleepOptions.forEach { minutes ->
                        AssistChip(onClick = { connection.startSleepTimer(minutes) }, label = { Text("${minutes}m") })
                    }
                    AssistChip(onClick = { connection.cancelSleepTimer() }, label = { Text("Off") })
                }
            }
            if (showEq) {
                Column(Modifier.padding(top = 8.dp)) {
                    AssistChip(
                        onClick = {
                            eqEnabled = !eqEnabled
                            connection.setEqualizer(eqEnabled, eqPreset)
                        },
                        label = { Text(if (eqEnabled) "Equalizer on" else "Equalizer off") },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Normal", "Classical", "Dance", "Flat", "Folk").forEachIndexed { index, name ->
                            AssistChip(
                                onClick = {
                                    eqPreset = index
                                    connection.setEqualizer(eqEnabled, eqPreset)
                                },
                                label = { Text(name) },
                            )
                        }
                    }
                }
            }
            TrackPickers(player)
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun TrackPickers(player: Player?) {
    if (player == null) return
    val connection = MediaPlayerApp.instance.playerConnection
    val audio = connection.trackGroups(C.TRACK_TYPE_AUDIO)
    val text = connection.trackGroups(C.TRACK_TYPE_TEXT)
    if (audio.size > 1) {
        Text("Audio tracks", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
        audio.forEachIndexed { groupIndex, group ->
            val format = group.getTrackFormat(0)
            AssistChip(
                onClick = { connection.selectTrack(C.TRACK_TYPE_AUDIO, groupIndex, 0) },
                label = { Text(format.language ?: format.label ?: "Track ${groupIndex + 1}") },
            )
        }
    }
    if (text.isNotEmpty()) {
        Text("Subtitles", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
        AssistChip(onClick = { connection.disableTrackType(C.TRACK_TYPE_TEXT) }, label = { Text("Off") })
        text.forEachIndexed { groupIndex, group ->
            val format = group.getTrackFormat(0)
            AssistChip(
                onClick = { connection.selectTrack(C.TRACK_TYPE_TEXT, groupIndex, 0) },
                label = { Text(format.language ?: format.label ?: "Subtitle ${groupIndex + 1}") },
            )
        }
    }
}
