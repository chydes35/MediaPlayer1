package dev.collin.mediaplayer.ui.videos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dev.collin.mediaplayer.domain.model.LibraryItem
import dev.collin.mediaplayer.domain.model.MediaKind
import dev.collin.mediaplayer.ui.LibraryViewModel
import dev.collin.mediaplayer.ui.components.EmptyState
import dev.collin.mediaplayer.ui.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoLibraryScreen(
    viewModel: LibraryViewModel,
    onPlay: (List<LibraryItem>, Int) -> Unit,
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val videos = items.filter { it.kind == MediaKind.VIDEO }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Videos") },
                actions = {
                    IconButton(onClick = { viewModel.refreshLocal() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                },
            )
        },
    ) { padding ->
        if (videos.isEmpty()) {
            Column(Modifier.padding(padding)) {
                EmptyState("No videos found. Grant media permission or add a folder from Music.")
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(videos, key = { _, item -> item.id }) { index, item ->
                    Column(Modifier.clickable { onPlay(videos, index) }) {
                        AsyncImage(
                            model = item.artworkUri ?: item.uri,
                            contentDescription = item.title,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop,
                        )
                        Text(
                            item.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(formatDuration(item.durationMs), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
