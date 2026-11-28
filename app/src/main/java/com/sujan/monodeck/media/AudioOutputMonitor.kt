package com.sujan.monodeck.media

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.sujan.monodeck.data.AudioDeviceState

class AudioOutputMonitor(
    private val context: Context,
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
            val isBt = isBluetoothDevice(device)
            val label = externalDeviceLabel(device)
            if (label != null) {
                val battery = if (isBt) readConnectedBluetoothBattery(device.productName?.toString()) else null
                return AudioDeviceState(
                    isExternalAudioConnected = true,
                    deviceLabel = label,
                    batteryLevel = battery
                )
            }
        }
        return AudioDeviceState(isExternalAudioConnected = false, deviceLabel = "AUDIO", batteryLevel = null)
    }

    private fun emitCurrentState() {
        onStateChanged(currentState())
    }

    private fun isBluetoothDevice(device: AudioDeviceInfo): Boolean {
        if (device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
            return true
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET || device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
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
                if (!name.isNullOrBlank() && name.length <= 12) name.uppercase() else "BT"
            }
            AudioDeviceInfo.TYPE_HEARING_AID -> "AUDIO OUT"
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                ) {
                    val name = device.productName?.toString()?.trim()
                    if (!name.isNullOrBlank() && name.length <= 12) name.uppercase() else "BT"
                } else {
                    null
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun readConnectedBluetoothBattery(preferredName: String?): Int? {
        if (!hasBluetoothConnectPermission(context)) return null
        return runCatching {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return null
            val adapter: BluetoothAdapter = btManager.adapter ?: return null
            if (!adapter.isEnabled) return null

            val bonded = adapter.bondedDevices.orEmpty()
            val connectedDevices = bonded.filter { isDeviceConnected(it) }
            val target = connectedDevices.firstOrNull { dev ->
                !preferredName.isNullOrBlank() && dev.name?.equals(preferredName, ignoreCase = true) == true
            } ?: connectedDevices.firstOrNull { getDeviceBatteryLevel(it) != null }
                ?: return null

            getDeviceBatteryLevel(target)
        }.getOrNull()
    }

    private fun isDeviceConnected(device: BluetoothDevice): Boolean {
        return runCatching {
            val method = device.javaClass.getMethod("isConnected")
            (method.invoke(device) as? Boolean) == true
        }.getOrDefault(false)
    }

    private fun getDeviceBatteryLevel(device: BluetoothDevice): Int? {
        return runCatching {
            val method = device.javaClass.getMethod("getBatteryLevel")
            val level = (method.invoke(device) as? Int) ?: -1
            if (level in 0..100) level else null
        }.getOrNull()
    }

    companion object {
        fun hasBluetoothConnectPermission(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        }
    }
}
