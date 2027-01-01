package dev.collin.mediaplayer.ui.player

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.material3.MiniController

@UnstableApi
@Composable
fun MiniPlayerBar(
    player: Player?,
    onOpen: () -> Unit,
) {
    if (player == null) return
    MiniController(
        player = player,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        defaultArtwork = ColorPainter(MaterialTheme.colorScheme.primaryContainer),
        onClick = onOpen,
    )
}
