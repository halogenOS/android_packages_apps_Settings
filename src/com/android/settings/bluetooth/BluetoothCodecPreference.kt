/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.lifecycle.LifecycleOwner
import com.android.bluetooth.audioquality.aidl.AudioQuality
import com.android.settingslib.R
import com.android.settingslib.bluetooth.audioquality.AudioQualityServiceClient
import com.android.settingslib.bluetooth.audioquality.CodecChoice
import com.android.settingslib.bluetooth.audioquality.chosenCodecChoice
import com.android.settingslib.bluetooth.audioquality.codecChoices
import com.android.settingslib.bluetooth.audioquality.formatCodecChoiceLabel
import com.android.settingslib.bluetooth.audioquality.formatCodecChoiceSummary
import com.android.settingslib.bluetooth.audioquality.hasCodecChoice

/**
 * Lists Automatic and the codecs that [device] shares with the phone, and makes the chosen one the
 * codec choice for [device]. The row is shown only while there is a choice to make or to reset. No
 * entry is checked while the headset does not offer the chosen codec.
 */
internal class BluetoothCodecPreference(
    context: Context,
    audioQualityClient: AudioQualityServiceClient,
    device: BluetoothDevice,
    lifecycleOwner: LifecycleOwner,
) :
    AudioQualityListPreference<CodecChoice>(
        context,
        audioQualityClient,
        device,
        lifecycleOwner,
        KEY,
        R.string.bluetooth_codec_title,
    ) {
    override fun isShown(quality: AudioQuality) = quality.hasCodecChoice

    override fun optionsOf(quality: AudioQuality) = quality.codecChoices

    override fun chosenOptionOf(quality: AudioQuality) = quality.chosenCodecChoice

    override fun keyOf(quality: AudioQuality, option: CodecChoice) =
        when (option) {
            CodecChoice.Automatic -> AUTOMATIC_KEY
            is CodecChoice.Codec -> option.codecType.codecId.toString()
        }

    override fun formatEntry(quality: AudioQuality, option: CodecChoice) =
        quality.formatCodecChoiceLabel(context, option)

    override fun formatRowText(quality: AudioQuality) = quality.formatCodecChoiceSummary(context)

    override fun choose(option: CodecChoice) {
        audioQualityClient.setCodec(device, option)
    }

    companion object {
        const val KEY = "bluetooth_codec"

        /** The key of Automatic, which no codec ID matches. */
        private const val AUTOMATIC_KEY = "automatic"
    }
}
