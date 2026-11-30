/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.content.Context
import android.text.style.BulletSpan
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.core.text.buildSpannedString
import androidx.core.text.inSpans
import com.android.bluetooth.audioquality.aidl.AudioQualityLevel
import com.android.bluetooth.audioquality.aidl.EncoderBitrateReading
import com.android.bluetooth.audioquality.aidl.LdacBitrateScale
import com.android.bluetooth.audioquality.aidl.LdacFrameLength
import com.android.bluetooth.audioquality.aidl.LdacQuality
import com.android.bluetooth.audioquality.aidl.LdacRateFamily
import com.android.settings.R
import com.android.settingslib.bluetooth.audioquality.formatLabel
import com.android.settingslib.bluetooth.audioquality.kbps
import com.android.settingslib.widget.theme.R as ThemeR
import java.text.NumberFormat

private const val HERTZ_PER_KILOHERTZ = 1000.0

/** The rate family of the stream the phone encodes for the headset, or null while none plays. */
internal val LdacQuality.playingRateFamily: LdacRateFamily?
    get() =
        when (val reading = encoderBitrate) {
            is EncoderBitrateReading.Running -> reading.rateFamily
            is EncoderBitrateReading.EncodedInHardware -> reading.rateFamily
            EncoderBitrateReading.NotActiveDevice,
            EncoderBitrateReading.UnsupportedByCodec,
            EncoderBitrateReading.NoPacketSent,
            EncoderBitrateReading.NotConnected -> null
        }

/** The sample rates the dialog names a family by, lowest first. */
private val LdacRateFamily.namedSampleRatesHz: List<Int>
    get() =
        when (this) {
            LdacRateFamily.KHZ_44_1 -> listOf(44_100, 88_200)
            LdacRateFamily.KHZ_48 -> listOf(48_000, 96_000)
        }

/** The name of this family by its sample rates, such as "44.1/88.2 kHz". */
internal fun LdacRateFamily.formatName(context: Context): String =
    context.getString(
        R.string.bluetooth_ldac_bitrate_family,
        namedSampleRatesHz.joinToString("/", transform = ::formatKilohertz),
    )

/** A sample rate in kHz without unit, such as "44.1" or "48". */
private fun formatKilohertz(sampleRateHz: Int): String =
    NumberFormat.getNumberInstance()
        .apply { maximumFractionDigits = 1 }
        .format(sampleRateHz / HERTZ_PER_KILOHERTZ)

/** This bitrate as a number of kbps without unit, such as "990". */
internal fun AudioQualityLevel.Bitrate.Fixed.formatKbpsNumber(): String = "%d".format(kbps)

/**
 * A text per family of [SliderFamilies.columns] made by [format], or for both families the two
 * texts joined by [bothFamilies], in the order of the columns.
 */
internal fun SliderFamilies.formatPerFamily(
    context: Context,
    @StringRes bothFamilies: Int,
    format: (LdacRateFamily) -> String,
): String {
    val texts = columns.map(format)
    return texts.singleOrNull() ?: context.getString(bothFamilies, texts[0], texts[1])
}

/** The bitrates at [frameLength] for [families] as numbers, such as "990 / 909". */
internal fun LdacBitrateScale.formatKbpsNumbers(
    context: Context,
    frameLength: LdacFrameLength,
    families: SliderFamilies,
): String =
    families.formatPerFamily(context, R.string.bluetooth_ldac_bitrate_pair) {
        bitrateAt(frameLength, it).formatKbpsNumber()
    }

/**
 * The spoken names of the handles of this selection for [family], with [singleHandleName] for the
 * one handle of a single value.
 */
internal fun LdacSliderSelection.formatHandleNames(
    context: Context,
    family: String,
    @StringRes singleHandleName: Int,
): List<String> =
    when (this) {
        is LdacSliderSelection.Single -> listOf(singleHandleName)
        is LdacSliderSelection.Range ->
            listOf(
                R.string.bluetooth_ldac_bitrate_lowest_a11y,
                R.string.bluetooth_ldac_bitrate_highest_a11y,
            )
    }.map { context.getString(it, family) }

/**
 * The line that shows what the encoder sends to the headset now, with a dot while it plays, or why
 * the reading is unavailable.
 */
internal fun LdacQuality.formatPlayingNow(context: Context): CharSequence =
    when (val reading = encoderBitrate) {
        is EncoderBitrateReading.Running ->
            formatWithDot(
                context,
                ThemeR.color.settingslib_materialColorPrimary,
                context.getString(
                    R.string.bluetooth_ldac_bitrate_playing_now,
                    reading.format(context, isAdaptive = bitrate.adaptive),
                ),
            )
        EncoderBitrateReading.NoPacketSent ->
            context.getString(R.string.bluetooth_ldac_bitrate_not_playing)
        EncoderBitrateReading.NotActiveDevice ->
            context.getString(R.string.bluetooth_ldac_bitrate_not_active)
        is EncoderBitrateReading.EncodedInHardware ->
            context.getString(
                R.string.bluetooth_ldac_bitrate_playing_now,
                reading.format(context, scale),
            )
        EncoderBitrateReading.UnsupportedByCodec ->
            context.getString(R.string.bluetooth_ldac_bitrate_no_reading)
        EncoderBitrateReading.NotConnected ->
            context.getString(R.string.bluetooth_audio_quality_not_connected)
    }

/** [text] after a dot in [dotColor], the dot that marks a live state in the dialog. */
internal fun formatWithDot(
    context: Context,
    @ColorRes dotColor: Int,
    text: CharSequence,
): CharSequence = buildSpannedString {
    inSpans(
        BulletSpan(
            context.resources.getDimensionPixelSize(R.dimen.ldac_bitrate_playing_dot_gap),
            context.getColor(dotColor),
            context.resources.getDimensionPixelSize(R.dimen.ldac_bitrate_playing_dot_radius),
        )
    ) {
        append(text)
    }
}

private fun EncoderBitrateReading.EncodedInHardware.format(
    context: Context,
    scale: LdacBitrateScale,
): String =
    context.getString(
        R.string.bluetooth_ldac_bitrate_reading_offload,
        offloadLevel?.let { level ->
            SliderFamilies.Both.formatPerFamily(context, R.string.bluetooth_ldac_bitrate_pair) {
                scale.bitrateAt(scale.offloadFrameLengths[level], it).formatLabel(context)
            }
        } ?: context.getString(R.string.bluetooth_ldac_bitrate_adaptive),
        formatKilohertz(sampleRateHz),
    )

private fun EncoderBitrateReading.Running.format(context: Context, isAdaptive: Boolean): String {
    val reading =
        context.getString(
            R.string.bluetooth_ldac_bitrate_reading,
            bitrate.formatLabel(context),
            formatKilohertz(sampleRateHz),
        )
    return if (isAdaptive) {
        context.getString(R.string.bluetooth_ldac_bitrate_reading_adaptive, reading)
    } else {
        reading
    }
}
