package dev.collin.mediaplayer.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.collin.mediaplayer.ui.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: LibraryViewModel) {
    val amoled by viewModel.amoled.collectAsStateWithLifecycle()
    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(8.dp)) {
            ListItem(
                headlineContent = { Text("AMOLED dark theme") },
                supportingContent = { Text("Pure black surfaces when the system is in dark mode.") },
                trailingContent = {
                    Switch(checked = amoled, onCheckedChange = { viewModel.setAmoled(it) })
                },
            )
            Text(
                "Background playback continues from the media notification and lock screen. Use the Now Playing bar to return to the full player.",
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
