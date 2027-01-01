package dev.collin.mediaplayer.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.collin.mediaplayer.MainActivity
import dev.collin.mediaplayer.MediaPlayerApp
import dev.collin.mediaplayer.data.network.AppDataSourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Owns the ExoPlayer and [MediaSession] for the whole app.
 *
 * Background and screen-off playback work because:
 * 1. The player is created here, not in [MainActivity]. Leaving the UI does not call [Player.release].
 * 2. This is a [MediaSessionService] with `foregroundServiceType="mediaPlayback"`. Media3 starts a
 *    foreground service and publishes the system media notification / lock-screen controls.
 * 3. [ExoPlayer] is built with media [AudioAttributes], audio focus, becoming-noisy handling
 *    (pause on headphone unplug), and a wake mode so the CPU stays awake with the screen off.
 * 4. Local files use [C.WAKE_MODE_LOCAL]; network URIs switch to [C.WAKE_MODE_NETWORK] so Wi-Fi
 *    stays up while streaming from SMB, WebDAV, or HTTP.
 *
 * Video files keep playing audio in the background the same way: the video surface is detached
 * from the Activity, but the service player continues.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private val equalizer = EqualizerController()
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sleepRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        val exoPlayer = buildPlayer()
        player = exoPlayer
        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivity())
            .setCallback(SessionCallback())
            .build()
        exoPlayer.addListener(PlayerEvents())
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    /**
     * Keep playing if the user swipes the task away while media is ongoing. Media3's default already
     * does this; we only stop when nothing is playing so a paused player does not linger forever.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val current = player
        if (current == null || !current.playWhenReady || current.mediaItemCount == 0) {
            pauseAllPlayersAndStopSelf()
        }
    }

    override fun onDestroy() {
        persistPosition()
        cancelSleep()
        equalizer.release()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        scope.cancel()
        super.onDestroy()
    }

    private fun buildPlayer(): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(AppDataSourceFactory(this))
        return ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
            .also { exo ->
                exo.repeatMode = Player.REPEAT_MODE_OFF
                // Gapless transitions for compatible audio encodings are handled by ExoPlayer.
            }
    }

    private fun sessionActivity(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun applyWakeMode(item: MediaItem?) {
        val uri = item?.localConfiguration?.uri ?: return
        val network = uri.scheme.equals("smb", true) ||
            uri.scheme.equals("http", true) ||
            uri.scheme.equals("https", true)
        player?.setWakeMode(if (network) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
    }

    private fun persistPosition() {
        val exo = player ?: return
        val id = exo.currentMediaItem?.mediaId ?: return
        val position = exo.currentPosition
        scope.launch(Dispatchers.IO) {
            MediaPlayerApp.instance.store.saveResume(id, position)
        }
    }

    private fun scheduleSleep(minutes: Int) {
        cancelSleep()
        if (minutes <= 0) return
        val runnable = Runnable {
            player?.pause()
            sleepRunnable = null
        }
        sleepRunnable = runnable
        handler.postDelayed(runnable, minutes * 60_000L)
    }

    private fun cancelSleep() {
        sleepRunnable?.let { handler.removeCallbacks(it) }
        sleepRunnable = null
    }

    private inner class PlayerEvents : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            applyWakeMode(mediaItem)
            persistPosition()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) persistPosition()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            equalizer.bind(audioSessionId)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) persistPosition()
        }
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(PlaybackCommands.sleep)
                .add(PlaybackCommands.cancelSleep)
                .add(PlaybackCommands.equalizer)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                PlaybackCommands.ACTION_SLEEP -> scheduleSleep(args.getInt(PlaybackCommands.EXTRA_MINUTES, 0))
                PlaybackCommands.ACTION_CANCEL_SLEEP -> cancelSleep()
                PlaybackCommands.ACTION_EQ -> {
                    equalizer.setEnabled(args.getBoolean(PlaybackCommands.EXTRA_EQ_ENABLED, false))
                    equalizer.setPreset(args.getInt(PlaybackCommands.EXTRA_EQ_PRESET, 0).toShort())
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }
}
