package io.github.sjoerd104.litemanager.root

import android.content.Context

/** What Android currently allows an app to do in the background. */
data class BackgroundState(
    /** RUN_ANY_IN_BACKGROUND mode (allow/ignore/default/...). */
    val runAnyInBackground: String,
    val runInBackground: String,
    val wakeLock: String,
    /** Standby bucket number: 5 exempted, 10 active, 20 working set, 30 frequent, 40 rare, 45 restricted, 50 never. */
    val bucket: Int?,
    /** Output of `am get-bg-restriction-level`, e.g. adaptive_bucket or background_restricted. */
    val restrictionLevel: String,
    /** On the user Doze whitelist ("unrestricted battery"). */
    val dozeWhitelisted: Boolean,
    /** Background data blocked via netpolicy. */
    val backgroundDataBlocked: Boolean,
) {
    /** True when every part of "Block background" is in place. */
    val isBlocked: Boolean
        get() = runAnyInBackground == "ignore" &&
            runInBackground == "ignore" &&
            wakeLock == "ignore" &&
            bucket == BUCKET_RESTRICTED &&
            !dozeWhitelisted

    /** True when at least one part is in place (shown as "partly blocked"). */
    val isPartlyBlocked: Boolean
        get() = !isBlocked && (
            runAnyInBackground == "ignore" || runInBackground == "ignore" ||
                wakeLock == "ignore" || bucket == BUCKET_RESTRICTED
            )

    val bucketName: String
        get() = when (bucket) {
            5 -> "Exempted"
            10 -> "Active"
            20 -> "Working set"
            30 -> "Frequent"
            40 -> "Rare"
            45 -> "Restricted"
            50 -> "Never"
            null -> "Unknown"
            else -> bucket.toString()
        }

    companion object {
        const val BUCKET_RESTRICTED = 45
    }
}

/**
 * "Block background": stop an app from running, waking the phone or
 * syncing while it's not on screen. Uses only stock Android switches:
 *
 * - app ops RUN_ANY_IN_BACKGROUND, RUN_IN_BACKGROUND and WAKE_LOCK → ignore
 * - background restriction level → background_restricted
 *   (the "Restricted" option in Android's battery settings)
 * - standby bucket → restricted
 * - removed from the user Doze whitelist
 *
 * Background data is a separate switch, because blocking it also stops
 * push messages for chat apps.
 */
object BackgroundControl {

    private const val PREFS = "background_control"
    private const val KEY_WAS_WHITELISTED = "was_whitelisted"

    suspend fun state(pkg: String, uid: Int): BackgroundState {
        val p = Root.checkPackage(pkg)
        val ops = AppOps.parse(Root.exec("cmd appops get --user 0 $p").out).associateBy { it.name }
        val bucket = Root.exec("am get-standby-bucket --user 0 $p").out.firstOrNull()?.trim()?.toIntOrNull()
        val level = Root.exec("am get-bg-restriction-level --user 0 $p").out.firstOrNull()?.trim().orEmpty()
        val whitelist = Root.exec("dumpsys deviceidle whitelist").out
        val blacklist = Root.exec("cmd netpolicy list restrict-background-blacklist").out
        return BackgroundState(
            runAnyInBackground = ops["RUN_ANY_IN_BACKGROUND"]?.mode ?: "default",
            runInBackground = ops["RUN_IN_BACKGROUND"]?.mode ?: "default",
            wakeLock = ops["WAKE_LOCK"]?.mode ?: "default",
            bucket = bucket,
            restrictionLevel = level,
            dozeWhitelisted = isUserWhitelisted(whitelist, p),
            backgroundDataBlocked = uid in parseUids(blacklist),
        )
    }

    suspend fun block(context: Context, pkg: String, current: BackgroundState): CmdResult {
        val p = Root.checkPackage(pkg)
        if (current.dozeWhitelisted) remember(context, p, true)
        return runAll(
            "cmd appops set --user 0 $p RUN_ANY_IN_BACKGROUND ignore",
            "cmd appops set --user 0 $p RUN_IN_BACKGROUND ignore",
            "cmd appops set --user 0 $p WAKE_LOCK ignore",
            "cmd appops set --user 0 --uid $p WAKE_LOCK ignore",
            "am set-bg-restriction-level --user 0 $p background_restricted",
            "am set-standby-bucket --user 0 $p restricted",
            if (current.dozeWhitelisted) "dumpsys deviceidle whitelist -$p" else null,
            // Push the app out of the background state right away.
            "am make-uid-idle --user 0 $p",
        )
    }

    suspend fun unblock(context: Context, pkg: String): CmdResult {
        val p = Root.checkPackage(pkg)
        val wasWhitelisted = remembered(context, p)
        val result = runAll(
            "am set-bg-restriction-level --user 0 $p adaptive_bucket",
            "cmd appops set --user 0 $p RUN_ANY_IN_BACKGROUND default",
            "cmd appops set --user 0 $p RUN_IN_BACKGROUND default",
            "cmd appops set --user 0 $p WAKE_LOCK default",
            "cmd appops set --user 0 --uid $p WAKE_LOCK default",
            "am set-standby-bucket --user 0 $p active",
            if (wasWhitelisted) "dumpsys deviceidle whitelist +$p" else null,
        )
        if (result.isSuccess) remember(context, p, false)
        return result
    }

    suspend fun setBackgroundData(uid: Int, blocked: Boolean): CmdResult {
        val verb = if (blocked) "add" else "remove"
        return Root.exec("cmd netpolicy $verb restrict-background-blacklist $uid")
    }

    /** Runs every command, keeps going on errors, and reports the first failure. */
    private suspend fun runAll(vararg commands: String?): CmdResult {
        val failures = ArrayList<String>()
        for (cmd in commands.filterNotNull()) {
            val r = Root.exec(cmd)
            if (!r.isSuccess) failures += "${cmd.substringBefore(" --user")}: ${r.message}"
        }
        return if (failures.isEmpty()) {
            CmdResult(0, emptyList(), emptyList())
        } else {
            CmdResult(1, emptyList(), failures)
        }
    }

    // ---- remember whether we took an app off the Doze whitelist, to put it back on undo ----

    private fun remember(context: Context, pkg: String, wasWhitelisted: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = prefs.getStringSet(KEY_WAS_WHITELISTED, emptySet()).orEmpty().toMutableSet()
        if (wasWhitelisted) set += pkg else set -= pkg
        prefs.edit().putStringSet(KEY_WAS_WHITELISTED, set).apply()
    }

    private fun remembered(context: Context, pkg: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_WAS_WHITELISTED, emptySet()).orEmpty().contains(pkg)

    // ---- parsers (pure, unit tested) ----

    /** `dumpsys deviceidle whitelist` prints lines like `user,com.whatsapp,10415`. */
    fun isUserWhitelisted(lines: List<String>, pkg: String): Boolean =
        lines.any { line ->
            val parts = line.trim().split(',')
            parts.size >= 2 && parts[0] == "user" && parts[1] == pkg
        }

    /** Every number in the output of `cmd netpolicy list ...`. */
    fun parseUids(lines: List<String>): Set<Int> =
        lines.flatMap { line -> Regex("""\b\d{4,}\b""").findAll(line).map { it.value.toInt() }.toList() }.toSet()
}
