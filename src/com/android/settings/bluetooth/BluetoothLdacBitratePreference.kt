/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.core.text.buildSpannedString
import androidx.fragment.app.Fragment
import androidx.preference.Preference
import com.android.settingslib.R
import com.android.settingslib.bluetooth.audioquality.AudioQualityServiceClient
import com.android.settingslib.bluetooth.audioquality.AudioQualityWithReading
import com.android.settingslib.bluetooth.audioquality.formatSummary
import com.android.settingslib.spa.framework.util.collectLatestWithLifecycle
import kotlinx.coroutines.Job

/**
 * The Audio quality row of a headset on LDAC: the codec with the bitrate it plays at, and under it
 * the Playing now line, as the audio quality service of the Bluetooth app reports them for [device]
 * while [fragment] is started. The row opens [BluetoothLdacBitrateDialogFragment]. It shows only
 * while [device] uses LDAC, or used LDAC at the last connection.
 */
internal class BluetoothLdacBitratePreference(
    context: Context,
    private val audioQualityClient: AudioQualityServiceClient,
    private val device: BluetoothDevice,
    private val fragment: Fragment,
) : Preference(context) {
    /** The Job that collects the quality for [device] while the row is attached. */
    private var qualityCollection: Job? = null

    init {
        key = KEY
        isVisible = false
        setTitle(R.string.bluetooth_audio_quality_title)
    }

    private fun showQuality(qualityWithReading: AudioQualityWithReading?) {
        val ldac = qualityWithReading?.quality?.ldac
        isVisible = ldac != null
        if (qualityWithReading != null && ldac != null) {
            summary = buildSpannedString {
                append(qualityWithReading.formatSummary(context))
                appendLine()
                append(ldac.formatPlayingNow(context, qualityWithReading.encoderBitrateReading))
            }
        }
    }

    override fun onClick() =
        BluetoothLdacBitrateDialogFragment.show(device, fragment.childFragmentManager)

    override fun onAttached() {
        super.onAttached()
        qualityCollection =
            audioQualityClient
                .qualityWithReadingFlow(device)
                .collectLatestWithLifecycle(fragment, action = ::showQuality)
    }

    override fun onDetached() {
        qualityCollection?.cancel()
        super.onDetached()
    }

    companion object {
        const val KEY = "bluetooth_ldac_bitrate"
    }
}
