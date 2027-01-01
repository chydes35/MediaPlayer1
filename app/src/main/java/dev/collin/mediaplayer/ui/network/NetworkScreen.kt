package dev.collin.mediaplayer.ui.network

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.collin.mediaplayer.domain.MediaFormats
import dev.collin.mediaplayer.domain.model.LibraryItem
import dev.collin.mediaplayer.domain.model.NetworkLocation
import dev.collin.mediaplayer.domain.model.NetworkProtocol
import dev.collin.mediaplayer.ui.LibraryViewModel
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen(
    viewModel: LibraryViewModel,
    onPlay: (List<LibraryItem>, Int) -> Unit,
) {
    val locations by viewModel.locations.collectAsStateWithLifecycle()
    val entries by viewModel.remoteEntries.collectAsStateWithLifecycle()
    val path by viewModel.remotePath.collectAsStateWithLifecycle()
    val active by viewModel.activeLocation.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<NetworkLocation?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text(active?.name ?: "Network") }) },
        floatingActionButton = {
            if (active == null) {
                FloatingActionButton(onClick = {
                    editing = null
                    showEditor = true
                }) { Icon(Icons.Default.Add, contentDescription = "Add location") }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (error != null) {
                Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                if (active != null) {
                    TextButton(onClick = { viewModel.openLocation(active!!, path) }) { Text("Retry") }
                }
            }
            if (active == null) {
                if (locations.isEmpty()) {
                    Text(
                        "Add an SMB share, WebDAV folder, or HTTP directory listing from a home server.",
                        modifier = Modifier.padding(16.dp),
                    )
                }
                LazyColumn {
                    items(locations, key = { it.id }) { location ->
                        Row(
                            Modifier.fillMaxWidth().clickable { viewModel.openLocation(location) }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(location.name, style = MaterialTheme.typography.titleMedium)
                                Text("${location.protocol} · ${location.host}", style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = {
                                editing = location
                                showEditor = true
                            }) { Text("Edit") }
                            IconButton(onClick = { viewModel.deleteLocation(location.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete")
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        if (path.isBlank()) {
                            viewModel.closeLocation()
                        } else {
                            viewModel.openLocation(active!!, path.substringBeforeLast('/', missingDelimiterValue = ""))
                        }
                    }) { Text(if (path.isBlank()) "All locations" else "Up") }
                    Text(path.ifBlank { "/" }, style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn {
                    items(entries, key = { it.uri + it.name }) { entry ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                if (entry.isDirectory) {
                                    viewModel.openLocation(active!!, entry.uri)
                                } else if (MediaFormats.isMedia(entry.name, entry.mimeType)) {
                                    val playable = entries
                                        .filter { !it.isDirectory && MediaFormats.isMedia(it.name, it.mimeType) }
                                        .mapNotNull { viewModel.playRemote(it) }
                                    val item = viewModel.playRemote(entry) ?: return@clickable
                                    onPlay(playable, playable.indexOfFirst { it.id == item.id }.coerceAtLeast(0))
                                }
                            }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (entry.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                contentDescription = null,
                            )
                            Text(entry.name, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        LocationEditor(
            initial = editing,
            onDismiss = { showEditor = false },
            onSave = { location, password ->
                viewModel.saveLocation(location, password)
                showEditor = false
            },
            onTest = { location, password -> viewModel.testLocation(location, password) },
        )
    }
}

@Composable
private fun LocationEditor(
    initial: NetworkLocation?,
    onDismiss: () -> Unit,
    onSave: (NetworkLocation, String) -> Unit,
    onTest: suspend (NetworkLocation, String) -> String,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var protocol by remember { mutableStateOf(initial?.protocol ?: NetworkProtocol.SMB) }
    var host by remember { mutableStateOf(initial?.host.orEmpty()) }
    var port by remember { mutableStateOf(initial?.port?.toString().orEmpty()) }
    var basePath by remember { mutableStateOf(initial?.basePath.orEmpty()) }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var https by remember { mutableStateOf(initial?.useHttps ?: false) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun draft(): NetworkLocation = NetworkLocation(
        id = initial?.id ?: UUID.randomUUID().toString(),
        name = name.ifBlank { host },
        protocol = protocol,
        host = host.trim(),
        port = port.toIntOrNull(),
        basePath = basePath.trim(),
        username = username.trim(),
        useHttps = https,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add network location" else "Edit location") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row {
                    NetworkProtocol.entries.forEach { option ->
                        FilterChip(
                            selected = protocol == option,
                            onClick = { protocol = option },
                            label = { Text(option.name) },
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    host,
                    { host = it },
                    label = { Text(if (protocol == NetworkProtocol.HTTP) "Host or full URL" else "Host or IP") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(port, { port = it }, label = { Text("Port (optional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    basePath,
                    { basePath = it },
                    label = { Text(if (protocol == NetworkProtocol.SMB) "Share / folder" else "Base path") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(username, { username = it }, label = { Text("Username (optional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(password, { password = it }, label = { Text("Password (optional)") }, modifier = Modifier.fillMaxWidth())
                if (protocol != NetworkProtocol.SMB) {
                    FilterChip(selected = https, onClick = { https = !https }, label = { Text("HTTPS") })
                }
                status?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft(), password) }, enabled = host.isNotBlank()) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    scope.launch {
                        status = try {
                            onTest(draft(), password)
                        } catch (e: Exception) {
                            e.message
                        }
                    }
                }) { Text("Test") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
