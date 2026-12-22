// SPDX-License-Identifier: GPL-3.0-or-later
// The companion association on the oldest supported Android.
// See adr/0009-android-pixel-style-experience.md.
package io.github.micheledg.openbuds.service

import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class PresenceTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    /** The calls the association is read with arrived in Android 13: asking on 12 must not crash. */
    @Test
    @Config(sdk = [31, 32])
    fun android12HasNoBackgroundPresenceAndDoesNotCrash() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, true)
        assertFalse(Presence.isSetUp(app))
        assertFalse(Presence.isSupported(app))
        Presence.observeAll(app)
        Presence.remove(app)
    }
}
