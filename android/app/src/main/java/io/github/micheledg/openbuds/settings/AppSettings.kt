// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.settings

import android.content.Context
import android.content.SharedPreferences
import io.github.micheledg.openbuds.model.LiveUpdatePolicy
import io.github.micheledg.openbuds.model.TileBehaviour
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    /** Slide up the connect sheet when the earbuds connect. */
    val connectSheet: Boolean = true,
    val liveUpdates: LiveUpdatePolicy = LiveUpdatePolicy.WhileCharging,
    val tileBehaviour: TileBehaviour = TileBehaviour.CycleAll,
    /** Switch to transparency while a call is in progress or the microphone is open. */
    val transparencyDuringCalls: Boolean = true,
    /** Pause playing media then, and resume it afterwards. */
    val pauseMediaOnMic: Boolean = true,
    /** Resume playback paused by taking a bud out when that bud goes into the case. */
    val resumeFromCase: Boolean = true,
)

/** The user's choices, in SharedPreferences, observable by every surface. */
object AppSettings {
    private const val FILE = "settings"
    private const val CONNECT_SHEET = "connect_sheet"
    private const val LIVE_UPDATES = "live_updates"
    private const val TILE_BEHAVIOUR = "tile_behaviour"
    private const val CALLS = "transparency_during_calls"
    private const val PAUSE_MEDIA = "pause_media_on_mic"
    private const val RESUME_FROM_CASE = "resume_from_case"
    private const val TILE_ADDED = "tile_added"

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        _settings.value = read(p)
    }

    fun current(context: Context): Settings {
        init(context)
        return _settings.value
    }

    fun update(context: Context, change: (Settings) -> Settings) {
        init(context)
        val next = change(_settings.value)
        prefs!!.edit()
            .putBoolean(CONNECT_SHEET, next.connectSheet)
            .putString(LIVE_UPDATES, next.liveUpdates.name)
            .putString(TILE_BEHAVIOUR, next.tileBehaviour.name)
            .putBoolean(CALLS, next.transparencyDuringCalls)
            .putBoolean(PAUSE_MEDIA, next.pauseMediaOnMic)
            .putBoolean(RESUME_FROM_CASE, next.resumeFromCase)
            .apply()
        _settings.value = next
    }

    /** Whether the tile is in Quick Settings, as far as Android has told the app. */
    fun isTileAdded(context: Context): Boolean {
        init(context)
        return prefs!!.getBoolean(TILE_ADDED, false)
    }

    fun setTileAdded(context: Context, added: Boolean) {
        if (isTileAdded(context) != added) prefs!!.edit().putBoolean(TILE_ADDED, added).apply()
    }

    private fun read(p: SharedPreferences): Settings {
        val d = Settings()
        return Settings(
            connectSheet = p.getBoolean(CONNECT_SHEET, d.connectSheet),
            liveUpdates = enumOr(p.getString(LIVE_UPDATES, null), d.liveUpdates),
            tileBehaviour = enumOr(p.getString(TILE_BEHAVIOUR, null), d.tileBehaviour),
            transparencyDuringCalls = p.getBoolean(CALLS, d.transparencyDuringCalls),
            pauseMediaOnMic = p.getBoolean(PAUSE_MEDIA, d.pauseMediaOnMic),
            resumeFromCase = p.getBoolean(RESUME_FROM_CASE, d.resumeFromCase),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default
}
