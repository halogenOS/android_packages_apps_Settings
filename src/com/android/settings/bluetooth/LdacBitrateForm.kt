/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.text.style.TextAppearanceSpan
import android.view.View
import android.widget.CompoundButton
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.text.buildSpannedString
import androidx.core.text.inSpans
import androidx.core.view.isVisible
import com.android.bluetooth.audioquality.aidl.EncoderBitrateReading
import com.android.bluetooth.audioquality.aidl.LdacBitrate
import com.android.bluetooth.audioquality.aidl.LdacQuality
import com.android.bluetooth.audioquality.aidl.LdacRateFamily
import com.android.settings.R
import com.android.settingslib.bluetooth.audioquality.formatLabel
import com.android.settingslib.widget.MainSwitchBar
import kotlinx.coroutines.CoroutineScope

/**
 * The bitrate the user requested last, which the dialog shows in place of the reported setting
 * until the stack reports the setting after it.
 *
 * @property isStored whether the service answered that it stored [bitrate]
 */
private data class RequestedBitrate(val bitrate: LdacBitrate, val isStored: Boolean = false)

/**
 * The views of the LDAC bitrate dialog in [content], and [infoButton] in its title. [show] sets
 * them to the LDAC quality reported for the headset, [showReading] sets Playing now and the Playing
 * chip to the encoder reading, and each change the user makes goes to [requestBitrate] as the whole
 * new bitrate. Until the stack reports the setting after the last change, the views show that
 * change.
 */
