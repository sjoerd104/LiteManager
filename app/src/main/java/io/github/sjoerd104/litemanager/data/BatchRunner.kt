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
import android.os.PowerManager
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

/**
 * Shown while a batch runs: [done] of [total], working on [current]. [keepAwake]: the screen
 * stays on while LiteManager is open (long system jobs like optimising all apps).
 */
data class BatchProgress(
    val title: String,
    val doing: String,
    val done: Int,
    val total: Int,
    val current: String,
    val startedAt: Long = System.currentTimeMillis(),
    val keepAwake: Boolean = false,
)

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

    /** Tasks that ran at least this long get a "done" notification. */
    private const val LONG_TASK_MS = 30_000L
    private const val DONE_CHANNEL = "done"
    private const val DONE_ID = 4302

    private fun notifyDone(app: Context, title: String, message: String, tookMs: Long) {
        runCatching {
            val nm = app.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(DONE_CHANNEL, "Finished tasks", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(
                app, 1, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val min = tookMs / 60_000
            val sec = (tookMs / 1000) % 60
            val took = if (min > 0) "$min min $sec s" else "$sec s"
            val text = "$message (took $took)"
            nm.notify(
                DONE_ID,
                Notification.Builder(app, DONE_CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("$title finished")
                    .setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .build(),
            )
        }.onFailure { Log.w("LiteManager", "Done notification not shown", it) }
    }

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
        keepAwake: Boolean = false,
    ): Boolean {
        if (items.isEmpty() || isRunning) return false
        val app = context.applicationContext
        val started = System.currentTimeMillis()
        _progress.value = BatchProgress(title, doing, 0, items.size, label(items.first()), started, keepAwake)
        scope.launch {
            // Keeps the CPU running with the screen off, so a long job doesn't pause when the
            // phone goes to sleep (the screen itself may turn off).
            val wakeLock = if (keepAwake) {
                app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LiteManager:$title")
                    .apply { setReferenceCounted(false); acquire(3 * 60 * 60 * 1000L) }
            } else {
                null
            }
            // Root apps may grant themselves the notification permission instead of asking.
            Root.exec("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
            runCatching { app.startForegroundService(Intent(app, BatchService::class.java)) }
                .onFailure { Log.w("LiteManager", "Progress notification not shown", it) }
            val failed = mutableListOf<String>()
            val notes = mutableListOf<String>()
            var skipped = 0
            items.forEachIndexed { i, item ->
                _progress.value = BatchProgress(title, doing, i, items.size, label(item), started, keepAwake)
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
            _progress.value = BatchProgress(title, doing, items.size, items.size, "", started, keepAwake)
            runCatching { after() }
            _progress.value = null
            runCatching { wakeLock?.release() }
            val ok = items.size - failed.size
            val done = ok - skipped
            val skippedNote = if (skipped > 0) ", $skipped unchanged" else ""
            val summary = if (failed.isEmpty()) "$title: done for $done app${if (done == 1) "" else "s"}$skippedNote"
            else "$title: $done done$skippedNote, failed for ${failed.joinToString()}"
            val message = if (notes.isEmpty()) summary else "$summary. ${notes.joinToString("; ")}"
            _results.tryEmit(message)
            // Long tasks also say they're done in a notification, for when you've walked away.
            val took = System.currentTimeMillis() - started
            if (took >= LONG_TASK_MS) notifyDone(app, title, message, took)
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
            .setContentText(
                p?.let {
                    when {
                        it.current.isEmpty() -> "Finishing…"
                        it.total == 1 -> "${it.doing} ${it.current}"
                        else -> "${it.doing} ${it.current} (${it.done + 1}/${it.total})"
                    }
                },
            )
            // One long item has no steps to show: a moving bar and the time it's been running.
            .setProgress(p?.total ?: 0, p?.done ?: 0, p == null || p.total == 1)
            .setWhen(p?.startedAt ?: System.currentTimeMillis())
            .setShowWhen(true)
            .setUsesChronometer(p != null && p.total == 1)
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
