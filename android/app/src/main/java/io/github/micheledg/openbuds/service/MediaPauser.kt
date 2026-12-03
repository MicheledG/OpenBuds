// SPDX-License-Identifier: GPL-3.0-or-later
// Pauses media while a call or recording uses the microphone, and resumes only
// what it paused. See adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md.
package io.github.micheledg.openbuds.service

import android.content.ComponentName
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log

object MediaPauser {
    private const val TAG = "OpenBuds"
    private var paused: List<MediaController> = emptyList()
    private var focus: AudioFocusRequest? = null

    fun isPlaying(context: Context): Boolean = context.getSystemService(AudioManager::class.java).isMusicActive

    /** Whether the user gave notification access, which lets OpenBuds pause and resume each player. */
    fun hasSessionAccess(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(context, MediaAccessListener::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    /**
     * With notification access: pauses the playing sessions and remembers them.
     * Without: takes transient audio focus, so players pause themselves and
     * resume when it is released. Android may refuse focus to a background app;
     * then nothing is paused.
     */
    fun pause(context: Context) {
        resume(context)
        if (hasSessionAccess(context)) {
            try {
                val sessions = context.getSystemService(MediaSessionManager::class.java)
                    .getActiveSessions(ComponentName(context, MediaAccessListener::class.java))
                    .filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                sessions.forEach { it.transportControls.pause() }
                paused = sessions
                return
            } catch (e: SecurityException) {
                Log.w(TAG, "media sessions not available", e)
            }
        }
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setOnAudioFocusChangeListener { }
            .build()
        val granted = context.getSystemService(AudioManager::class.java).requestAudioFocus(request)
        if (granted == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) focus = request else Log.i(TAG, "audio focus refused; media not paused")
    }

    /**
     * Plays the most recent paused media session, once, for resuming when a
     * bud goes into the case. Needs notification access; without it, nothing.
     */
    fun playPausedSession(context: Context) {
        if (!hasSessionAccess(context)) return
        try {
            val session = context.getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(context, MediaAccessListener::class.java))
                .firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED }
            if (session == null) {
                Log.i("OpenBuds/resume", "not resumed: no paused media session")
                return
            }
            Log.i("OpenBuds/resume", "resumed: play sent to ${session.packageName}")
            session.transportControls.play()
        } catch (e: SecurityException) {
            Log.w(TAG, "media sessions not available", e)
        }
    }

    fun resume(context: Context) {
        paused.forEach { controller ->
            if (controller.playbackState?.state == PlaybackState.STATE_PAUSED) controller.transportControls.play()
        }
        paused = emptyList()
        focus?.let { context.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
    }
}

/**
 * Declared only so the user can grant notification access, which Android
 * requires for reading media sessions. It reads no notifications.
 */
class MediaAccessListener : NotificationListenerService()
