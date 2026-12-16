package io.github.sjoerd104.litemanager.wakelocks

/**
 * Turns a raw wakelock tag into a short title and a line of context, e.g.
 * `*job*r/com.whatsapp/.alarmservice.AlarmService` -> "AlarmService" / "Job • com.whatsapp".
 * Unknown shapes are shown as they are.
 */
object TagNames {
    data class Name(val title: String, val detail: String?)

    fun describe(tag: String): Name {
        val t = tag.trim()
        return when {
            t.startsWith("*job*") -> job(t.substringAfter('/', ""))
            t.startsWith("*sync*/") -> {
                val parts = t.removePrefix("*sync*/").split('/')
                Name("Sync", parts.joinToString(" • "))
            }
            t.startsWith("*gms_scheduler*/") -> component(t.removePrefix("*gms_scheduler*/"), "Play services task")
            t.startsWith("*gms_scheduler*:") -> Name("Play services scheduler", t.substringAfter(':'))
            // Held by Android's audio system (audioserver) and counted under the app whose sound
            // it is; the app's own wakelock block can't stop these.
            t == "AudioMix" || t == "AudioDirectOut" || t == "AudioOffload" || t == "AudioDup" ->
                Name("Audio playback", "Held by Android's audio system for this app")
            t == "AudioIn" -> Name("Audio recording", "Held by Android's audio system for this app")
            t.startsWith("NotificationManagerService:post:") ->
                Name("Notification posted", t.removePrefix("NotificationManagerService:post:"))
            t.startsWith("IntentOp:") -> component(t.removePrefix("IntentOp:"), "Intent operation")
            t.startsWith("GmsAlarm:") -> {
                val rest = t.removePrefix("GmsAlarm:")
                val cut = maxOf(rest.lastIndexOf(':'), rest.lastIndexOf('.'))
                if (cut in 1 until rest.lastIndex) Name(rest.substring(cut + 1), "Play services alarm • " + rest.substring(0, cut))
                else Name(rest, "Play services alarm")
            }
            // Framework tags such as *alarm*, *location*, *telephony-radio*.
            t.length > 2 && t.startsWith('*') && t.endsWith('*') && '/' !in t ->
                Name(t.trim('*').replace('-', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }, "System")
            else -> Name(t, null)
        }
    }

    private fun job(rest: String): Name {
        // WorkManager: #WorkerName#... or @SyncManager@...
        if (rest.startsWith('#')) {
            val name = rest.drop(1).substringBefore('#')
            val pkg = Regex("@([a-zA-Z0-9_.]+)/").find(rest)?.groupValues?.get(1)
            return Name(name.ifEmpty { rest }, listOfNotNull("Job", pkg).joinToString(" • "))
        }
        if (rest.startsWith("@SyncManager@")) {
            return Name("Sync", rest.removePrefix("@SyncManager@").replace('/', ' ').replace(" ", " • "))
        }
        return component(rest, "Job")
    }

    /** `pkg/.path.Class` or `pkg/pkg.path.Class` -> "Class" / "kind • pkg". */
    private fun component(c: String, kind: String): Name {
        val pkg = c.substringBefore('/', "")
        val cls = c.substringAfter('/', c)
        val simple = cls.substringAfterLast('.').ifEmpty { cls }
        return Name(simple, listOf(kind, pkg).filter { it.isNotEmpty() }.joinToString(" • "))
    }

    /**
     * Kernel wakelock name with a hint of what it belongs to, from common Qualcomm / Android
     * names. Unknown names get no hint rather than a guess.
     */
    fun describeKernel(name: String): Name {
        val n = name.lowercase()
        val hint = when {
            "bluetooth" in n || "qup_uart" in n || n == "bt_host_wake" || "hs_uart" in n -> "Bluetooth"
            n.startsWith("wlan") || "cnss" in n || n == "qcom_rx_wakelock" || n.startsWith("wifi") || "pmo_wow" in n -> "Wi-Fi"
            n.startsWith("ipa") || "rmnet" in n || "qrtr" in n || "smp2p" in n || "modem" in n || "mpss" in n -> "Modem / mobile network"
            "gnss" in n || "gps" in n || "location" in n -> "GPS / location"
            "alarm" in n || n.startsWith("alarmtimer") -> "Alarms"
            "audio" in n -> "Audio"
            "prox" in n || "pocket" in n || "pedometer" in n || "shaking" in n || "sensor" in n || "lux" in n || "ssc" in n -> "Sensors"
            "ssusb" in n || "usb" in n -> "USB"
            "fingerprint" in n || "goodix" in n || n.startsWith("fp_") -> "Fingerprint"
            "netlink" in n -> "Network events"
            n.startsWith("powermanagerservice.") -> "Android"
            else -> null
        }
        return Name(name, hint)
    }

    /** "*walarm*:com.whatsapp.action.HOURLY_CRON" → "HOURLY_CRON" / "Alarm • com.whatsapp.action". */
    fun describeAlarm(tag: String): Name {
        val t = tag.removePrefix("*walarm*:").removePrefix("*alarm*:")
        when {
            t.startsWith("*job.deadline") -> return Name("Job deadline", "Android's job scheduler: a job that had to run now")
            t.startsWith("*job.delay") -> return Name("Job delay", "Android's job scheduler: a job that was waiting")
            t.startsWith("*job") -> return Name("Job scheduler", "Android's job scheduler")
            t == "DeviceIdleController.deep" -> return Name("Doze (deep)", "Android's battery saver checking in while the phone sleeps")
            t == "DeviceIdleController.light" -> return Name("Doze (light)", "Android's battery saver checking in while the phone sleeps")
        }
        // Component names (pkg/.Class) and intent actions both end in the interesting part.
        val body = t.substringAfter('/', t)
        val parts = body.split('.').filter { it.isNotEmpty() }
        if (parts.size < 2) return Name(t, "Alarm")
        // A short lowercase last part ("action", "step") says little on its own: keep the part before it.
        val short = parts.last().let { it.length <= 6 && it == it.lowercase() }
        val take = if (short && parts.size >= 3) 2 else 1
        val title = parts.takeLast(take).joinToString(".")
        val rest = t.substring(0, t.length - title.length).trimEnd('.', '/')
        return Name(title, if (rest.isEmpty()) "Alarm" else "Alarm • $rest")
    }
}
