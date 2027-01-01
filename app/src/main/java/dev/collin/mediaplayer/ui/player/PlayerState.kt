package dev.collin.mediaplayer.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect

data class PlayerUiState(
    val title: String = "",
    val artist: String = "",
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val hasVideo: Boolean = false,
)

@Composable
fun rememberPlayerUiState(player: Player?): PlayerUiState {
    var state by remember { mutableStateOf(PlayerUiState()) }
    DisposableEffect(player) {
        if (player == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    state = player.toUiState(state.positionMs)
                }
            }
            player.addListener(listener)
            state = player.toUiState(player.currentPosition)
            onDispose { player.removeListener(listener) }
        }
    }
    LaunchedEffect(player, state.isPlaying) {
        while (player != null && player.isPlaying) {
            state = player.toUiState(player.currentPosition)
            delay(400)
        }
    }
    return state
}

private fun Player.toUiState(fallbackPosition: Long): PlayerUiState {
    val metadata: MediaMetadata = mediaMetadata
    return PlayerUiState(
        title = metadata.title?.toString().orEmpty(),
        artist = metadata.artist?.toString().orEmpty(),
        artworkUri = metadata.artworkUri?.toString(),
        isPlaying = isPlaying,
        positionMs = currentPosition.takeIf { it >= 0 } ?: fallbackPosition,
        durationMs = duration.takeIf { it > 0 } ?: 0L,
        speed = playbackParameters.speed,
        hasVideo = (videoSize.width > 0 && videoSize.height > 0),
    )
}
