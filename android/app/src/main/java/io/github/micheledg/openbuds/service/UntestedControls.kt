// SPDX-License-Identifier: GPL-3.0-or-later
// The per-model "Enable untested controls for this model" setting, stored as
// a set of model codes. Off for every model by default; never applies to the
// unknown profile. See adr/0007-device-profiles-for-soundcore-models.md.
package io.github.micheledg.openbuds.service

import android.content.Context
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.SupportStatus
import io.github.micheledg.openbuds.protocol.WritePolicy
import io.github.micheledg.openbuds.protocol.untestedControlsEnabled

object UntestedControls {
    private const val PREFS = "settings"
    private const val KEY = "untested_controls"

    /** Loads the stored model codes into the write policy. */
    fun load(context: Context) {
        WritePolicy.untestedControlsEnabled = prefs(context).getStringSet(KEY, emptySet()).orEmpty().toSet()
    }

    fun isEnabled(profile: DeviceProfile): Boolean = profile.modelCode in WritePolicy.untestedControlsEnabled

    /** Unverified models only. */
    fun set(context: Context, profile: DeviceProfile, enabled: Boolean) {
        if (profile.support != SupportStatus.Unverified) return
        val codes = WritePolicy.untestedControlsEnabled.let { if (enabled) it + profile.modelCode else it - profile.modelCode }
        prefs(context).edit().putStringSet(KEY, codes).apply()
        WritePolicy.untestedControlsEnabled = codes
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
