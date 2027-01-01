package dev.collin.mediaplayer.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

object PlaybackCommands {
    const val ACTION_SLEEP = "dev.collin.mediaplayer.SLEEP"
    const val ACTION_CANCEL_SLEEP = "dev.collin.mediaplayer.CANCEL_SLEEP"
    const val ACTION_EQ = "dev.collin.mediaplayer.EQ"
    const val EXTRA_MINUTES = "minutes"
    const val EXTRA_EQ_ENABLED = "eq_enabled"
    const val EXTRA_EQ_PRESET = "eq_preset"

    val sleep = SessionCommand(ACTION_SLEEP, Bundle.EMPTY)
    val cancelSleep = SessionCommand(ACTION_CANCEL_SLEEP, Bundle.EMPTY)
    val equalizer = SessionCommand(ACTION_EQ, Bundle.EMPTY)
}
