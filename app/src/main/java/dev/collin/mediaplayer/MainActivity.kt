package dev.collin.mediaplayer

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.collin.mediaplayer.domain.model.MediaKind
import dev.collin.mediaplayer.ui.LibraryViewModel
import dev.collin.mediaplayer.ui.library.LibraryScreen
import dev.collin.mediaplayer.ui.network.NetworkScreen
import dev.collin.mediaplayer.ui.player.AudioPlayerScreen
import dev.collin.mediaplayer.ui.player.MiniPlayerBar
import dev.collin.mediaplayer.ui.player.VideoPlayerScreen
import dev.collin.mediaplayer.ui.settings.SettingsScreen
import dev.collin.mediaplayer.ui.theme.MediaPlayerTheme
import dev.collin.mediaplayer.ui.videos.VideoLibraryScreen

@UnstableApi
class MainActivity : ComponentActivity() {
    private val libraryViewModel: LibraryViewModel by viewModels()
    private var inPip by mutableStateOf(false)
    private var videoVisible by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleViewIntent(intent)
        setContent {
            val amoled by libraryViewModel.amoled.collectAsStateWithLifecycle()
            MediaPlayerTheme(darkTheme = isSystemInDarkTheme(), amoled = amoled) {
                val app = application as MediaPlayerApp
                LaunchedEffect(Unit) { app.playerConnection.connect() }
                DisposableEffect(Unit) {
                    onDispose {
                        // Disconnect the UI controller only. The service keeps the player alive.
                        app.playerConnection.disconnectUi()
                    }
                }
                PlayerApp(
                    viewModel = libraryViewModel,
                    inPip = inPip,
                    onVideoVisible = { videoVisible = it },
                    onEnterPip = { enterPip() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (videoVisible && shouldEnterPip()) {
            enterPip()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    private fun shouldEnterPip(): Boolean {
        val player = (application as MediaPlayerApp).playerConnection.current() ?: return false
        return player.isPlaying && player.currentMediaItem != null
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            val player = (application as MediaPlayerApp).playerConnection.current()
            val size = player?.videoSize
            val ratio = if (size != null && size.width > 0 && size.height > 0) {
                Rational(size.width, size.height)
            } else {
                Rational(16, 9)
            }
            enterPictureInPictureMode(
                PictureInPictureParams.Builder().setAspectRatio(ratio).build(),
            )
        }
    }

    private fun handleViewIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        // Playback of an external VIEW intent is started once the controller connects.
        pendingViewUri = uri
        pendingViewMime = intent.type
    }

    companion object {
        var pendingViewUri: Uri? = null
        var pendingViewMime: String? = null
    }
}

@UnstableApi
@Composable
private fun PlayerApp(
    viewModel: LibraryViewModel,
    inPip: Boolean,
    onVideoVisible: (Boolean) -> Unit,
    onEnterPip: () -> Unit,
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: "music"
    val app = MediaPlayerApp.instance
    val player by app.playerConnection.player.collectAsState()
    var permissionTick by remember { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permissionTick++
        viewModel.refreshLocal()
    }

    LaunchedEffect(permissionTick) {
        val needed = requiredPermissions().filter {
            ContextCompat.checkSelfPermission(app, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            viewModel.refreshLocal()
        }
    }

    LaunchedEffect(player) {
        val pending = MainActivity.pendingViewUri ?: return@LaunchedEffect
        val controller = player ?: return@LaunchedEffect
        MainActivity.pendingViewUri = null
        val mime = MainActivity.pendingViewMime
        MainActivity.pendingViewMime = null
        controller.setMediaItem(
            dev.collin.mediaplayer.playback.MediaItems.fromUri(pending, mime),
        )
        controller.prepare()
        controller.play()
    }

    val showMini = player?.currentMediaItem != null && route !in setOf("audio", "video") && !inPip
    val currentKind = player?.currentMediaItem?.mediaMetadata?.extras?.getString(
        dev.collin.mediaplayer.playback.MediaItems.EXTRA_KIND,
    )

    if (inPip) {
        VideoPlayerScreen(
            player = player,
            inPip = true,
            onBack = {},
            onEnterPip = onEnterPip,
        )
        onVideoVisible(true)
        return
    }

    Scaffold(
        bottomBar = {
            androidx.compose.foundation.layout.Column {
                if (showMini) {
                    MiniPlayerBar(
                        player = player,
                        onOpen = {
                            if (currentKind == MediaKind.VIDEO.name || player?.isCurrentMediaItemLive == false &&
                                (player?.videoSize?.width ?: 0) > 0
                            ) {
                                navController.navigate("video")
                            } else {
                                navController.navigate("audio")
                            }
                        },
                    )
                }
                if (route !in setOf("audio", "video")) {
                    NavigationBar {
                        listOf(
                            Triple("music", "Music", Icons.Default.LibraryMusic),
                            Triple("videos", "Videos", Icons.Default.VideoLibrary),
                            Triple("folders", "Folders", Icons.Default.Folder),
                            Triple("network", "Network", Icons.Default.Wifi),
                            Triple("settings", "Settings", Icons.Default.Settings),
                        ).forEach { (dest, label, icon) ->
                            NavigationBarItem(
                                selected = route == dest,
                                onClick = {
                                    navController.navigate(dest) {
                                        popUpTo("music") { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "music",
            modifier = Modifier.padding(padding),
        ) {
            composable("music") {
                onVideoVisible(false)
                LibraryScreen(
                    viewModel = viewModel,
                    kind = MediaKind.AUDIO,
                        onPlay = { items, index ->
                            app.playerConnection.play(items, index)
                            navController.navigate("audio")
                        },
                )
            }
            composable("videos") {
                onVideoVisible(false)
                VideoLibraryScreen(
                    viewModel = viewModel,
                    onPlay = { items, index ->
                        app.playerConnection.play(items, index)
                        navController.navigate("video")
                    },
                )
            }
            composable("folders") {
                onVideoVisible(false)
                LibraryScreen(
                    viewModel = viewModel,
                    kind = null,
                    foldersOnly = true,
                    onPlay = { items, index ->
                        app.playerConnection.play(items, index)
                        val video = items.getOrNull(index)?.kind == MediaKind.VIDEO
                        navController.navigate(if (video) "video" else "audio")
                    },
                )
            }
            composable("network") {
                onVideoVisible(false)
                NetworkScreen(
                    viewModel = viewModel,
                    onPlay = { items, index ->
                        app.playerConnection.play(items, index)
                        val video = items.getOrNull(index)?.kind == MediaKind.VIDEO
                        navController.navigate(if (video) "video" else "audio")
                    },
                )
            }
            composable("settings") {
                onVideoVisible(false)
                SettingsScreen(viewModel)
            }
            composable("audio") {
                onVideoVisible(false)
                AudioPlayerScreen(player = player, onBack = { navController.popBackStack() })
            }
            composable("video") {
                onVideoVisible(true)
                VideoPlayerScreen(
                    player = player,
                    inPip = false,
                    onBack = { navController.popBackStack() },
                    onEnterPip = onEnterPip,
                )
            }
        }
    }
}

private fun requiredPermissions(): List<String> {
    val permissions = mutableListOf<String>()
    if (Build.VERSION.SDK_INT >= 33) {
        permissions += Manifest.permission.READ_MEDIA_AUDIO
        permissions += Manifest.permission.READ_MEDIA_VIDEO
        permissions += Manifest.permission.POST_NOTIFICATIONS
    } else {
        permissions += Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return permissions
}
