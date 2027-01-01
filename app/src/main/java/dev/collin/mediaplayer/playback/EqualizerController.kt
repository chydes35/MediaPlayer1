package dev.collin.mediaplayer.playback

import android.media.audiofx.Equalizer
import android.util.Log

/** Attaches the platform equalizer to ExoPlayer's audio session when the device supports it. */
class EqualizerController {
    private var equalizer: Equalizer? = null
    var enabled: Boolean = false
        private set
    var preset: Short = 0
        private set

    fun bind(audioSessionId: Int) {
        release()
        if (audioSessionId == 0) return
        try {
            equalizer = Equalizer(0, audioSessionId).apply {
                enabled = l@enabled
                if (preset < numberOfPresets) {
                    usePreset(preset)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Equalizer unavailable", e)
            equalizer = null
        }
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        equalizer?.enabled = enabled
    }

    fun setPreset(preset: Short) {
        this.preset = preset
        val eq = equalizer ?: return
        if (preset < eq.numberOfPresets) {
            eq.usePreset(preset)
        }
    }

    fun presets(): List<String> {
        val eq = equalizer ?: return emptyList()
        return (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }
    }

    fun release() {
        try {
            equalizer?.release()
        } catch (_: Exception) {
        }
        equalizer = null
    }

    companion object {
        private const val TAG = "EqualizerController"
    }
}
