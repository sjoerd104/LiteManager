package io.github.sjoerd104.litemanager.root

/** One app op and its current mode, as printed by `cmd appops get`. */
data class AppOp(
    val name: String,
    /** allow, ignore, deny, default, foreground, ... */
    val mode: String,
    /** Extra info after the mode, e.g. "time=+42m ago; duration=+3s". */
    val detail: String = "",
)

object AppOps {

    val MODES = listOf("allow", "ignore", "deny", "default")

    /** Modes to choose from for [op]. No "deny" for WAKE_LOCK: apps crash on it; "ignore" blocks it just as well. */
    fun modesFor(op: String): List<String> = if (op == "WAKE_LOCK") MODES - "deny" else MODES

    /**
     * Ops worth showing even when the app never touched them
     * (they then don't appear in `cmd appops get`).
     */
    val COMMON = listOf(
        "RUN_IN_BACKGROUND",
        "RUN_ANY_IN_BACKGROUND",
        "WAKE_LOCK",
        "SYSTEM_ALERT_WINDOW",
        "REQUEST_INSTALL_PACKAGES",
        "SCHEDULE_EXACT_ALARM",
        "GET_USAGE_STATS",
        "WRITE_SETTINGS",
        "MANAGE_EXTERNAL_STORAGE",
    )

    private val LINE = Regex("""^(?:Uid mode:\s*)?([A-Z][A-Z0-9_]+):\s*([a-z_]+)(?:;\s*(.*))?$""")

    /**
     * Parses `cmd appops get <pkg>`. Uid-level and package-level ops are merged;
     * when an op appears twice, the first (uid-level) entry wins because it overrides.
     * "No operations." gives an empty list.
     */
    fun parse(lines: List<String>): List<AppOp> {
        val result = LinkedHashMap<String, AppOp>()
        for (raw in lines) {
            val m = LINE.find(raw.trim()) ?: continue
            val (name, mode, detail) = m.destructured
            result.putIfAbsent(name, AppOp(name, mode, detail.trim()))
        }
        return result.values.toList()
    }

    /** Parsed ops plus [COMMON] ones that are missing (shown as "default"), sorted by name. */
    fun withCommon(ops: List<AppOp>): List<AppOp> {
        val names = ops.map { it.name }.toSet()
        return (ops + COMMON.filterNot { it in names }.map { AppOp(it, "default") })
            .sortedBy { it.name }
    }

    suspend fun get(pkg: String, user: Int = 0): List<AppOp> =
        parse(Root.exec("cmd appops get --user $user ${Root.checkPackage(pkg)}").out)

    /**
     * Sets the op on package level and uid level. The uid mode overrides the
     * package mode, so setting both makes the change actually take effect.
     */
    suspend fun set(pkg: String, op: String, mode: String, user: Int = 0): CmdResult {
        val p = Root.checkPackage(pkg)
        require(op.matches(Regex("^[A-Z][A-Z0-9_]+$"))) { "Invalid op: $op" }
        require(mode in modesFor(op)) { "Invalid mode: $mode" }
        return Root.exec(
            "cmd appops set --user $user $p $op $mode && cmd appops set --user $user --uid $p $op $mode",
        )
    }
}
