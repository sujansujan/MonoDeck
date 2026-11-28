package com.sujan.monodeck.ui

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings

/**
 * Lightweight invisible trampoline Activity launched directly from the widget's [◈ BT] badge
 * so tapping opens Android's native Media Output / Volume / Bluetooth output switcher
 * without hitting Android 14+ Background Activity Launch restrictions.
 */
class OutputSwitcherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val opened = tryStart(
            Intent("com.android.settings.panel.action.MEDIA_OUTPUT").apply {
                putExtra("com.android.settings.panel.extra.PACKAGE_NAME", packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        ) || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && tryStart(
            Intent(Settings.Panel.ACTION_VOLUME).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )) || tryStart(
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )

        if (!opened) {
            tryStart(
                Intent(Settings.ACTION_SOUND_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
        finish()
    }

    private fun tryStart(intent: Intent): Boolean {
        return runCatching {
            startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
