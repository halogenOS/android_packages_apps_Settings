/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import com.android.bluetooth.audioquality.aidl.LdacBitrateScale
import com.android.bluetooth.audioquality.aidl.LdacBitrateSelection
import com.android.bluetooth.audioquality.aidl.LdacFrameLength
import com.android.bluetooth.audioquality.aidl.LdacQuality
import com.android.bluetooth.audioquality.aidl.LdacRangeEnd
import com.android.bluetooth.audioquality.aidl.LdacRateFamily

internal sealed interface LdacSliderHandle {
    /**
     * The position among the handles in one selection, counted from 0 at the left. The number box
     * for the handle and the accessibility virtual view ID for the handle both use this position.
     */
    val rank: Int

    /** The handle for a fixed frame length or a hardware offload level. */
    data object Single : LdacSliderHandle {
        override val rank = 0
    }

    data class RangeEnd(val end: LdacRangeEnd) : LdacSliderHandle {
        override val rank
            get() =
                when (end) {
                    LdacRangeEnd.LOWEST -> 0
                    LdacRangeEnd.HIGHEST -> 1
                }
    }
}

/**
 * What the user sets an [LdacBitrateSlider] to: [bitrateSelection] with one handle per frame length
 * LDAC encodes at.
 */
internal data class LdacSliderSelection(
    val bitrateSelection: LdacBitrateSelection,
    private val scale: LdacBitrateScale,
) {
    val handles: Map<LdacSliderHandle, LdacFrameLength> =
        when (bitrateSelection) {
            is LdacBitrateSelection.Fixed ->
                mapOf(LdacSliderHandle.Single to bitrateSelection.frameLength)
            is LdacBitrateSelection.Offload ->
                mapOf(
                    LdacSliderHandle.Single to scale.clampOffloadFrameLength(bitrateSelection.level)
                )
            is LdacBitrateSelection.Adaptive ->
                LdacRangeEnd.entries.associate {
                    LdacSliderHandle.RangeEnd(it) to bitrateSelection.range[it]
                }
        }

    val frameLengthsLeftToRight = handles.values.sorted()

    val lowest = handles.values.min()

    val highest = handles.values.max()

    val isFilledFromStart
        get() = bitrateSelection !is LdacBitrateSelection.Adaptive

    fun fills(frameLength: LdacFrameLength) =
        frameLength <= highest && (isFilledFromStart || frameLength >= lowest)

    /**
     * This selection with [handle] moved to [frameLength], or as far towards it as the other handle
     * allows. It returns null when the selection lacks [handle], and in hardware offload when no
     * level encodes at [frameLength].
     */
    fun movedTo(handle: LdacSliderHandle, frameLength: LdacFrameLength): LdacSliderSelection? =
        when (bitrateSelection) {
            is LdacBitrateSelection.Fixed ->
                LdacBitrateSelection.Fixed(frameLength).takeIf { handle == LdacSliderHandle.Single }
            is LdacBitrateSelection.Offload ->
                scale.offloadFrameLengths
                    .levelAt(frameLength)
                    ?.takeIf { handle == LdacSliderHandle.Single }
                    ?.let(LdacBitrateSelection::Offload)
            is LdacBitrateSelection.Adaptive ->
                (handle as? LdacSliderHandle.RangeEnd)?.let {
                    LdacBitrateSelection.Adaptive(
                        bitrateSelection.range.withEndAt(it.end, frameLength)
                    )
                }
        }?.let { copy(bitrateSelection = it) }
}

internal fun LdacQuality.buildSliderSelection(family: LdacRateFamily) =
    LdacSliderSelection(buildSelection(family), scale)
