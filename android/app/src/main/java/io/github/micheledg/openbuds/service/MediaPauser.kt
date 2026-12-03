// SPDX-License-Identifier: GPL-3.0-or-later
// Pauses media while a call or recording uses the microphone, and resumes only
// what it paused; plays again when a bud goes into the case. See
// adr/0008-transparency-and-pause-while-the-microphone-is-in-use.md and
// adr/0011-resume-playback-when-a-bud-goes-into-the-case.md.
//
// No notification access: an app that declares a notification listener is
// blocked by Play Protect when sideloaded (Android's protection against
// fraud apps), so OpenBuds uses audio focus and the play media key instead.
// Neither needs a permission.
package io.github.micheledg.openbuds.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent

object MediaPauser {
    private const val TAG = "OpenBuds"
    private var focus: AudioFocusRequest? = null

    fun isPlaying(context: Context): Boolean = context.getSystemService(AudioManager::class.java).isMusicActive

    /**
     * Takes transient audio focus, so players pause themselves and resume when
     * it is released. Android may refuse focus to a background app; then
     * nothing is paused.
     */
    fun pause(context: Context) {
        resume(context)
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
     * Sends the play media key, once, for resuming when a bud goes into the
     * case. Android delivers it to the media session that played last.
     */
    fun playPausedSession(context: Context) {
        val audio = context.getSystemService(AudioManager::class.java)
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
        Log.i("OpenBuds/resume", "resumed: play key sent")
    }

    /** Sends the pause media key, for moving the audio to another device. */
    fun pauseForSwitch(context: Context) {
        val audio = context.getSystemService(AudioManager::class.java)
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
    }

    /** Releases the audio focus taken by [pause]; players that paused for it resume. */
    fun resume(context: Context) {
        focus?.let { context.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
    }
}
