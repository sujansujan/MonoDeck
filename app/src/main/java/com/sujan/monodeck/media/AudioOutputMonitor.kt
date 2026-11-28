package com.sujan.monodeck.media

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.sujan.monodeck.data.AudioDeviceState

class AudioOutputMonitor(
    context: Context,
    private val onStateChanged: (AudioDeviceState) -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var registered = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            emitCurrentState()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            emitCurrentState()
        }
    }

    fun start() {
        if (registered) return
        registered = true
        audioManager.registerAudioDeviceCallback(callback, mainHandler)
        emitCurrentState()
    }

    fun stop() {
        if (!registered) return
        registered = false
        runCatching { audioManager.unregisterAudioDeviceCallback(callback) }
    }

    fun currentState(): AudioDeviceState {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        for (device in outputs) {
            val label = externalDeviceLabel(device)
            if (label != null) {
                return AudioDeviceState(isExternalAudioConnected = true, deviceLabel = label)
            }
        }
        return AudioDeviceState(isExternalAudioConnected = false, deviceLabel = "AUDIO")
    }

    private fun emitCurrentState() {
        onStateChanged(currentState())
    }

    private fun externalDeviceLabel(device: AudioDeviceInfo): String? {
        return when (device.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "HEADPHONES"
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB AUDIO"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> {
                val name = device.productName?.toString()?.trim()
                if (!name.isNullOrBlank() && name.length <= 14) name.uppercase() else "BT AUDIO"
            }
            AudioDeviceInfo.TYPE_HEARING_AID -> "AUDIO OUT"
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                ) {
                    val name = device.productName?.toString()?.trim()
                    if (!name.isNullOrBlank() && name.length <= 14) name.uppercase() else "BLE AUDIO"
                } else {
                    null
                }
            }
        }
    }
}
