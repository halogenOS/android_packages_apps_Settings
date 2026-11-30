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
    private val onBoxCommitted: (family: LdacRateFamily, handle: Int, text: CharSequence) -> Unit,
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

    /** The index of the handle whose box the user types in, or null while no box has focus. */
    private var typedHandle: Int? = null

    init {
        root.gravity = gravity
        boxes.forEachIndexed { handle, box ->
            box.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    box.clearFocus()
                }
                false
            }
            box.setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) {
                    typedHandle = handle
                } else if (box.isShown) {
                    commitTypedValue()
                } else {
                    typedHandle = null
                }
            }
        }
    }

    /** Sends the text of the box the user types in, if one has focus. */
    fun commitTypedValue() {
        val handle = typedHandle ?: return
        val family = family ?: return
        typedHandle = null
        onBoxCommitted(family, handle, boxes[handle].text)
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
        root.isVisible = family != null
        if (family == null) {
            return
        }
        root.orientation = layout.orientation
        val familyName = family.formatName(context)
        name.text = familyName
        playingChip.isVisible =
            layout == FamilyColumnLayout.INLINE && family == quality.playingRateFamily
        valueText.isVisible = !quality.isGranular
        valueText.text =
            when (selection) {
                is LdacSliderSelection.Single ->
                    quality.scale.bitrateAt(selection.frameLength, family).formatLabel(context)
                is LdacSliderSelection.Range ->
                    context.getString(
                        R.string.bluetooth_ldac_bitrate_range,
                        quality.scale.bitrateAt(selection.range.min, family).formatKbpsNumber(),
                        quality.scale.bitrateAt(selection.range.max, family).formatKbpsNumber(),
                    )
            }
        val names =
            selection.formatHandleNames(
                context,
                familyName,
                R.string.bluetooth_ldac_bitrate_box_a11y,
            )
        boxes.forEachIndexed { handle, box ->
            val frameLength = selection.handles.getOrNull(handle)?.frameLength
            box.isVisible = quality.isGranular && frameLength != null
            boxNames[handle].text = names.getOrNull(handle)
            if (frameLength != null && !box.hasFocus()) {
                box.setText(quality.scale.bitrateAt(frameLength, family).formatKbpsNumber())
            }
        }
    }
}
