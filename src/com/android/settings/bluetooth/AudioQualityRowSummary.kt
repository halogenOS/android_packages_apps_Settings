/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.content.Context
import androidx.core.text.buildSpannedString
import com.android.bluetooth.audioquality.aidl.AudioQuality
import com.android.settings.R

/**
 * The summary of a row on the device page that shows [text] for this quality, with a second line
 * that says changes apply on the next connection while the headset is not connected.
 */
internal fun AudioQuality.formatRowSummary(context: Context, text: CharSequence): CharSequence =
    if (isConnected) {
        text
    } else {
        buildSpannedString {
            append(text)
            appendLine()
            append(context.getString(R.string.bluetooth_audio_quality_not_connected))
        }
    }
