/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.content.res.ColorStateList
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.StaticLayout
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.view.doOnLayout
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import com.android.bluetooth.audioquality.aidl.SendQueueReading
import com.android.settings.R
import com.android.settingslib.widget.theme.R as ThemeR
import java.text.NumberFormat
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.DurationUnit

/** How the send queue fared during a reading, by the colour of its meter and its value text. */
private enum class SendQueueFill(@ColorRes val meterColor: Int, @StringRes val valueText: Int) {
    KEPT_UP(ThemeR.color.settingslib_materialColorPrimary, R.string.bluetooth_send_queue_fill),
    CONGESTED(
        ThemeR.color.settingslib_colorBackgroundLevel_medium,
        R.string.bluetooth_send_queue_fill,
    ),
    DROPPED(ThemeR.color.settingslib_materialColorError, R.string.bluetooth_send_queue_dropped),
}

/**
 * Whether the link to the headset took every packet during a reading, each shown by its own view
 * of the link line.
 */
private enum class SendLinkState(
    @IdRes val view: Int,
    @StringRes val text: Int,
    @ColorRes val dotColor: Int,
) {
    CLEAR(
        R.id.bluetooth_send_link_clear,
        R.string.bluetooth_send_link_clear,
        ThemeR.color.settingslib_materialColorPrimary,
    ),
    CONGESTED(
        R.id.bluetooth_send_link_congested,
        R.string.bluetooth_send_link_congested,
        ThemeR.color.settingslib_materialColorError,
    ),
}

private val SendQueueReading.fill
    get() =
        when {
            dropped -> SendQueueFill.DROPPED
            congested -> SendQueueFill.CONGESTED
            else -> SendQueueFill.KEPT_UP
        }

private val SendQueueReading.linkState
    get() = if (congested) SendLinkState.CONGESTED else SendLinkState.CLEAR

/**
 * Keeps this view at the line count of the tallest of [texts] at its width, so a change between
 * them does not move the views around it.
 */
private fun TextView.holdLinesOf(texts: List<CharSequence>) = doOnLayout {
    val textWidth = width - totalPaddingStart - totalPaddingEnd
    val lines =
        texts.maxOf { text ->
            StaticLayout.Builder.obtain(text, 0, text.length, paint, textWidth)
                .setBreakStrategy(breakStrategy)
                .setHyphenationFrequency(hyphenationFrequency)
                .build()
                .lineCount
        }
    if (minLines != lines) {
        minLines = lines
    }
}

/**
 * The queue line and the link line of the LDAC bitrate dialog in [content]. [show] sets them to a
 * send queue reading for the headset, and hides them while there is none.
 */
internal class SendQueueLines(content: View) {
    private val context = content.context
    private val lines: View = content.requireViewById(R.id.bluetooth_send_queue_lines)
    private val meter: ProgressBar = content.requireViewById(R.id.bluetooth_send_queue_meter)
    private val queueValue: TextView = content.requireViewById(R.id.bluetooth_send_queue_value)
    private val linkStates: Map<SendLinkState, TextView> =
        SendLinkState.entries.associateWith { state ->
            content.requireViewById<TextView>(state.view).also {
                it.text = formatWithDot(context, state.dotColor, context.getString(state.text))
            }
        }
    private val readingWindow: TextView =
        content.requireViewById(R.id.bluetooth_send_reading_window)
    private val packetCountFormat = NumberFormat.getIntegerInstance()
    private val windowFormat =
        MeasureFormat.getInstance(Locale.getDefault(), MeasureFormat.FormatWidth.SHORT)

    /** Shows [reading], or hides the lines for null. */
    fun show(reading: SendQueueReading?) {
        lines.isVisible = reading != null
        if (reading == null) {
            return
        }
        val fill = reading.fill
        meter.max = reading.limitPackets
        meter.progress = reading.peakPackets
        meter.progressTintList = ColorStateList.valueOf(context.getColor(fill.meterColor))
        queueValue.text = formatQueueValue(fill, reading.peakPackets, reading.limitPackets)
        queueValue.holdLinesOf(
            SendQueueFill.entries.map {
                formatQueueValue(
                    it,
                    peakPackets = reading.limitPackets,
                    limitPackets = reading.limitPackets,
                )
            }
        )
        val link = reading.linkState
        linkStates.forEach { (state, view) -> view.isInvisible = state != link }
        readingWindow.text =
            context.getString(
                R.string.bluetooth_send_reading_window,
                windowFormat.format(
                    Measure(
                        reading.windowMillis.milliseconds.toDouble(DurationUnit.SECONDS),
                        MeasureUnit.SECOND,
                    )
                ),
            )
    }

    private fun formatQueueValue(fill: SendQueueFill, peakPackets: Int, limitPackets: Int) =
        context.getString(
            fill.valueText,
            packetCountFormat.format(peakPackets),
            packetCountFormat.format(limitPackets),
        )
}
