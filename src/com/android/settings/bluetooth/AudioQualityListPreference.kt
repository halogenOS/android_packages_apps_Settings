/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.LifecycleOwner
import androidx.preference.ListPreference
import com.android.bluetooth.audioquality.aidl.AudioQuality
import com.android.settingslib.bluetooth.audioquality.AudioQualityServiceClient
import com.android.settingslib.spa.framework.util.collectLatestWithLifecycle
import kotlinx.coroutines.Job

/**
 * A row on the device page that lists options of the A2DP audio quality of [device], such as its
 * codecs or its levels, as reported by the audio quality service of the Bluetooth app while
 * [lifecycleOwner] is started, and passes the option the user picks to [choose]. Each entry value
 * is the key of an option, so a dialog restored after the page is recreated still finds the option
 * it shows.
 */
internal abstract class AudioQualityListPreference<T : Any>(
    context: Context,
    protected val audioQualityClient: AudioQualityServiceClient,
    protected val device: BluetoothDevice,
    private val lifecycleOwner: LifecycleOwner,
    key: String,
    @StringRes title: Int,
) : ListPreference(context) {
    /** The Job that collects the quality for [device] while the row is attached. */
    private var qualityCollection: Job? = null

    /** The quality whose options the entries show, or null while the row is hidden. */
    private var shownQuality: AudioQuality? = null

    /** A key picked from a restored dialog before the first quality arrived, applied once it does. */
    private var pendingKey: String? = null

    init {
        this.key = key
        isVisible = false
        setTitle(title)
        setDialogTitle(title)
        // The Bluetooth stack stores the choice, and the row shows the choice it reports.
        isPersistent = false
        setOnPreferenceChangeListener { _, pickedKey ->
            val keyString = pickedKey as? String
            val quality = shownQuality
            if (keyString != null) {
                if (quality != null) {
                    applyPickedKey(quality, keyString)
                } else {
                    pendingKey = keyString
                }
            }
            false
        }
    }

    /** True when [quality] offers something to choose, so the row is shown. */
    protected abstract fun isShown(quality: AudioQuality): Boolean

    /** The options of [quality], in the order of the entries. */
    protected abstract fun optionsOf(quality: AudioQuality): List<T>

    /** The option in use for [quality], or null while it uses none. No entry is checked for it. */
    protected abstract fun chosenOptionOf(quality: AudioQuality): T?

    /** The key of [option] within [quality], unique to that option across codec changes. */
    protected abstract fun keyOf(quality: AudioQuality, option: T): String

    /** The entry text of [option] of [quality]. */
    protected abstract fun formatEntry(quality: AudioQuality, option: T): CharSequence

    /** The summary of the row for [quality], before the line shown while it is not connected. */
    protected abstract fun formatRowText(quality: AudioQuality): CharSequence

    /** Makes [option] the choice for [device] through the audio quality service. */
    protected abstract fun choose(option: T)

    private fun applyPickedKey(quality: AudioQuality, pickedKey: String) {
        optionsOf(quality).find { keyOf(quality, it) == pickedKey }?.let(::choose)
    }

    private fun showQuality(quality: AudioQuality?) {
        val shown = quality?.takeIf(::isShown)
        isVisible = shown != null
        shownQuality = shown
        val pending = pendingKey
        pendingKey = null
        shown?.let {
            val options = optionsOf(it)
            summary = it.formatRowSummary(context, formatRowText(it))
            entries = options.map { option -> formatEntry(it, option) }.toTypedArray()
            entryValues = options.map { option -> keyOf(it, option) }.toTypedArray()
            value = chosenOptionOf(it)?.takeIf { chosen -> chosen in options }?.let { chosen -> keyOf(it, chosen) }
            if (pending != null) {
                applyPickedKey(it, pending)
            }
        }
    }

    override fun onAttached() {
        super.onAttached()
        qualityCollection =
            audioQualityClient
                .qualityFlow(device)
                .collectLatestWithLifecycle(lifecycleOwner, action = ::showQuality)
    }

    override fun onDetached() {
        qualityCollection?.cancel()
        super.onDetached()
    }
}
