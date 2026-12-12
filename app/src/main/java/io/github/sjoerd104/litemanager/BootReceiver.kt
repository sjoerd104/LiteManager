package io.github.sjoerd104.litemanager

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.sjoerd104.litemanager.data.SettingsStore
import io.github.sjoerd104.litemanager.root.BackgroundControl
import io.github.sjoerd104.litemanager.root.Root
import io.github.sjoerd104.litemanager.wakelocks.WakelockTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Sets saved background blocks again after a reboot. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // Give the system's own battery manager time to finish its boot setup first.
                delay(15_000)
                if (SettingsStore(appContext).current().trackWakelocks) WakelockTracker.schedule(appContext)
                if (Root.request()) {
                    BackgroundControl.reapplyAll(appContext)
                } else {
                    Log.w(TAG, "No root at boot, saved blocks not applied")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Re-applying blocks failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "LiteManager"
    }
}
