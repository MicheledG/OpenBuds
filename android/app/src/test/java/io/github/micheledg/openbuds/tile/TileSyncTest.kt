// SPDX-License-Identifier: GPL-3.0-or-later
// The Quick Settings tile follows the shared state while it listens, and maps
// the listening modes as the app does. See adr/0009-android-pixel-style-experience.md.
package io.github.micheledg.openbuds.tile

import android.content.Context
import android.service.quicksettings.Tile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.protocol.Battery
import io.github.micheledg.openbuds.protocol.BudsState
import io.github.micheledg.openbuds.protocol.DeviceProfile
import io.github.micheledg.openbuds.protocol.ListeningMode
import io.github.micheledg.openbuds.service.BudsSnapshot
import io.github.micheledg.openbuds.service.LinkStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class TileSyncTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun snapshot(mode: ListeningMode) = BudsSnapshot(
        LinkStatus.Connected,
        BudsState(left = Battery(80, false), right = Battery(80, false), case = Battery(60, false), listeningMode = mode),
        profile = DeviceProfile.LibertyBuds2,
    )

    @Test
    fun theTileFollowsEveryChangeWhileListening() {
        val flow = MutableStateFlow(snapshot(ListeningMode.Normal))
        val shown = mutableListOf<String>()
        val sync = TileSync(CoroutineScope(Dispatchers.Unconfined)) { shown += it.label }
        sync.start(flow) { TileLook.of(context, it) }
        // A push while the shade is open: the tile changes without reopening it.
        flow.value = snapshot(ListeningMode.Transparency)
        assertEquals(listOf("Off", "Transparency"), shown)
        sync.stop()
        flow.value = snapshot(ListeningMode.NoiseCanceling)
        assertEquals("nothing renders after onStopListening", 2, shown.size)
        // The next onStartListening starts from the current state, not a cached one.
        sync.start(flow) { TileLook.of(context, it) }
        assertEquals("Noise cancelling", shown.last())
    }

    @Test
    fun audioOnlyIsACalmOutlineOfTheSameEarbuds() {
        val look = TileLook.of(
            context,
            BudsSnapshot(LinkStatus.AudioOnly, profile = DeviceProfile.LibertyBuds2, audioBattery = 70, otherDevice = "MacBook Pro"),
        )
        assertEquals(R.drawable.ic_state_both_outline, look.icon)
        assertEquals(Tile.STATE_INACTIVE, look.state)
        assertEquals("Controls on MacBook Pro · 70%", look.subtitle)
        val unknown = TileLook.of(context, BudsSnapshot(LinkStatus.AudioOnly, profile = DeviceProfile.LibertyBuds2))
        assertEquals("Controls on another device", unknown.subtitle)
    }

    @Test
    fun modesMapAsInTheApp() {
        val off = TileLook.of(context, snapshot(ListeningMode.Normal))
        assertEquals("Off", off.label)
        assertEquals(Tile.STATE_INACTIVE, off.state)
        assertEquals("80% · Case 60%", off.subtitle)
        val transparency = TileLook.of(context, snapshot(ListeningMode.Transparency))
        assertEquals("Transparency", transparency.label)
        assertEquals(Tile.STATE_ACTIVE, transparency.state)
        assertEquals(Tile.STATE_ACTIVE, TileLook.of(context, snapshot(ListeningMode.NoiseCanceling)).state)
    }
}
