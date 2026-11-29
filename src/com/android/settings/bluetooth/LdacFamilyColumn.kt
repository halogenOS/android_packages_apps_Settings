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

/**
 * The name of one rate family with its value above a slider: as text, or with granular selection as
 * boxes to type each value of the slider in.
 *
 * @param onBoxCommitted runs when the user is done typing in the box for a handle, with the typed
 *   text
 */
internal class LdacFamilyColumn(
    private val root: LinearLayout,
    gravity: Int,
    private val onBoxCommitted:
        (family: LdacRateFamily, handle: LdacSliderHandle, text: CharSequence) -> Unit,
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

    /** The family the column shows, from the last [show]. */
    private var family: LdacRateFamily? = null

    private var layout: FamilyColumnLayout? = null

    private var playingRateFamily: LdacRateFamily? = null

    private var boxHandles: Map<Int, LdacSliderHandle> = emptyMap()

    /** The box the user types in, or null while no box has focus. */
    private var typedBox: TypedBox? = null

    init {
        root.gravity = gravity
        boxes.forEachIndexed { slot, box ->
            box.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    box.clearFocus()
                }
                false
            }
            box.setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) {
                    typedBox = boxHandles[slot]?.let { TypedBox(box, it) }
                } else if (box.isShown) {
                    commitTypedValue()
                } else {
                    typedBox = null
                }
            }
        }
    }

    /** Sends the text of the box the user types in, if one has focus. */
    fun commitTypedValue() {
        val typed = typedBox ?: return
        val family = family ?: return
        typedBox = null
        onBoxCommitted(family, typed.handle, typed.box.text)
    }

    /** Shows the Playing chip while [family] plays, and hides the chip for null. */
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
        val bitrates = selection.handles.values.map { quality.scale.bitrateAt(it, family) }
        valueText.text =
            bitrates.singleOrNull()?.formatLabel(context)
                ?: context.getString(
                    R.string.bluetooth_ldac_bitrate_range,
                    bitrates.first().formatKbpsNumber(),
                    bitrates.last().formatKbpsNumber(),
                )
        val names =
            selection.formatHandleNames(
                context,
                familyName,
                R.string.bluetooth_ldac_bitrate_box_a11y,
            )
        boxHandles = selection.handles.keys.associateBy(LdacSliderHandle::rank)
        boxes.forEachIndexed { slot, box ->
            box.isVisible = quality.isGranular && slot in boxHandles
        }
        selection.handles.forEach { (handle, frameLength) ->
            val box = boxes[handle.rank]
            boxNames[handle.rank].text = names[handle]
            if (!box.hasFocus()) {
                box.setText(quality.scale.bitrateAt(frameLength, family).formatKbpsNumber())
            }
        }
    }

    private class TypedBox(val box: EditText, val handle: LdacSliderHandle)

    private fun showPlayingChip() {
        playingChip.isVisible =
            layout == FamilyColumnLayout.INLINE && family != null && family == playingRateFamily
    }
}
