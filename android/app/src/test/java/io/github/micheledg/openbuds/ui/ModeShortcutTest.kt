// SPDX-License-Identifier: GPL-3.0-or-later
// The listening modes on the app icon's long press.
package io.github.micheledg.openbuds.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.service.quicksettings.TileService
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.micheledg.openbuds.R
import io.github.micheledg.openbuds.protocol.ListeningMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ModeShortcutTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val ns = "http://schemas.android.com/apk/res/android"

    /** Every shortcut names this package, this activity and a mode that exists. */
    @Test
    fun theShortcutsNameTheModes() {
        val modes = mutableListOf<String>()
        val xml = app.resources.getXml(R.xml.shortcuts)
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG) continue
            when (xml.name) {
                "intent" -> {
                    assertEquals(app.packageName, xml.getAttributeValue(ns, "targetPackage"))
                    assertEquals(ModeShortcutActivity::class.java.name, xml.getAttributeValue(ns, "targetClass"))
                }
                "extra" -> {
                    assertEquals(ModeShortcutActivity.EXTRA_MODE, xml.getAttributeValue(ns, "name"))
                    modes += xml.getAttributeValue(ns, "value")
                }
            }
        }
        assertEquals(ListeningMode.entries.map { it.name }.toSet(), modes.toSet())
    }

    /** Android starts nothing when the package is not written out, and the two files must not drift apart. */
    @Test
    fun theReleaseShortcutsAreTheSameForTheReleasePackage() {
        fun shortcuts(source: String) = File("src/$source/res/xml/shortcuts.xml").readText().substringAfter("<shortcuts")
        assertEquals(shortcuts("debug").replace("openbuds.debug\"", "openbuds\""), shortcuts("main"))
        assertTrue("android:targetPackage=\"io.github.micheledg.openbuds\"" in shortcuts("main"))
    }

    @Test
    fun withoutThePermissionTheAppAsksForIt() {
        assertEquals(MainActivity::class.java.name, start("Transparency")?.component?.className)
    }

    @Test
    fun withTheEarbudsAwayTheQuickViewShowsTheConnection() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val next = start("Transparency")
        assertEquals(QuickViewActivity::class.java.name, next?.component?.className)
        assertEquals(TileService.ACTION_QS_TILE_PREFERENCES, next?.action)
    }

    @Test
    fun anUnknownModeDoesNothing() = assertNull(start("Loud"))

    private fun start(mode: String): Intent? {
        val intent = Intent(app, ModeShortcutActivity::class.java).putExtra(ModeShortcutActivity.EXTRA_MODE, mode)
        val activity = Robolectric.buildActivity(ModeShortcutActivity::class.java, intent).create().get()
        assertTrue(activity.isFinishing)
        return shadowOf(activity).nextStartedActivity
    }
}
