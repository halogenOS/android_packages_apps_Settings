/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.android.bluetooth.audioquality.aidl.LdacBitrateSelection
import com.android.bluetooth.audioquality.aidl.LdacQuality
import com.android.bluetooth.audioquality.aidl.LdacRateFamily
import com.android.settings.R
import com.android.settingslib.bluetooth.audioquality.formatLabel

/** How a [LdacFamilyColumn] places the value of its family. */
internal enum class FamilyColumnLayout(val orientation: Int) {
    /** The value at the end of the name line, with the Playing chip beside the playing family. */
    INLINE(LinearLayout.HORIZONTAL),

    /** The value under the name. */
    STACKED(LinearLayout.VERTICAL),
}

private typealias BoxTextHandler =
    (family: LdacRateFamily, handle: LdacSliderHandle, text: CharSequence) -> Unit

/**
 * The name of one rate family with its value above a slider: as text, or with granular selection as
 * boxes to type each value of the slider in.
 *
 * @param onBoxCommitted runs when the user is done with the box for a handle, with the typed text
 * @param onTypingPaused runs when the user pauses typing in the box for a handle, with the typed
 *   text
 */
internal class LdacFamilyColumn(
    private val root: LinearLayout,
    gravity: Int,
    private val typingPause: TypingPause,
    private val onBoxCommitted: BoxTextHandler,
    private val onTypingPaused: BoxTextHandler,
) {
    private val context = root.context
    private val name: TextView = root.requireViewById(R.id.bluetooth_ldac_bitrate_family_name)
    private val playingChip: View = root.requireViewById(R.id.bluetooth_ldac_bitrate_family_playing)
    private val valueText: TextView = root.requireViewById(R.id.bluetooth_ldac_bitrate_family_value)
    private val boxes: List<EditText> =
        listOf(
                R.id.bluetooth_ldac_bitrate_family_lowest_box,
                R.id.bluetooth_ldac_bitrate_family_highest_box,
            )
            .map { root.requireViewById(it) }
    private val boxNames =
        boxes.map { box -> SpokenHint().also { ViewCompat.setAccessibilityDelegate(box, it) } }

    private var family: LdacRateFamily? = null

    private var layout: FamilyColumnLayout? = null

    private var playingRateFamily: LdacRateFamily? = null

    private var shownHandles: Set<LdacSliderHandle> = emptySet()

    private var typedHandle: LdacSliderHandle? = null

    init {
        root.gravity = gravity
        boxes.forEachIndexed { rank, box ->
            box.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    box.clearFocus()
                }
                false
            }
            box.doAfterTextChanged {
                if (box.hasFocus()) {
                    typingPause.restart { sendTypedValue(onTypingPaused) }
                }
            }
            box.setOnFocusChangeListener { _, hasFocus ->
                when {
                    hasFocus -> typedHandle = findHandleForBox(rank)
                    box.isShown -> commitTypedValue()
                    else -> endTyping()
                }
            }
        }
    }

    /** Sends the text of the box the user types in, if one has focus, and ends typing in it. */
    fun commitTypedValue() {
        sendTypedValue(onBoxCommitted)
        endTyping()
    }

    private fun endTyping() {
        typedHandle ?: return
        typingPause.cancel()
        typedHandle = null
    }

    private fun sendTypedValue(send: BoxTextHandler) {
        val handle = typedHandle ?: return
        val family = family ?: return
        send(family, handle, boxes[handle.rank].text)
    }

    private fun findHandleForBox(rank: Int) = shownHandles.find { it.rank == rank }

    fun showPlayingRateFamily(family: LdacRateFamily?) {
        playingRateFamily = family
        showPlayingChip()
    }

    /**
     * Shows [family] with its value of [selection] placed by [layout], or hides the column for
     * null.
     */
    fun show(
        quality: LdacQuality,
        family: LdacRateFamily?,
        selection: LdacSliderSelection,
        layout: FamilyColumnLayout,
    ) {
        this.family = family
        this.layout = layout
        root.isVisible = family != null
        if (family == null) {
            return
        }
        root.orientation = layout.orientation
        val familyName = family.formatName(context)
        name.text = familyName
        showPlayingChip()
        valueText.isVisible = !quality.isGranular
        val lowestBitrate = quality.scale.bitrateAt(selection.lowest, family)
        val highestBitrate = quality.scale.bitrateAt(selection.highest, family)
        valueText.text =
            when (selection.bitrateSelection) {
                is LdacBitrateSelection.Fixed,
                is LdacBitrateSelection.Offload -> highestBitrate.formatLabel(context)
                is LdacBitrateSelection.Adaptive ->
                    context.getString(
                        R.string.bluetooth_ldac_bitrate_range,
                        lowestBitrate.formatKbpsNumber(),
                        highestBitrate.formatKbpsNumber(),
                    )
            }
        val names =
            selection.formatHandleNames(
                context,
                familyName,
                R.string.bluetooth_ldac_bitrate_box_a11y,
            )
        shownHandles = selection.handles.keys
        typedHandle
            ?.takeIf { it !in shownHandles }
            ?.let { leftHandle ->
                endTyping()
                boxes[leftHandle.rank].clearFocus()
            }
        boxes.forEachIndexed { rank, box ->
            box.isVisible = quality.isGranular && findHandleForBox(rank) != null
        }
        selection.handles.forEach { (handle, frameLength) ->
            val box = boxes[handle.rank]
            boxNames[handle.rank].text = names[handle]
            if (!box.hasFocus()) {
                box.setText(quality.scale.bitrateAt(frameLength, family).formatKbpsNumber())
            }
        }
    }

    private fun showPlayingChip() {
        playingChip.isVisible =
            layout == FamilyColumnLayout.INLINE && family != null && family == playingRateFamily
    }
}
