package io.github.sjoerd104.litemanager.root

/** One Android user, as printed by `pm list users`. */
data class AndroidUser(val id: Int, val name: String, val running: Boolean) {

    /** ColorOS "App cloner" creates one user called MultiApp per clone (997, 998, 999). */
    val isClone: Boolean get() = name == "MultiApp"

    /** Short name for chips and badges. */
    val label: String
        get() = when {
            id == MAIN -> "Main"
            isClone -> "Clone $id"
            else -> "$name ($id)"
        }

    companion object {
        const val MAIN = 0
    }
}

/** Where an app is installed besides the main user, and whether it's frozen there. */
data class UserInstall(val userId: Int, val enabled: Boolean)

/**
 * Multi-user support. ColorOS app clones are full Android users, each with
 * its own copy of the app (own uid, data, app ops, standby bucket, jobs).
 * A block that only targets user 0 leaves the clones free to run.
 */
object Users {

    private val USER_LINE = Regex("""UserInfo\{(\d+):([^:]*):[0-9a-fA-F]+\}(\s+running)?""")

    fun parseList(lines: List<String>): List<AndroidUser> =
        lines.mapNotNull { line ->
            val m = USER_LINE.find(line) ?: return@mapNotNull null
            AndroidUser(m.groupValues[1].toInt(), m.groupValues[2], m.groupValues[3].isNotEmpty())
        }

    /** `pm list packages` lines → package names. */
    fun parsePackages(lines: List<String>): Set<String> =
        lines.mapNotNull { it.trim().removePrefix("package:").takeIf { p -> p.isNotEmpty() && p != it.trim() } }.toSet()

    /** The uid of the same app in another user: user 997 + app id 10344 → 99710344. */
    fun uidFor(userId: Int, uid: Int): Int = userId * 100_000 + uid % 100_000

    fun userOf(uid: Int): Int = uid / 100_000

    suspend fun list(): List<AndroidUser> {
        val users = parseList(Root.exec("pm list users").out)
        return users.ifEmpty { listOf(AndroidUser(AndroidUser.MAIN, "Owner", true)) }
    }

    /**
     * For every user except 0: which packages are installed there and whether they're
     * enabled. Clone users only hold a handful of apps, so this is two short commands per user.
     * Result: package → installs in other users.
     */
    suspend fun installsOutsideMain(users: List<AndroidUser>): Map<String, List<UserInstall>> {
        val result = HashMap<String, MutableList<UserInstall>>()
        for (user in users.filter { it.id != AndroidUser.MAIN }) {
            val all = parsePackages(Root.exec("pm list packages --user ${user.id}").out)
            val disabled = parsePackages(Root.exec("pm list packages -d --user ${user.id}").out)
            for (pkg in all) {
                result.getOrPut(pkg) { ArrayList() } += UserInstall(user.id, pkg !in disabled)
            }
        }
        return result
    }

    /** User 0 plus every other user that has [pkg] installed. */
    suspend fun usersWith(pkg: String): List<Int> {
        val p = Root.checkPackage(pkg)
        val others = list().filter { it.id != AndroidUser.MAIN }.filter { user ->
            p in parsePackages(Root.exec("pm list packages --user ${user.id} $p").out)
        }
        return listOf(AndroidUser.MAIN) + others.map { it.id }
    }
}
