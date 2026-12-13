package io.github.sjoerd104.litemanager

import android.app.Application
import io.github.sjoerd104.litemanager.root.Root
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LiteManagerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Root.init()
        CrashLog.install(this)
    }
}

/**
 * Keeps the last crash (time, version, stack trace) in the app's own folder, so it can be
 * shared from Settings without logcat (which logging-off mods may silence).
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun file(app: Application) = File(app.filesDir, FILE)

    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
                file(app).writeText(
                    "LiteManager ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), ${app.packageName}\n" +
                        "$time, thread ${thread.name}\n\n" + error.stackTraceToString(),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
