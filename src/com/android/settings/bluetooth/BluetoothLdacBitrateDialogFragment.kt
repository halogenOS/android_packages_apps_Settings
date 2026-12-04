/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import android.app.Dialog
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothStatusCodes
import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.android.bluetooth.audioquality.aidl.AudioQualityCall
import com.android.bluetooth.audioquality.aidl.LdacBitrate
import com.android.settings.R
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

private const val TAG = "LdacBitrateDialog"
private const val ARG_DEVICE = "device"

/**
 * Sets the LDAC bitrate for a headset through the audio quality service of the Bluetooth app, and
 * shows the bitrate the encoder runs at. Each change goes to the service at once, one at a time,
 * and the dialog shows the setting the stack reports for the headset. The dialog uses the client of
 * the device page that opened it, and sends the changes in the scope of that page, so a change made
 * just before the dialog closes still reaches the service.
 */
internal class BluetoothLdacBitrateDialogFragment : DialogFragment() {
    private val latestBitrateRequest = Channel<LdacBitrate>(Channel.CONFLATED)

    private lateinit var form: LdacBitrateForm

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val page = requireParentFragment()
        val audioQualityClient = AudioQualityClientViewModel.clientOf(page)
        val device =
            checkNotNull(requireArguments().getParcelable(ARG_DEVICE, BluetoothDevice::class.java))
        val inflater = LayoutInflater.from(context)
        val title = inflater.inflate(R.layout.bluetooth_ldac_bitrate_dialog_title, null)
        val content = inflater.inflate(R.layout.bluetooth_ldac_bitrate_dialog, null)
        val shownForm =
            LdacBitrateForm(
                content,
                title.requireViewById(R.id.bluetooth_ldac_bitrate_info),
                lifecycleScope,
            ) {
                latestBitrateRequest.trySend(it).getOrThrow()
            }
        form = shownForm
        val sendQueueLines = SendQueueLines(content)
        page.lifecycleScope.launch {
            for (bitrate in latestBitrateRequest) {
                val result = audioQualityClient.setLdacBitrate(device, bitrate)
                shownForm.showSetResult(
                    bitrate,
                    isStored = result == AudioQualityCall.Returned(BluetoothStatusCodes.SUCCESS),
                )
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    audioQualityClient.qualityFlow(device).collect { shownForm.show(it?.ldac) }
                }
                launch {
                    audioQualityClient.encoderBitrateFlow(device).collect {
                        shownForm.showReading(it)
                    }
                }
                launch {
                    audioQualityClient.sendQueueFlow(device).collect { sendQueueLines.show(it) }
                }
            }
        }
        return AlertDialog.Builder(context)
            .setCustomTitle(title)
            .setView(content)
            .setPositiveButton(com.android.settingslib.R.string.done, null)
            .create()
    }

    override fun onDismiss(dialog: DialogInterface) {
        form.commitTypedValue()
        super.onDismiss(dialog)
    }

    override fun onDestroy() {
        latestBitrateRequest.close()
        super.onDestroy()
    }

    companion object {
        /** Opens the dialog for the LDAC bitrate for [device]. */
        fun show(device: BluetoothDevice, fragmentManager: FragmentManager) =
            BluetoothLdacBitrateDialogFragment()
                .apply { arguments = Bundle().apply { putParcelable(ARG_DEVICE, device) } }
                .show(fragmentManager, TAG)
    }
}
