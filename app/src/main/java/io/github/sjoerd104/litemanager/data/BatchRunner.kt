package io.github.sjoerd104.litemanager.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import io.github.sjoerd104.litemanager.MainActivity
import io.github.sjoerd104.litemanager.R
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Shown while a batch runs: [done] of [total], working on [current]. */
data class BatchProgress(val title: String, val doing: String, val done: Int, val total: Int, val current: String)

/**
 * Runs one batch at a time (freeze 20 apps, back up 50 apps, …) in a process-wide scope, so it
 * keeps going when the screen changes or the app is in the background. A foreground service
 * with a progress notification keeps the process alive meanwhile.
 */
object BatchRunner {
    /** First output line of a successful item that needed no work (counted, not listed). */
    const val SKIPPED = "@@skipped"


    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _progress = MutableStateFlow<BatchProgress?>(null)
    val progress: StateFlow<BatchProgress?> = _progress.asStateFlow()

    /** One summary line per finished batch, shown as a snackbar wherever the user is. */
    private val _results = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val results: SharedFlow<String> = _results.asSharedFlow()

    val isRunning get() = _progress.value != null

    /**
     * Starts a batch unless one is already running (then returns false). [work] runs for each
     * item in turn; [after] runs once at the end (refresh lists and the like).
     */
    fun <T> start(
        context: Context,
        title: String,
        doing: String,
        items: List<T>,
        label: (T) -> String,
        work: suspend (T) -> CmdResult,
        after: suspend () -> Unit = {},
    ): Boolean {
        if (items.isEmpty() || isRunning) return false
        val app = context.applicationContext
        _progress.value = BatchProgress(title, doing, 0, items.size, label(items.first()))
        scope.launch {
            // Root apps may grant themselves the notification permission instead of asking.
            Root.exec("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
            runCatching { app.startForegroundService(Intent(app, BatchService::class.java)) }
                .onFailure { Log.w("LiteManager", "Progress notification not shown", it) }
            val failed = mutableListOf<String>()
            val notes = mutableListOf<String>()
            var skipped = 0
            items.forEachIndexed { i, item ->
                _progress.value = BatchProgress(title, doing, i, items.size, label(item))
                val r = runCatching { work(item) }.getOrElse { CmdResult(1, emptyList(), listOf(it.message ?: it.toString())) }
                if (!r.isSuccess) {
                    failed += if (items.size == 1) "${label(item)} (${r.message})" else label(item)
                    Log.w("LiteManager", "$title failed for ${label(item)}: ${r.message}")
                } else if (r.out.firstOrNull() == SKIPPED) {
                    skipped++
                } else {
                    // Results like "Restored GitHub (logins restored)": keep the part in brackets.
                    r.out.firstOrNull()?.substringAfter(" (", "")?.removeSuffix(")")?.takeIf { it.isNotBlank() }
                        ?.let { notes += "${label(item)}: $it" }
                }
            }
            _progress.value = BatchProgress(title, doing, items.size, items.size, "")
            runCatching { after() }
            _progress.value = null
            val ok = items.size - failed.size
            val done = ok - skipped
            val skippedNote = if (skipped > 0) ", $skipped unchanged" else ""
            val summary = if (failed.isEmpty()) "$title: done for $done app${if (done == 1) "" else "s"}$skippedNote"
            else "$title: $done done$skippedNote, failed for ${failed.joinToString()}"
            _results.tryEmit(if (notes.isEmpty()) summary else "$summary. ${notes.joinToString("; ")}")
        }
        return true
    }
}

/** Keeps LiteManager alive during a batch and shows its progress. Stops itself at the end. */
class BatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Batch progress", NotificationManager.IMPORTANCE_LOW))
        startForeground(ID, build(BatchRunner.progress.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        scope.launch {
            BatchRunner.progress.collect { p ->
                if (p == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    nm.notify(ID, build(p))
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun build(p: BatchProgress?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(p?.title ?: "LiteManager")
            .setContentText(p?.let { if (it.current.isEmpty()) "Finishing…" else "${it.doing} ${it.current} (${it.done + 1}/${it.total})" })
            .setProgress(p?.total ?: 0, p?.done ?: 0, p == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    private companion object {
        const val CHANNEL = "batch"
        const val ID = 4301
    }
}
