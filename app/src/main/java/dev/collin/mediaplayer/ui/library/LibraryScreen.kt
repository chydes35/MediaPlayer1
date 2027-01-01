package dev.collin.mediaplayer.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dev.collin.mediaplayer.MediaPlayerApp
import dev.collin.mediaplayer.domain.model.LibraryItem
import dev.collin.mediaplayer.domain.model.MediaKind
import dev.collin.mediaplayer.ui.LibraryViewModel
import dev.collin.mediaplayer.ui.components.EmptyState
import dev.collin.mediaplayer.ui.formatDuration
import kotlinx.coroutines.launch

private enum class MusicTab { SONGS, ALBUMS, ARTISTS, RECENT, FAVORITES, PLAYLISTS, FOLDERS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    kind: MediaKind?,
    foldersOnly: Boolean = false,
    onPlay: (List<LibraryItem>, Int) -> Unit,
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val safTrees by viewModel.safTrees.collectAsStateWithLifecycle()
    val safEntries by viewModel.safEntries.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(if (foldersOnly) MusicTab.FOLDERS else MusicTab.SONGS) }
    var query by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var playlistName by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val safLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            viewModel.addSafTree(uri)
        }
    }

    val filtered = items.filter { kind == null || it.kind == kind }
        .filter { query.isBlank() || it.title.contains(query, true) || it.artist?.contains(query, true) == true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (foldersOnly) "Folders" else "Music") },
                actions = {
                    IconButton(onClick = { safLauncher.launch(null) }) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "Add folder")
                    }
                    IconButton(onClick = { viewModel.refreshLocal() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Search") },
                singleLine = true,
            )
            if (!foldersOnly) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(MusicTab.entries.filter { it != MusicTab.FOLDERS || foldersOnly }) { entry ->
                        FilterChip(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            label = { Text(entry.name.lowercase().replaceFirstChar { it.titlecase() }) },
                        )
                    }
                }
            }
            if (error != null) {
                Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            }
            when {
                foldersOnly || tab == MusicTab.FOLDERS -> FolderList(
                    items = filtered,
                    selectedFolder = selectedFolder,
                    onSelectFolder = { selectedFolder = it },
                    safTrees = safTrees,
                    safEntries = safEntries,
                    onBrowseSaf = { tree, folder -> viewModel.browseSaf(tree, folder) },
                    onPlay = onPlay,
                )
                tab == MusicTab.ALBUMS -> GroupedList(filtered.groupBy { it.album ?: "Unknown album" }, onPlay)
                tab == MusicTab.ARTISTS -> GroupedList(filtered.groupBy { it.artist ?: "Unknown artist" }, onPlay)
                tab == MusicTab.RECENT -> SongList(recents.filter { kind == null || it.kind == kind }, favorites, viewModel, onPlay)
                tab == MusicTab.FAVORITES -> SongList(filtered.filter { it.id in favorites }, favorites, viewModel, onPlay)
                tab == MusicTab.PLAYLISTS -> {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = playlistName,
                                onValueChange = { playlistName = it },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("New playlist") },
                                singleLine = true,
                            )
                            AssistChip(
                                onClick = {
                                    if (playlistName.isNotBlank()) {
                                        viewModel.createPlaylist(playlistName.trim())
                                        playlistName = ""
                                    }
                                },
                                label = { Text("Add") },
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                        playlists.forEach { playlist ->
                            val playlistItems = playlist.itemIds.mapNotNull { viewModel.itemById(it) }
                            Text(
                                "${playlist.name} · ${playlistItems.size}",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { if (playlistItems.isNotEmpty()) onPlay(playlistItems, 0) }
                                    .padding(vertical = 12.dp),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }
                else -> SongList(filtered, favorites, viewModel, onPlay)
            }
            if (!loading && filtered.isEmpty() && tab == MusicTab.SONGS) {
                EmptyState("No music found. Grant storage access or add a folder.")
            }
        }
    }
}

@Composable
private fun SongList(
    items: List<LibraryItem>,
    favorites: Set<String>,
    viewModel: LibraryViewModel,
    onPlay: (List<LibraryItem>, Int) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPlay(items, index) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(item)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(
                        listOfNotNull(item.artist, item.album).joinToString(" · ").ifBlank { item.folder ?: "" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(formatDuration(item.durationMs), style = MaterialTheme.typography.labelSmall)
                IconButton(onClick = { viewModel.toggleFavorite(item.id) }) {
                    Icon(
                        if (item.id in favorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupedList(
    groups: Map<String, List<LibraryItem>>,
    onPlay: (List<LibraryItem>, Int) -> Unit,
) {
    LazyColumn {
        groups.toSortedMap().forEach { (name, songs) ->
            item(key = name) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlay(songs, 0) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(songs.first())
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(name, style = MaterialTheme.typography.titleSmall)
                        Text("${songs.size} tracks", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderList(
    items: List<LibraryItem>,
    selectedFolder: String?,
    onSelectFolder: (String?) -> Unit,
    safTrees: List<String>,
    safEntries: List<dev.collin.mediaplayer.domain.model.FolderEntry>,
    onBrowseSaf: (String, String?) -> Unit,
    onPlay: (List<LibraryItem>, Int) -> Unit,
) {
    var openTree by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(openTree) {
        openTree?.let { onBrowseSaf(it, null) }
    }
    val folders = items.mapNotNull { it.folder }.distinct().sorted()
    LazyColumn {
        if (selectedFolder == null && openTree == null) {
            item { Text("On this device", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleSmall) }
            items(folders) { folder ->
                Row(
                    Modifier.fillMaxWidth().clickable { onSelectFolder(folder) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(folder.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            item { Text("Added folders", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleSmall) }
            items(safTrees) { tree ->
                Row(
                    Modifier.fillMaxWidth().clickable { openTree = tree }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(Uri.parse(tree).lastPathSegment ?: tree, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else if (openTree != null) {
            item {
                Text("Back", modifier = Modifier.clickable { openTree = null }.padding(16.dp), color = MaterialTheme.colorScheme.primary)
            }
            items(safEntries) { entry ->
                val playable = safEntries.mapNotNull { it.item }
                Row(
                    Modifier.fillMaxWidth().clickable {
                        if (entry.isDirectory) onBrowseSaf(openTree!!, entry.path)
                        else entry.item?.let { item -> onPlay(playable, playable.indexOf(item).coerceAtLeast(0)) }
                    }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (entry.isDirectory) Icons.Default.Folder else Icons.Default.MusicNote, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(entry.name)
                }
            }
        } else {
            val folderItems = items.filter { it.folder == selectedFolder }
            item {
                Text("Back", modifier = Modifier.clickable { onSelectFolder(null) }.padding(16.dp), color = MaterialTheme.colorScheme.primary)
            }
            itemsIndexed(folderItems) { index, item ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPlay(folderItems, index) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(item)
                    Spacer(Modifier.width(12.dp))
                    Text(item.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun Artwork(item: LibraryItem, modifier: Modifier = Modifier.size(52.dp)) {
    if (item.artworkUri != null) {
        AsyncImage(
            model = item.artworkUri,
            contentDescription = item.title,
            modifier = modifier.clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Crop,
        )
    } else {
        Icon(
            Icons.Default.MusicNote,
            contentDescription = null,
            modifier = modifier.padding(12.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}