internal class LdacBitrateForm(
    content: View,
    private val infoButton: View,
    scope: CoroutineScope,
    private val requestBitrate: (LdacBitrate) -> Unit,
) {
    private val context = content.context
    private val typingPause = TypingPause(scope)
    private val form: View = content.requireViewById(R.id.bluetooth_ldac_bitrate_form)
    private val adaptiveBar: MainSwitchBar =
        content.requireViewById(R.id.bluetooth_ldac_bitrate_adaptive)
    private val granularSwitch: CompoundButton =
        content.requireViewById(R.id.bluetooth_ldac_bitrate_granular)
    private val syncSwitch: CompoundButton =
        content.requireViewById(R.id.bluetooth_ldac_bitrate_sync)
    private val sliders: View = content.requireViewById(R.id.bluetooth_ldac_bitrate_sliders)
    private val sliderSections =
        listOf(R.id.bluetooth_ldac_bitrate_first_slider, R.id.bluetooth_ldac_bitrate_second_slider)
            .map { content.requireViewById<View>(it) }
            .map {
                LdacBitrateSliderSection(it, typingPause) { families, chosen ->
                    change { withSelection(families.columns, chosen) }
                }
            }
    private val scaleStart: TextView =
        content.requireViewById(R.id.bluetooth_ldac_bitrate_scale_start)
    private val scaleEnd: TextView = content.requireViewById(R.id.bluetooth_ldac_bitrate_scale_end)
    private val offloadNote: View =
        content.requireViewById(R.id.bluetooth_ldac_bitrate_offload_note)
    private val playingNow: TextView =
        content.requireViewById(R.id.bluetooth_ldac_bitrate_playing_now)
    private val setFailed: View = content.requireViewById(R.id.bluetooth_ldac_bitrate_set_failed)

    private var reported: LdacQuality? = null

    private var requested: RequestedBitrate? = null

    private var reading: EncoderBitrateReading? = null

    /** The reported quality with the setting the views show. */
    private val shown: LdacQuality?
        get() =
            reported?.let { quality ->
                requested?.let { quality.copy(bitrate = it.bitrate) } ?: quality
            }

    init {
        adaptiveBar.setTitle(context.getString(R.string.bluetooth_ldac_bitrate_adaptive))
        infoButton.setOnClickListener { shown?.let(::showTopStepNote) }
        adaptiveBar.setOnClickListener { change { bitrate.copy(adaptive = adaptiveBar.isChecked) } }
        granularSwitch.setOnClickListener {
            change { bitrate.copy(granularSelection = granularSwitch.isChecked) }
        }
        syncSwitch.setOnClickListener {
            change {
                if (syncSwitch.isChecked) {
                    bitrate.syncedTo(LdacRateFamily.leading)
                } else {
                    bitrate.copy(syncedRateFamilies = false)
                }
            }
        }
    }

    /**
     * Shows [quality]. While the headset does not report a quality, it shows the last one, with the
     * no-reading text in place of Playing now.
     */
    fun show(quality: LdacQuality?) {
        if (quality == null) {
            playingNow.text = context.getString(R.string.bluetooth_ldac_bitrate_no_reading)
            return
        }
        reported = quality
        requested = requested?.takeUnless { it.isStored || it.bitrate == quality.bitrate }
        showSetting()
        showPlayingNow()
    }

    fun showReading(reading: EncoderBitrateReading?) {
        this.reading = reading
        showPlayingNow()
    }

    /**
     * Shows whether the service stored [bitrate], and the reported setting if it did not store the
     * last requested one.
     */
    fun showSetResult(bitrate: LdacBitrate, isStored: Boolean) {
        setFailed.isVisible = !isStored
        val last = requested?.takeIf { it.bitrate == bitrate } ?: return
        requested = last.copy(isStored = true).takeIf { isStored }
        showSetting()
    }

    fun commitTypedValue() = sliderSections.forEach { it.commitTypedValue() }

    /**
     * Requests the bitrate that [changed] produces from the shown quality, unless [changed] leaves
     * the shown bitrate as it is or cannot produce a bitrate.
     */
    private fun change(changed: LdacQuality.() -> LdacBitrate?) {
        val quality = shown ?: return
        val bitrate = quality.changed()?.takeIf { it != quality.bitrate } ?: return
        requested = RequestedBitrate(bitrate)
        requestBitrate(bitrate)
        showSetting()
    }

    private fun showSetting() {
        val quality = shown ?: return
        form.visibility = View.VISIBLE
        adaptiveBar.isChecked = quality.bitrate.adaptive
        granularSwitch.isEnabled = !quality.encodedInHardware
        granularSwitch.isChecked = quality.isGranular
        granularSwitch.text =
            formatSwitchText(
                R.string.bluetooth_ldac_bitrate_granular_title,
                when {
                    quality.encodedInHardware ->
                        R.string.bluetooth_ldac_bitrate_offload_granular_summary
                    quality.isGranular -> R.string.bluetooth_ldac_bitrate_granular_on_summary
                    else -> R.string.bluetooth_ldac_bitrate_granular_off_summary
                },
            )
        syncSwitch.isEnabled = !quality.encodedInHardware
        syncSwitch.isChecked = quality.isSynced
        syncSwitch.text =
            formatSwitchText(
                R.string.bluetooth_ldac_bitrate_sync_title,
                when {
                    quality.encodedInHardware ->
                        R.string.bluetooth_ldac_bitrate_offload_sync_summary
                    quality.isSynced -> R.string.bluetooth_ldac_bitrate_sync_on_summary
                    else -> R.string.bluetooth_ldac_bitrate_sync_off_summary
                },
            )
        sliders.isVisible = quality.showsSliders
        val sliderFamilies =
            if (quality.isSynced) {
                listOf(SliderFamilies.Both)
            } else {
                SliderFamilies.Both.columns.map(SliderFamilies::One)
            }
        sliderSections.forEachIndexed { index, section ->
            section.show(quality, sliderFamilies.getOrNull(index))
        }
        val axis = quality.scale.values.frameLengths
        scaleStart.text = quality.scale.formatKbpsNumbers(context, axis.start, SliderFamilies.Both)
        scaleEnd.text =
            quality.scale.formatKbpsNumbers(context, axis.endInclusive, SliderFamilies.Both)
        offloadNote.isVisible = quality.encodedInHardware
        infoButton.isVisible = quality.isGranular
    }

    private fun showPlayingNow() {
        val quality = reported ?: return
        playingNow.text = quality.formatPlayingNow(context, reading)
        sliderSections.forEach { it.showPlayingRateFamily(reading?.rateFamily) }
    }

    /** Opens the note that a headset may play only up to the top step of [quality]. */
    private fun showTopStepNote(quality: LdacQuality) {
        val topStep = quality.scale.steps.max()
        AlertDialog.Builder(context)
            .setTitle(R.string.bluetooth_ldac_bitrate_info_title)
            .setMessage(
                context.getString(
                    R.string.bluetooth_ldac_bitrate_info_body,
                    quality.scale.bitrateAt(topStep, LdacRateFamily.KHZ_48).formatLabel(context),
                    LdacRateFamily.KHZ_48.formatName(context),
                    quality.scale.bitrateAt(topStep, LdacRateFamily.KHZ_44_1).formatLabel(context),
                    LdacRateFamily.KHZ_44_1.formatName(context),
                )
            )
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    /** The title of a switch with its summary in a smaller line under it. */
    private fun formatSwitchText(@StringRes title: Int, @StringRes summary: Int): CharSequence =
        buildSpannedString {
            append(context.getString(title))
            appendLine()
            inSpans(
                TextAppearanceSpan(context, android.R.style.TextAppearance_DeviceDefault_Small)
            ) {
                append(context.getString(summary))
            }
        }
}
