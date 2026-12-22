// SPDX-License-Identifier: GPL-3.0-or-later
// Sets up and removes the companion association that gives background presence.
// See adr/0009-android-pixel-style-experience.md.
package io.github.micheledg.openbuds.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import io.github.micheledg.openbuds.bluetooth.Earbuds
import java.util.regex.Pattern

object Presence {
    private const val TAG = "OpenBuds"

    /** Android 13 or later: the association is read and removed with calls that Android 12 lacks. */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
    fun isSupported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)

    fun associations(context: Context): List<AssociationInfo> =
        if (isSupported(context)) context.getSystemService(CompanionDeviceManager::class.java).myAssociations else emptyList()

    fun isSetUp(context: Context): Boolean = associations(context).isNotEmpty()

    /**
     * Asks the system to associate the paired earbuds. [onConfirm] receives the
     * system dialog to launch; [onDone] gets whether presence is now set up.
     */
    @SuppressLint("MissingPermission")
    fun setUp(context: Context, onConfirm: (IntentSender) -> Unit, onDone: (Boolean) -> Unit) {
        if (!isSupported(context) || !BudsController.hasBluetoothPermission(context)) return onDone(false)
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        val device = Earbuds.bondedCandidates(adapter).firstOrNull() ?: return onDone(false)
        val filter = BluetoothDeviceFilter.Builder()
            .setAddress(device.address)
            .setNamePattern(Pattern.compile(Pattern.quote(device.name ?: "")))
            .build()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(filter)
            .setSingleDevice(true)
            .build()
        val cdm = context.getSystemService(CompanionDeviceManager::class.java)
        cdm.associate(
            request,
            context.mainExecutor,
            object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) = onConfirm(intentSender)

                override fun onAssociationCreated(associationInfo: AssociationInfo) {
                    onDone(observe(context, associationInfo))
                }

                override fun onFailure(error: CharSequence?) {
                    Log.w(TAG, "companion association failed: $error")
                    onDone(false)
                }
            },
        )
    }

    /** Re-arms presence for every association; the system keeps it across reboots, this is a safety net. */
    fun observeAll(context: Context) {
        if (!isSupported(context)) return
        associations(context).forEach { observe(context, it) }
    }

    @SuppressLint("MissingPermission")
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun observe(context: Context, info: AssociationInfo): Boolean = try {
        val cdm = context.getSystemService(CompanionDeviceManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            cdm.startObservingDevicePresence(ObservingDevicePresenceRequest.Builder().setAssociationId(info.id).build())
        } else {
            @Suppress("DEPRECATION")
            info.deviceMacAddress?.toString()?.let(cdm::startObservingDevicePresence)
        }
        true
    } catch (e: Exception) {
        Log.w(TAG, "could not observe presence", e)
        false
    }

    fun remove(context: Context) {
        if (!isSupported(context)) return
        val cdm = context.getSystemService(CompanionDeviceManager::class.java)
        associations(context).forEach { cdm.disassociate(it.id) }
    }
}
