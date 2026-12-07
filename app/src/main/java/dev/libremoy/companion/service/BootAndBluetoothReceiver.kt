package dev.libremoy.companion.service

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.libremoy.companion.data.prefs.AppPreferences
import javax.inject.Inject

@AndroidEntryPoint
class BootAndBluetoothReceiver : BroadcastReceiver() {

    @Inject lateinit var prefs: AppPreferences

    override fun onReceive(context: Context, intent: Intent) {
        if (!prefs.autoReconnect || prefs.pairedMac.isNullOrBlank()) return
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> BleForegroundService.start(context)
            BluetoothAdapter.ACTION_STATE_CHANGED -> {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_ON) {
                    BleForegroundService.start(context)
                }
            }
        }
    }
}
