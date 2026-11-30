/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.view.Gravity
import android.view.View
import androidx.core.view.isVisible
import com.android.bluetooth.audioquality.aidl.LdacBitrate
import com.android.bluetooth.audioquality.aidl.LdacQuality
import com.android.bluetooth.audioquality.aidl.LdacRateFamily
import com.android.bluetooth.audioquality.aidl.with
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

/** The frame lengths the user can set the slider of [families] to, up to the link limit. */
private fun LdacQuality.selectionOf(families: SliderFamilies): LdacSliderSelection =
    when {
        encodedInHardware ->
            LdacSliderSelection.Single(scale.offloadFrameLengths[bitrate.offloadLevel])
        bitrate.adaptive ->
            LdacSliderSelection.Range(
                bitrate.adaptiveRange[families.shownFamily] ?: scale.defaultAdaptiveRange
            )
        else -> LdacSliderSelection.Single(bitrate.fixedFrameLength[families.shownFamily])
    }.cappedAt(scale.linkLimit)

/**
 * The bitrate with the slider of [families] set to [selection]. In hardware offload, a frame length
 * that no level encodes at leaves the bitrate as it is.
 */
internal fun LdacQuality.withSelection(
    families: SliderFamilies,
    selection: LdacSliderSelection,
): LdacBitrate =
    when (selection) {
        is LdacSliderSelection.Single ->
            if (encodedInHardware) {
                scale.offloadFrameLengths.levelAt(selection.frameLength)?.let {
                    bitrate.copy(offloadLevel = it)
                } ?: bitrate
            } else {
                bitrate.copy(
                    fixedFrameLength =
                        families.columns.fold(bitrate.fixedFrameLength) { values, family ->
                            values.with(family, selection.frameLength)
                        }
                )
            }
        is LdacSliderSelection.Range ->
            bitrate.copy(
                adaptiveRange =
                    families.columns.fold(bitrate.adaptiveRange) { values, family ->
                        values.with(family, selection.range)
                    }
            )
    }

/**
 * One slider of the LDAC bitrate dialog in [root], with the values of the rate families above it.
 *
 * @param onSelectionChosen runs with the families of the slider and the selection the user chose
 */
internal class LdacBitrateSliderSection(
    private val root: View,
    private val onSelectionChosen: (SliderFamilies, LdacSliderSelection) -> Unit,
) {
    private val context = root.context
    private val columns =
        listOf(
            LdacFamilyColumn(
                root.requireViewById(R.id.bluetooth_ldac_bitrate_family_start),
                Gravity.START or Gravity.CENTER_VERTICAL,
                ::commitBox,
            ),
            LdacFamilyColumn(
                root.requireViewById(R.id.bluetooth_ldac_bitrate_family_end),
                Gravity.END,
                ::commitBox,
            ),
        )
    private val slider: LdacBitrateSlider = root.requireViewById(R.id.bluetooth_ldac_bitrate_slider)

    /** The quality from the last [show]. */
    private var quality: LdacQuality? = null

    /** The families the slider sets, from the last [show]. */
    private var families: SliderFamilies = SliderFamilies.Both

    init {
        slider.onSelectionMoved = { selection -> quality?.let { showColumns(it, selection) } }
        slider.onSelectionChosen = { onSelectionChosen(families, it) }
    }

    /** Shows the slider of [families] in [quality], or hides the section for null. */
    fun show(quality: LdacQuality, families: SliderFamilies?) {
        root.isVisible = families != null
        if (families == null) {
            return
        }
        this.quality = quality
        this.families = families
        val selection = quality.selectionOf(families)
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

    /** Sends the text of the box the user types in, if one has focus. */
    fun commitTypedValue() = columns.forEach { it.commitTypedValue() }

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
     * Moves the handle at index [handle] to the stop whose bitrate for [family] is nearest to
     * [text], typed in kbps, and shows the value it moved to.
     */
    private fun commitBox(family: LdacRateFamily, handle: Int, text: CharSequence) {
        val quality = quality ?: return
        val selection = quality.selectionOf(families)
        val chosen =
            parseKbpsBitrate(text)
                ?.let { quality.nearestStop(family, it) }
                ?.let { selection.handles.getOrNull(handle)?.movedTo(it) } ?: selection
        showColumns(quality, chosen)
        onSelectionChosen(families, chosen)
    }
}
