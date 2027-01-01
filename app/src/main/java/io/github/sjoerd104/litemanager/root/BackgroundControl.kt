package io.github.sjoerd104.litemanager.root

import android.content.Context
import android.content.pm.PackageManager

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
    /** ColorOS's own battery option for the app ("Allowed", "Smart", "Restricted"), null when not ColorOS. */
    val colorOsMode: String? = null,
    /** Our "block wake-ups from other apps" rule file exists (it covers every user). */
    val wakeupsBlocked: Boolean = false,
) {
    /**
     * True when "Block background" is in place. The standby bucket isn't part of the test:
     * Android moves an app to "active" every time it's opened (and lets it sink again later),
     * so a blocked app that was just used would otherwise look unblocked.
     */
    val isBlocked: Boolean
        get() = runAnyInBackground == "ignore" &&
            runInBackground == "ignore" &&
            wakeLock == "ignore" &&
            !dozeWhitelisted

    /**
     * True when some of our app ops are set but not all (shown as "partly blocked").
     * The bucket alone doesn't count: ColorOS puts apps it restricts in the
     * restricted bucket by itself.
     */
    val isPartlyBlocked: Boolean
        get() = !isBlocked && (
            runAnyInBackground == "ignore" || runInBackground == "ignore" || wakeLock == "ignore"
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
 *
 * Everything is done in the main user and in every ColorOS app clone of the app
 * (clones are separate Android users with their own uid and settings).
 *
 * Both choices are saved and set again after every boot ([reapplyAll]),
 * because the phone can reset some of them (background data did on ColorOS).
 */
object BackgroundControl {

    private const val PREFS = "background_control"
    private const val KEY_WAS_WHITELISTED = "was_whitelisted"
    private const val KEY_BLOCKED = "blocked"
    private const val KEY_DATA_BLOCKED = "data_blocked"
    private const val KEY_WAKEUPS_BLOCKED = "wakeups_blocked"

    /**
     * ColorOS's own per-app battery choice: `<allow>pkg</allow>` = Allow background activity,
     * `<prohibit>pkg</prohibit>` = Restrict, in neither list = Smart. Read only for now.
     */
    const val COLOROS_BATTERY_FILE = "/data/oplus/os/battery/allow_prohibit_app.xml"

    /**
     * State of [pkg] in each of [userIds] (user 0 plus clone users).
     * [uid] is the app's uid in user 0; the uid in other users is derived from it.
     */
    suspend fun states(pkg: String, uid: Int, userIds: List<Int>): Map<Int, BackgroundState> {
        val p = Root.checkPackage(pkg)
        val colorOsRom = Rom.detect().isColorOS
        // All reads run at the same time in one root call (each is a separate `cmd`/`dumpsys`
        // process), so opening an app's page waits for the slowest read, not for all of them.
        val dir = "/data/local/tmp/lm_bg_${System.nanoTime()}"
        val jobs = buildList {
            add("( dumpsys deviceidle whitelist > $dir/whitelist ) &")
            add("( cmd netpolicy list restrict-background-blacklist > $dir/blacklist ) &")
            add("( [ -f ${IfwRules.wakeupsFileFor(p)} ] && echo yes > $dir/wakeups ) &")
            // Only on ColorOS / OxygenOS; other skins have no such option (null hides the row).
            if (colorOsRom) add("( cat $COLOROS_BATTERY_FILE > $dir/coloros 2>/dev/null || rm -f $dir/coloros ) &")
            userIds.forEach { u ->
                add("( cmd appops get --user $u $p > $dir/ops_$u ) &")
                add("( am get-standby-bucket --user $u $p > $dir/bucket_$u ) &")
                add("( am get-bg-restriction-level --user $u $p > $dir/level_$u ) &")
            }
        }
        val script = "mkdir -p $dir; " + jobs.joinToString(" ") +
            " wait; for f in $dir/*; do [ -e \"${'$'}f\" ] || continue; echo \"$SECTION${'$'}{f##*/}\"; cat \"${'$'}f\"; echo; done; rm -rf $dir"
        val parts = splitSections(Root.exec(script).out)
        fun part(name: String) = parts[name].orEmpty()
        val whitelisted = isUserWhitelisted(part("whitelist"), p)
        val blacklist = parseUids(part("blacklist"))
        val colorOs = parts["coloros"]?.let { parseColorOsMode(it.joinToString("\n"), p) }
        val wakeups = "wakeups" in parts
        return userIds.associateWith { user ->
            val ops = AppOps.parse(part("ops_$user")).associateBy { it.name }
            val bucket = part("bucket_$user").firstOrNull()?.trim()?.toIntOrNull()
            val level = part("level_$user").firstOrNull()?.trim().orEmpty()
            BackgroundState(
                runAnyInBackground = ops["RUN_ANY_IN_BACKGROUND"]?.mode ?: "default",
                runInBackground = ops["RUN_IN_BACKGROUND"]?.mode ?: "default",
                wakeLock = ops["WAKE_LOCK"]?.mode ?: "default",
                bucket = bucket,
                restrictionLevel = level,
                // The Doze whitelist is per app, not per user.
                dozeWhitelisted = whitelisted,
                backgroundDataBlocked = Users.uidFor(user, uid) in blacklist,
                colorOsMode = colorOs,
                wakeupsBlocked = wakeups,
            )
        }
    }

    private const val SECTION = "@@LM:"

    /** Output of the parallel read: "@@LM:name" lines, each followed by that file's lines. */
    fun splitSections(lines: List<String>): Map<String, List<String>> {
        val out = LinkedHashMap<String, MutableList<String>>()
        var current: MutableList<String>? = null
        for (l in lines) {
            if (l.startsWith(SECTION)) {
                current = out.getOrPut(l.removePrefix(SECTION).trim()) { ArrayList() }
            } else {
                current?.add(l)
            }
        }
        return out
    }

    /**
     * True when [pkg]'s block is really on ([blocked]) or fully off, in every one of [userIds].
     * Asked when one of the commands failed: a small one (like the standby bucket) can fail while
     * the block itself is fine, and only what's really there may be saved as the choice.
     */
    private suspend fun isReally(blocked: Boolean, pkg: String, userIds: Collection<Int>): Boolean =
        states(pkg, 0, userIds.toList()).values.all {
            // Nothing read at all looks like "off", so that needs a sign that reading worked.
            val wasRead = it.bucket != null || it.restrictionLevel.isNotEmpty()
            if (blocked) it.isBlocked else wasRead && !it.isBlocked && !it.isPartlyBlocked
        }

    /** Blocks [pkg] in every user in [current] (keys are user ids). Saved only when it worked. */
    suspend fun block(context: Context, pkg: String, current: Map<Int, BackgroundState>): CmdResult {
        val p = Root.checkPackage(pkg)
        val whitelisted = current.values.any { it.dozeWhitelisted }
        if (whitelisted) editSet(context, KEY_WAS_WHITELISTED, p, true)
        val commands = current.keys.flatMap { u ->
            listOf(
                "cmd appops set --user $u $p RUN_ANY_IN_BACKGROUND ignore",
                "cmd appops set --user $u $p RUN_IN_BACKGROUND ignore",
                "cmd appops set --user $u $p WAKE_LOCK ignore",
                "cmd appops set --user $u --uid $p WAKE_LOCK ignore",
                "am set-bg-restriction-level --user $u $p background_restricted",
                "am set-standby-bucket --user $u $p restricted",
            )
        } + listOfNotNull(if (whitelisted) "dumpsys deviceidle whitelist -$p" else null) +
            // Push the app out of the background state right away.
            current.keys.map { u -> "am make-uid-idle --user $u $p" }
        val result = runAll(commands)
        if (result.isSuccess || isReally(true, p, current.keys)) editSet(context, KEY_BLOCKED, p, true)
        return result
    }

    suspend fun unblock(context: Context, pkg: String, userIds: List<Int>): CmdResult {
        val p = Root.checkPackage(pkg)
        val wasWhitelisted = p in getSet(context, KEY_WAS_WHITELISTED)
        val commands = userIds.flatMap { u ->
            listOf(
                "am set-bg-restriction-level --user $u $p adaptive_bucket",
                "cmd appops set --user $u $p RUN_ANY_IN_BACKGROUND default",
                "cmd appops set --user $u $p RUN_IN_BACKGROUND default",
                "cmd appops set --user $u $p WAKE_LOCK default",
                "cmd appops set --user $u --uid $p WAKE_LOCK default",
                "am set-standby-bucket --user $u $p active",
            )
        } + listOfNotNull(if (wasWhitelisted) "dumpsys deviceidle whitelist +$p" else null)
        val result = runAll(commands)
        if (result.isSuccess) editSet(context, KEY_WAS_WHITELISTED, p, false)
        if (result.isSuccess || isReally(false, p, userIds)) editSet(context, KEY_BLOCKED, p, false)
        return result
    }

    suspend fun setBackgroundData(context: Context, pkg: String, uid: Int, userIds: List<Int>, blocked: Boolean): CmdResult {
        val p = Root.checkPackage(pkg)
        val uids = userIds.map { Users.uidFor(it, uid) }
        val verb = if (blocked) "add" else "remove"
        var result = runAll(uids.map { "cmd netpolicy $verb restrict-background-blacklist $it" })
        if (!result.isSuccess) {
            // "remove" also fails for a copy that wasn't on the list: what counts is the list itself.
            val list = Root.exec("cmd netpolicy list restrict-background-blacklist")
            val now = parseUids(list.out)
            if (list.isSuccess && list.out.any { it.isNotBlank() } && uids.all { (it in now) == blocked }) {
                result = CmdResult(0, emptyList(), emptyList())
            }
        }
        if (result.isSuccess) editSet(context, KEY_DATA_BLOCKED, p, blocked)
        return result
    }

    /**
     * "Block wake-ups from other apps": an Intent Firewall rule so other apps can't start or
     * bind the app's exported services or send to its exported receivers. Android itself and
     * apps with the same signature still can (jobs, alarms, widgets, the app's own clones).
     * Broadcasts are only caught when sent to the receiver by name (see [IfwRules.buildWakeups]).
     */
    suspend fun setWakeupsBlocked(context: Context, pkg: String, blocked: Boolean): CmdResult {
        val p = Root.checkPackage(pkg)
        val file = IfwRules.wakeupsFileFor(p)
        // The choice is saved only when the rule file is really written or gone.
        suspend fun write(xml: String?): CmdResult = Components.writeIfwFile(file, xml).also {
            if (it.isSuccess) editSet(context, KEY_WAKEUPS_BLOCKED, p, blocked)
        }
        if (!blocked) return write(null)
        val (services, receivers) = Components.exportedEntryPoints(context, p)
            ?: return CmdResult(1, emptyList(), listOf("App not found"))
        if (services.isEmpty() && receivers.isEmpty()) {
            // Nothing other apps can reach: nothing to block, but keep the choice for updates.
            val r = write(null)
            return if (!r.isSuccess) r else CmdResult(0, listOf("This app has no services or receivers other apps can reach"), emptyList())
        }
        return write(IfwRules.buildWakeups(p, services, receivers))
    }

    /**
     * Sets every saved block again, in the main user and in every clone of the app.
     * Called after boot. Apps that were uninstalled in the meantime are dropped from the lists.
     */
    suspend fun reapplyAll(context: Context) {
        val pm = context.packageManager
        fun uidOf(pkg: String): Int? = runCatching { pm.getPackageUid(pkg, PackageManager.PackageInfoFlags.of(0)) }.getOrNull()

        for (pkg in getSet(context, KEY_BLOCKED)) {
            val uid = uidOf(pkg)
            if (uid == null) {
                editSet(context, KEY_BLOCKED, pkg, false)
                continue
            }
            // Always set again, so the restricted standby bucket comes back too (opening the app
            // lifts it, and isBlocked doesn't look at it).
            block(context, pkg, states(pkg, uid, Users.usersWith(pkg)))
        }
        for (pkg in getSet(context, KEY_DATA_BLOCKED)) {
            val uid = uidOf(pkg)
            if (uid == null) {
                editSet(context, KEY_DATA_BLOCKED, pkg, false)
                continue
            }
            setBackgroundData(context, pkg, uid, Users.usersWith(pkg), true)
        }
        // Rewritten rather than kept as-is, so components added by an app update are covered.
        for (pkg in getSet(context, KEY_WAKEUPS_BLOCKED)) {
            if (uidOf(pkg) == null) {
                editSet(context, KEY_WAKEUPS_BLOCKED, pkg, false)
                Components.writeIfwFile(IfwRules.wakeupsFileFor(pkg), null)
                continue
            }
            setWakeupsBlocked(context, pkg, true)
        }
    }

    /** Runs every command, keeps going on errors, and reports the first failure. */
    private suspend fun runAll(commands: List<String>): CmdResult {
        val failures = ArrayList<String>()
        for (cmd in commands) {
            val r = Root.exec(cmd)
            if (!r.isSuccess) failures += "$cmd: ${r.message}"
        }
        return if (failures.isEmpty()) {
            CmdResult(0, emptyList(), emptyList())
        } else {
            CmdResult(1, emptyList(), failures)
        }
    }

    /**
     * Adds apps that are blocked right now but missing from the saved lists, so they're set
     * again after reboots. Covers a fresh LiteManager install (new app ID, reinstall) that
     * couldn't copy the old lists. "Block background" is recognised by LiteManager's own pair
     * of settings (run in background + wakelocks both "ignore"), wake-up blocks by their files,
     * background data by Android's block list. Returns how many apps were added.
     */
    suspend fun adoptCurrentState(context: Context): Int {
        fun pkgs(lines: List<String>) = lines.map { it.trim().removePrefix("package:") }
            .filter { runCatching { Root.checkPackage(it) }.isSuccess && it.contains('.') }.toSet()
        val self = context.packageName
        val bg = pkgs(Root.exec("cmd appops query-op --user 0 RUN_ANY_IN_BACKGROUND ignore").out) intersect
            pkgs(Root.exec("cmd appops query-op --user 0 WAKE_LOCK ignore").out)
        val wake = parseWakeupFiles(Root.exec("ls /data/system/ifw/").out)
        val data = parseUids(Root.exec("cmd netpolicy list restrict-background-blacklist").out)
            .filter { it % 100_000 >= 10_000 }
            .flatMap { context.packageManager.getPackagesForUid(it % 100_000)?.toList().orEmpty() }.toSet()
        var added = 0
        for ((key, found) in listOf(KEY_BLOCKED to bg, KEY_WAKEUPS_BLOCKED to wake, KEY_DATA_BLOCKED to data)) {
            val have = getSet(context, key)
            for (p in found - have - self) {
                editSet(context, key, p, true)
                added++
            }
        }
        return added
    }

    /** Package names from LiteManager's wake-up rule files in /data/system/ifw. */
    fun parseWakeupFiles(names: List<String>): Set<String> =
        names.mapNotNull { Regex("""^litemanager_wakeups_(.+)\.xml$""").find(it.trim())?.groupValues?.get(1) }.toSet()

    /** Packages the user turned "Block background" on for. */
    fun blockedPackages(context: Context): Set<String> = getSet(context, KEY_BLOCKED)
    fun dataBlockedPackages(context: Context): Set<String> = getSet(context, KEY_DATA_BLOCKED)
    fun wakeupsBlockedPackages(context: Context): Set<String> = getSet(context, KEY_WAKEUPS_BLOCKED)

    // ---- saved choices (package name sets in SharedPreferences) ----

    private fun getSet(context: Context, key: String): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(key, emptySet()).orEmpty().toSet()

    private fun editSet(context: Context, key: String, pkg: String, present: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = prefs.getStringSet(key, emptySet()).orEmpty().toMutableSet()
        if (present) set += pkg else set -= pkg
        prefs.edit().putStringSet(key, set).apply()
    }

    // ---- parsers (pure, unit tested) ----

    /** `dumpsys deviceidle whitelist` prints lines like `user,com.whatsapp,10415`. */
    fun isUserWhitelisted(lines: List<String>, pkg: String): Boolean =
        lines.any { line ->
            val parts = line.trim().split(',')
            parts.size >= 2 && parts[0] == "user" && parts[1] == pkg
        }

    /** Mode of [pkg] in the ColorOS allow/prohibit file (see [COLOROS_BATTERY_FILE]). */
    fun parseColorOsMode(xml: String, pkg: String): String = when {
        "<prohibit>$pkg</prohibit>" in xml -> "Restricted"
        "<allow>$pkg</allow>" in xml -> "Allowed"
        else -> "Smart"
    }

    /** Every number in the output of `cmd netpolicy list ...`. */
    fun parseUids(lines: List<String>): Set<Int> =
        lines.flatMap { line -> Regex("""\b\d{4,}\b""").findAll(line).map { it.value.toInt() }.toList() }.toSet()
}
