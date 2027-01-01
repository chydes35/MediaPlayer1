package dev.collin.mediaplayer.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import dev.collin.mediaplayer.MediaPlayerApp
import dev.collin.mediaplayer.domain.model.LibraryItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Activity-facing handle to the service player. Releasing this controller disconnects the UI only;
 * it does not stop background playback.
 */
class PlayerConnection(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null

    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    suspend fun connect() {
        if (controller != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val mediaController = MediaController.Builder(appContext, token).buildAsync().await()
        controller = mediaController
        _player.value = mediaController
        _connected.value = true
    }

    fun disconnectUi() {
        controller?.release()
        controller = null
        _player.value = null
        _connected.value = false
    }

    fun current(): MediaController? = controller

    fun play(items: List<LibraryItem>, startIndex: Int, resume: Boolean = true) {
        scope.launch {
            val mediaController = controller ?: return@launch
            val mediaItems = items.map { item ->
                val sidecar = if (item.kind == dev.collin.mediaplayer.domain.model.MediaKind.VIDEO) {
                    dev.collin.mediaplayer.data.local.SidecarResolver.findSubtitle(appContext, item.uri, item.title)
                } else {
                    null
                }
                MediaItems.from(item, sidecar?.first, sidecar?.second)
            }
            val startId = items.getOrNull(startIndex)?.id
            val position = if (resume && startId != null) {
                withContext(Dispatchers.IO) { MediaPlayerApp.instance.store.resumePosition(startId) }
            } else {
                0L
            }
            mediaController.setMediaItems(mediaItems, startIndex, position)
            mediaController.prepare()
            mediaController.play()
            items.getOrNull(startIndex)?.let {
                withContext(Dispatchers.IO) { MediaPlayerApp.instance.store.addRecent(it) }
            }
        }
    }

    fun playPause() {
        val mediaController = controller ?: return
        if (mediaController.isPlaying) mediaController.pause() else mediaController.play()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    fun skipNext() {
        controller?.seekToNextMediaItem()
    }

    fun skipPrevious() {
        controller?.seekToPreviousMediaItem()
    }

    fun setSpeed(speed: Float) {
        controller?.playbackParameters = PlaybackParameters(speed)
    }

    fun setRepeat(mode: Int) {
        controller?.repeatMode = mode
    }

    fun setShuffle(enabled: Boolean) {
        controller?.shuffleModeEnabled = enabled
    }

    fun startSleepTimer(minutes: Int) {
        val args = Bundle().apply { putInt(PlaybackCommands.EXTRA_MINUTES, minutes) }
        controller?.sendCustomCommand(PlaybackCommands.sleep, args)
    }

    fun cancelSleepTimer() {
        controller?.sendCustomCommand(PlaybackCommands.cancelSleep, Bundle.EMPTY)
    }

    fun setEqualizer(enabled: Boolean, preset: Int) {
        val args = Bundle().apply {
            putBoolean(PlaybackCommands.EXTRA_EQ_ENABLED, enabled)
            putInt(PlaybackCommands.EXTRA_EQ_PRESET, preset)
        }
        controller?.sendCustomCommand(PlaybackCommands.equalizer, args)
    }

    fun selectTrack(type: @C.TrackType Int, groupIndex: Int, trackIndex: Int) {
        val mediaController = controller ?: return
        val tracks = mediaController.currentTracks
        val groups = tracks.groups.filter { it.type == type }
        val group = groups.getOrNull(groupIndex) ?: return
        mediaController.trackSelectionParameters = mediaController.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .setTrackTypeDisabled(type, false)
            .build()
    }

    fun disableTrackType(type: @C.TrackType Int) {
        val mediaController = controller ?: return
        mediaController.trackSelectionParameters = mediaController.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(type, true)
            .build()
    }

    fun trackGroups(type: @C.TrackType Int): List<Tracks.Group> {
        return controller?.currentTracks?.groups?.filter { it.type == type }.orEmpty()
    }
}
