package com.example.audio

import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * Shared, fail-safe MediaPlayer creation for alarm/reminder playback.
 *
 * Guarantees:
 *  - a MediaPlayer that fails to configure, prepare or start is ALWAYS released
 *    before returning null (no partially initialized players leak),
 *  - audio attributes are alarm-appropriate (`USAGE_ALARM`), matching the
 *    foreground-service media-playback use case,
 *  - a single completion listener releases the player on natural completion
 *    and invokes [onCompleted] so callers can clear their references,
 *  - callers set volume/loop exactly as before (user setting preserved).
 */
internal object AlarmPlayerSupport {

    private const val TAG = "AlarmPlayerSupport"

    fun alarmAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    /**
     * Creates, configures, prepares and starts a [MediaPlayer]. Returns the
     * started player, or null after releasing the partially configured instance.
     */
    fun startAlarmPlayer(
        loop: Boolean,
        volumeFactor: Float,
        configure: (MediaPlayer) -> Unit,
        onCompleted: (() -> Unit)? = null
    ): MediaPlayer? {
        var player: MediaPlayer? = null
        return try {
            player = MediaPlayer()
            player.setAudioAttributes(alarmAudioAttributes())
            player.isLooping = loop
            player.setVolume(volumeFactor, volumeFactor)
            configure(player)
            player.setOnCompletionListener { completed ->
                try {
                    completed.release()
                } catch (e: Exception) {
                    // Already released; nothing more to do.
                }
                onCompleted?.invoke()
            }
            player.prepare()
            player.start()
            player
        } catch (e: Exception) {
            com.example.util.SafeDiagnostics.e(TAG, "Alarm player failed to start; releasing partial instance", e)
            try {
                player?.release()
            } catch (releaseError: Exception) {
                // Best effort; the instance is unusable either way.
            }
            null
        }
    }
}
