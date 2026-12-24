// SPDX-License-Identifier: GPL-3.0-or-later
// When the earbuds get a notification, and whether it asks to be a Live Update.
// See adr/0009-android-pixel-style-experience.md and docs/design/android.md.
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.service.BudsSnapshot

/** The user's choice in Settings. */
enum class LiveUpdatePolicy {
    /** No status notification (low-battery alerts still post once). */
    Off,

    /** A Live Update while the case charges; a one-off alert when a bud runs low. The default. */
    WhileCharging,

    /** An ongoing notification for as long as the buds are connected. */
    WhileConnected,
}

/** The ongoing notification the policy asks for. */
sealed interface StatusPlan {
    data object None : StatusPlan

    /** The case (or a bud in it) charges: a progress Live Update. */
    data class Charging(val percent: Int) : StatusPlan

    /** Connected, shown because the user asked for it always. */
    data object Connected : StatusPlan
}

/** A one-off alert, posted when a bud crosses a threshold downwards. */
data class LowBatteryAlert(val which: Which, val percent: Int) {
    enum class Which { Left, Right, Case }
}

object StatusPolicy {
    val LOW_THRESHOLDS = listOf(BatteryReading.LOW_PERCENT, 10)

    fun plan(snapshot: BudsSnapshot, policy: LiveUpdatePolicy, dismissed: Boolean): StatusPlan {
        val state = snapshot.state
        if (!DevicePresence.of(snapshot).isConnected || state == null || dismissed) return StatusPlan.None
        val case = state.case
        return when (policy) {
            LiveUpdatePolicy.Off -> StatusPlan.None
            LiveUpdatePolicy.WhileCharging ->
                if (case != null && case.isCharging && case.percent < 100) StatusPlan.Charging(case.percent) else StatusPlan.None
            LiveUpdatePolicy.WhileConnected ->
                if (case != null && case.isCharging && case.percent < 100) StatusPlan.Charging(case.percent) else StatusPlan.Connected
        }
    }

    /** No bud in use or case off the charger is low any more: an alert still showing would be wrong. */
    fun lowBatteryOver(snapshot: BudsSnapshot): Boolean {
        val state = snapshot.state ?: return false
        return listOfNotNull(state.left, state.right, state.case).none { it.percent <= BatteryReading.LOW_PERCENT && !it.isCharging }
    }

    /** The alert to post when a level crosses a threshold between two snapshots, if any. */
    fun lowBatteryAlert(before: BudsSnapshot, after: BudsSnapshot): LowBatteryAlert? {
        val old = before.state ?: return null
        val new = after.state ?: return null
        fun crossed(was: Int?, now: Int?) = was != null && now != null && LOW_THRESHOLDS.any { was > it && now <= it }
        return when {
            crossed(old.left?.percent, new.left?.percent) -> LowBatteryAlert(LowBatteryAlert.Which.Left, new.left!!.percent)
            crossed(old.right?.percent, new.right?.percent) -> LowBatteryAlert(LowBatteryAlert.Which.Right, new.right!!.percent)
            crossed(old.case?.percent, new.case?.percent) &&
                new.case?.isCharging == false -> LowBatteryAlert(LowBatteryAlert.Which.Case, new.case.percent)
            else -> null
        }
    }
}
