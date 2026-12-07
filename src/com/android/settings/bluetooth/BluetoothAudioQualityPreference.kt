/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.lifecycle.LifecycleOwner
import com.android.bluetooth.audioquality.aidl.AudioQuality
import com.android.bluetooth.audioquality.aidl.AudioQualityLevel
import com.android.settingslib.R
import com.android.settingslib.bluetooth.audioquality.AudioQualityServiceClient
import com.android.settingslib.bluetooth.audioquality.formatLabel
import com.android.settingslib.bluetooth.audioquality.formatSummary
import com.android.settingslib.bluetooth.audioquality.isAdjustable

/**
 * Lists the audio quality levels of the A2DP codec used by [device], and sets the chosen level. The
 * row is shown only when the stack reports levels for the codec used by [device].
 */
internal class BluetoothAudioQualityPreference(
    context: Context,
    audioQualityClient: AudioQualityServiceClient,
    device: BluetoothDevice,
    lifecycleOwner: LifecycleOwner,
) :
    AudioQualityListPreference<AudioQualityLevel>(
        context,
        audioQualityClient,
        device,
        lifecycleOwner,
        KEY,
        R.string.bluetooth_audio_quality_title,
    ) {
    override fun isShown(quality: AudioQuality) = quality.isAdjustable

    override fun optionsOf(quality: AudioQuality) = quality.levels

    override fun chosenOptionOf(quality: AudioQuality) = quality.currentLevel

    // Scope the encoder mode to the codec ID so a stale dialog pick never applies after a codec switch.
    override fun keyOf(quality: AudioQuality, option: AudioQualityLevel) =
        "${quality.codecType.codecId}:${option.qualityMode}"

    override fun formatEntry(quality: AudioQuality, option: AudioQualityLevel) =
        option.formatLabel(context)

    override fun formatRowText(quality: AudioQuality) = quality.formatSummary(context)

    override fun choose(option: AudioQualityLevel) {
        audioQualityClient.setLevel(device, option)
    }

    companion object {
        const val KEY = "bluetooth_audio_quality"
    }
}
