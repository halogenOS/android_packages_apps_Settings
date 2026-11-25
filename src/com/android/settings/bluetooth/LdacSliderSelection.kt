/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import com.android.bluetooth.audioquality.aidl.LdacFrameLength
import com.android.bluetooth.audioquality.aidl.LdacFrameRange

/** What the user sets an [LdacBitrateSlider] to: one frame length, or the range of Adaptive. */
internal sealed interface LdacSliderSelection {
    /** The handles, shortest frame length first. */
    val handles: List<LdacSliderHandle>

    /** Whether the filled part of the track starts at the left end of the track. */
    val isFilledFromStart: Boolean

    /** Whether the filled part of the track covers [frameLength]. */
    fun fills(frameLength: LdacFrameLength): Boolean

    /** This selection with every handle at or below [limit]. */
    fun cappedAt(limit: LdacFrameLength): LdacSliderSelection

    data class Single(val frameLength: LdacFrameLength) : LdacSliderSelection {
        override val handles
            get() = listOf(LdacSliderHandle(frameLength, movedTo = ::Single))

        override val isFilledFromStart
            get() = true

        override fun fills(frameLength: LdacFrameLength) = frameLength <= this.frameLength

        override fun cappedAt(limit: LdacFrameLength) = Single(minOf(frameLength, limit))
    }

    data class Range(val range: LdacFrameRange) : LdacSliderSelection {
        override val handles
            get() =
                listOf(
                    LdacSliderHandle(range.min) { Range(range.copy(min = minOf(it, range.max))) },
                    LdacSliderHandle(range.max) { Range(range.copy(max = maxOf(it, range.min))) },
                )

        override val isFilledFromStart
            get() = false

        override fun fills(frameLength: LdacFrameLength) = frameLength in range.min..range.max

        override fun cappedAt(limit: LdacFrameLength) =
            Range(LdacFrameRange(min = minOf(range.min, limit), max = minOf(range.max, limit)))
    }
}

/**
 * A handle of an [LdacSliderSelection] at [frameLength]. [movedTo] gives the selection with the
 * handle moved to a frame length, or as far towards it as the other handle allows.
 */
internal class LdacSliderHandle(
    val frameLength: LdacFrameLength,
    val movedTo: (LdacFrameLength) -> LdacSliderSelection,
)
