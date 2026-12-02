// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.micheledg.openbuds.model

import io.github.micheledg.openbuds.protocol.ListeningMode

/** What a tap on the Quick Settings tile (or the small widget) does. */
enum class TileBehaviour {
    /** Noise cancelling → transparency → normal → noise cancelling, like a long press on a bud. */
    CycleAll,

    /** Noise cancelling ⇄ transparency; from normal it goes to noise cancelling. */
    ToggleNoiseCancelingTransparency,
    ;

    /** The next mode, kept within the [modes] the connected model has. */
    fun next(mode: ListeningMode, modes: List<ListeningMode>): ListeningMode {
        val cycle = modes.ifEmpty { ListeningMode.entries }
        val wanted = next(mode)
        if (wanted in cycle) return wanted
        val i = cycle.indexOf(mode)
        return if (i < 0) cycle.first() else cycle[(i + 1) % cycle.size]
    }

    fun next(mode: ListeningMode): ListeningMode = when (this) {
        CycleAll -> when (mode) {
            ListeningMode.NoiseCanceling -> ListeningMode.Transparency
            ListeningMode.Transparency -> ListeningMode.Normal
            ListeningMode.Normal -> ListeningMode.NoiseCanceling
        }
        ToggleNoiseCancelingTransparency -> when (mode) {
            ListeningMode.NoiseCanceling -> ListeningMode.Transparency
            ListeningMode.Transparency, ListeningMode.Normal -> ListeningMode.NoiseCanceling
        }
    }
}
