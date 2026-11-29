/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.view.Gravity
import android.view.View
import androidx.core.view.isVisible
import com.android.bluetooth.audioquality.aidl.LdacBitrateSelection
import com.android.bluetooth.audioquality.aidl.LdacFrameLength
import com.android.bluetooth.audioquality.aidl.LdacQuality
import com.android.bluetooth.audioquality.aidl.LdacRateFamily
import com.android.settings.R
import com.android.settingslib.bluetooth.audioquality.formatLabel
import com.android.settingslib.bluetooth.audioquality.parseKbpsBitrate

/** The rate families one slider sets. */
internal sealed interface SliderFamilies {
    /** The families, in the order their values show. */
    val columns: List<LdacRateFamily>

    /** The family whose frame lengths the slider shows. */
    val shownFamily: LdacRateFamily

    /** How the columns place the value of each family. */
    val columnLayout: FamilyColumnLayout

    data class One(val family: LdacRateFamily) : SliderFamilies {
        override val columns
            get() = listOf(family)

        override val shownFamily
            get() = family

        override val columnLayout
            get() = FamilyColumnLayout.INLINE
    }

    /** Both families, set to the same frame lengths, with the leading family shown first. */
    data object Both : SliderFamilies {
        override val shownFamily = LdacRateFamily.leading

        override val columns = listOf(shownFamily) + LdacRateFamily.entries.minus(shownFamily)

        override val columnLayout = FamilyColumnLayout.STACKED
    }
}

/**
 * One slider of the LDAC bitrate dialog in [root], with the values of the rate families above it.
 *
 * @param onSelectionChosen runs with the families of the slider and the selection the user chose
 */
internal class LdacBitrateSliderSection(
    private val root: View,
    typingPause: TypingPause,
    private val onSelectionChosen: (SliderFamilies, LdacBitrateSelection) -> Unit,
) {
    private val context = root.context
    private val columns =
        listOf(
            LdacFamilyColumn(
                root.requireViewById(R.id.bluetooth_ldac_bitrate_family_start),
                Gravity.START or Gravity.CENTER_VERTICAL,
                typingPause,
                onBoxCommitted = ::commitBox,
                onTypingPaused = ::commitBoxAfterPause,
            ),
            LdacFamilyColumn(
                root.requireViewById(R.id.bluetooth_ldac_bitrate_family_end),
                Gravity.END,
                typingPause,
                onBoxCommitted = ::commitBox,
                onTypingPaused = ::commitBoxAfterPause,
            ),
        )
    private val slider: LdacBitrateSlider = root.requireViewById(R.id.bluetooth_ldac_bitrate_slider)

    private var quality: LdacQuality? = null

    private var families: SliderFamilies = SliderFamilies.Both

    init {
        slider.onSelectionMoved = { selection -> quality?.let { showColumns(it, selection) } }
        slider.onSelectionChosen = { onSelectionChosen(families, it.bitrateSelection) }
    }

    /** Shows the slider of [families] in [quality], or hides the section for null. */
    fun show(quality: LdacQuality, families: SliderFamilies?) {
        root.isVisible = families != null
        if (families == null) {
            return
        }
        this.quality = quality
        this.families = families
        val selection = quality.buildSliderSelection(families.shownFamily)
        val spokenFamily =
            families.formatPerFamily(context, R.string.bluetooth_ldac_bitrate_both_families_a11y) {
                it.formatName(context)
            }
        slider.show(
            LdacSliderContent(
                axis = quality.scale.values.frameLengths,
                linkLimit = quality.scale.linkLimit,
                linkLimitLabel =
                    context.getString(
                        R.string.bluetooth_ldac_bitrate_link_limit,
                        quality.scale.formatKbpsNumbers(context, quality.scale.linkLimit, families),
                    ),
                dots = if (quality.isGranular) emptyList() else quality.scale.steps,
                stops = quality.stops,
                selection = selection,
                handleNames =
                    selection.formatHandleNames(
                        context,
                        spokenFamily,
                        R.string.bluetooth_ldac_bitrate_slider_a11y,
                    ),
                describeFrameLength = { frameLength ->
                    families.formatPerFamily(context, R.string.bluetooth_ldac_bitrate_pair) {
                        quality.scale.bitrateAt(frameLength, it).formatLabel(context)
                    }
                },
            )
        )
        showColumns(quality, selection)
    }

    fun commitTypedValue() = columns.forEach { it.commitTypedValue() }

    fun showPlayingRateFamily(family: LdacRateFamily?) =
        columns.forEach { it.showPlayingRateFamily(family) }

    private fun showColumns(quality: LdacQuality, selection: LdacSliderSelection) =
        columns.forEachIndexed { index, column ->
            column.show(
                quality,
                families.columns.getOrNull(index),
                selection,
                families.columnLayout,
            )
        }

    /**
     * Moves [handle] to the stop whose bitrate for [family] is nearest to [text], typed in kbps,
     * and shows the value it moved to, or the value before when it does not move.
     */
    private fun commitBox(family: LdacRateFamily, handle: LdacSliderHandle, text: CharSequence) {
        val quality = quality ?: return
        moveOrRestoreShownValue(
            quality,
            handle,
            parseKbpsBitrate(text)?.let { quality.nearestStop(family, it) },
        )
    }

    /**
     * Moves [handle] as [commitBox] does, after a pause in typing, when
     * [LdacQuality.nearestStopWithin] finds a stop for [text]. The section commits any other text
     * when the user is done with the box.
     */
    private fun commitBoxAfterPause(
        family: LdacRateFamily,
        handle: LdacSliderHandle,
        text: CharSequence,
    ) {
        val quality = quality ?: return
        val stop = parseKbpsBitrate(text)?.let { quality.nearestStopWithin(family, it) } ?: return
        moveOrRestoreShownValue(quality, handle, stop)
    }

    private fun moveOrRestoreShownValue(
        quality: LdacQuality,
        handle: LdacSliderHandle,
        stop: LdacFrameLength?,
    ) {
        val selection = quality.buildSliderSelection(families.shownFamily)
        val chosen = stop?.let { selection.movedTo(handle, it) }
        showColumns(quality, chosen ?: selection)
        chosen?.let { onSelectionChosen(families, it.bitrateSelection) }
    }
}
