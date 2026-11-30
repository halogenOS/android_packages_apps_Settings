/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.development.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import com.android.bluetooth.audioquality.aidl.AudioQuality
import com.android.bluetooth.audioquality.aidl.LdacBitrate
import com.android.bluetooth.audioquality.aidl.LdacFrameLength
import com.android.bluetooth.audioquality.aidl.LdacOffloadLevel
import com.android.bluetooth.audioquality.aidl.LdacPerRateFamily
import com.android.bluetooth.audioquality.aidl.LdacQuality
import com.android.settings.bluetooth.AudioQualityClientViewModel
import com.android.settingslib.core.lifecycle.Lifecycle
import com.android.settingslib.spa.framework.util.collectLatestWithLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val KEY = "bluetooth_a2dp_ldac_playback_quality"

/**
 * The index [BaseBluetoothDialogPreference] reads as a setting that matches none of the choices.
 */
private const val NO_CHOICE_INDEX = -1

/**
 * A choice of the developer option LDAC Playback Quality, at [dialogIndex] in its dialog.
 *
 * @property offloadLevel the hardware offload level the choice sets, with Adaptive off at the frame
 *   length of that level for both rate families, or null for Best effort, which turns Adaptive on
 */
private enum class LdacPlaybackQuality(val dialogIndex: Int, val offloadLevel: LdacOffloadLevel?) {
    OPTIMIZED_FOR_AUDIO_QUALITY(dialogIndex = 0, offloadLevel = LdacOffloadLevel.HIGH),
    BALANCED(dialogIndex = 1, offloadLevel = LdacOffloadLevel.MID),
    OPTIMIZED_FOR_CONNECTION_QUALITY(dialogIndex = 2, offloadLevel = LdacOffloadLevel.LOW),
    BEST_EFFORT(dialogIndex = 3, offloadLevel = null);

    /** The bitrate of [quality] with this choice. Best effort keeps the range of Adaptive. */
    fun applyTo(quality: LdacQuality): LdacBitrate =
        when (offloadLevel) {
            null -> quality.bitrate.copy(adaptive = true)
            else ->
                quality.bitrate.copy(
                    adaptive = false,
                    fixedFrameLength = quality.frameLengthsAt(offloadLevel),
                    offloadLevel = offloadLevel,
                )
        }

    /** Whether the encoder for [quality] runs at this choice. */
    fun isInForce(quality: LdacQuality): Boolean =
        when (offloadLevel) {
            null -> quality.bitrate.adaptive
            else ->
                !quality.bitrate.adaptive &&
                    if (quality.encodedInHardware) {
                        quality.bitrate.offloadLevel == offloadLevel
                    } else {
                        quality.bitrate.fixedFrameLength == quality.frameLengthsAt(offloadLevel)
                    }
        }
}

/** The frame length of [level] for both rate families, as the stack reports it. */
private fun LdacQuality.frameLengthsAt(
    level: LdacOffloadLevel
): LdacPerRateFamily<LdacFrameLength> =
    scale.offloadFrameLengths[level].let { LdacPerRateFamily(at44_1kHz = it, at48kHz = it) }

/** The choice the encoder runs at, or null while the setting matches none. */
private val LdacQuality.playbackQuality: LdacPlaybackQuality?
    get() = LdacPlaybackQuality.entries.find { it.isInForce(this) }

/** The LDAC quality of [device], the active A2DP headset. */
private data class ActiveHeadsetLdacQuality(val device: BluetoothDevice, val quality: LdacQuality)

/**
 * Controls the developer option LDAC Playback Quality. A choice sets the LDAC bitrate for the
 * active A2DP headset through the audio quality service of the Bluetooth app, the same setting the
 * device page sets. The option is enabled while the active headset uses LDAC, and shows the choice
 * the encoder runs at, or none while the setting matches none.
 *
 * @param page the page that shows the option, or null for the search index
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class BluetoothQualityDialogPreferenceController(
    context: Context,
    lifecycle: Lifecycle?,
    private val page: Fragment?,
) :
    AbstractBluetoothPreferenceController(context, lifecycle, null),
    BaseBluetoothDialogPreference.Callback {
    private val activeDevice = MutableStateFlow<BluetoothDevice?>(null)

    /** The LDAC quality of the active headset, while it uses LDAC. */
    private var activeHeadset: ActiveHeadsetLdacQuality? = null

    override fun getPreferenceKey() = KEY

    override fun displayPreference(screen: PreferenceScreen) {
        super.displayPreference(screen)
        (mPreference as BaseBluetoothDialogPreference).setCallback(this)
        val page = page ?: return
        val audioQualityClient = AudioQualityClientViewModel.clientOf(page)
        activeDevice
            .flatMapLatest { device ->
                device?.let {
                    audioQualityClient.qualityFlow(device).map { quality ->
                        quality?.takeIf(AudioQuality::isConnected)?.ldac?.let {
                            ActiveHeadsetLdacQuality(device, it)
                        }
                    }
                } ?: flowOf(null)
            }
            .collectLatestWithLifecycle(page) {
                activeHeadset = it
                updateState(mPreference)
            }
    }

    override fun updateState(preference: Preference) {
        activeDevice.value = getA2dpActiveDevice()
        super.updateState(preference)
        preference.isEnabled = activeHeadset != null
    }

    override fun getSummary(): CharSequence =
        activeHeadset?.quality?.playbackQuality?.let {
            (mPreference as BaseBluetoothDialogPreference).generateSummary(it.dialogIndex)
        } ?: ""

    override fun getCurrentConfigIndex() =
        activeHeadset?.quality?.playbackQuality?.dialogIndex ?: NO_CHOICE_INDEX

    override fun getSelectableIndex() = LdacPlaybackQuality.entries.map { it.dialogIndex }

    override fun onIndexUpdated(index: Int) {
        val choice = LdacPlaybackQuality.entries.find { it.dialogIndex == index } ?: return
        val headset = activeHeadset ?: return
        val page = page ?: return
        val audioQualityClient = AudioQualityClientViewModel.clientOf(page)
        page.lifecycleScope.launch {
            audioQualityClient.setLdacBitrate(headset.device, choice.applyTo(headset.quality))
        }
    }
}
