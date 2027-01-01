package io.github.sjoerd104.litemanager.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.root.Root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PermissionState(
    val name: String,
    /** Human label from the system, or null when the permission is unknown. */
    val label: String?,
    val granted: Boolean,
    /** Runtime ("dangerous") permissions are the ones that can be granted or revoked. */
    val isRuntime: Boolean,
) {
    val shortName get() = name.substringAfterLast('.')
}

object Permissions {

    /**
     * Requested permissions of [pkg]. For a clone user the runtime grants are read from
     * `dumpsys package`, because PackageManager only answers for our own user. Null when those
     * can't be read (never the main user's grants instead).
     */
    suspend fun load(context: Context, pkg: String, user: Int = 0): List<PermissionState>? = withContext(Dispatchers.IO) {
        val main = loadMain(context, pkg)
        if (user == 0) return@withContext main
        val grants = parseUserGrants(Root.exec("dumpsys package ${Root.checkPackage(pkg)}").out, user)
            ?: return@withContext null
        main.map { p -> if (p.isRuntime) p.copy(granted = grants[p.name] ?: false) else p }
    }

    private suspend fun loadMain(context: Context, pkg: String): List<PermissionState> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val info = runCatching {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        }.getOrNull() ?: return@withContext emptyList()

        val names = info.requestedPermissions ?: return@withContext emptyList()
        val flags = info.requestedPermissionsFlags ?: IntArray(names.size)

        names.mapIndexed { i, name ->
            val perm: PermissionInfo? = runCatching { pm.getPermissionInfo(name, 0) }.getOrNull()
            PermissionState(
                name = name,
                label = perm?.loadLabel(pm)?.toString()?.takeIf { it != name },
                granted = flags.getOrElse(i) { 0 } and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0,
                isRuntime = perm?.protection == PermissionInfo.PROTECTION_DANGEROUS,
            )
        }.sortedWith(compareByDescending<PermissionState> { it.isRuntime }.thenBy { it.shortName })
    }

    private fun checkPermission(name: String): String {
        require(name.matches(Regex("^[A-Za-z0-9_.]+$"))) { "Invalid permission: $name" }
        return name
    }

    /** Note: revoking a runtime permission kills the app, that's Android's doing. */
    suspend fun setGranted(pkg: String, permission: String, grant: Boolean, user: Int = 0): CmdResult {
        val verb = if (grant) "grant" else "revoke"
        return Root.exec("pm $verb --user $user ${Root.checkPackage(pkg)} ${checkPermission(permission)}")
    }

    private val USER_HEADER = Regex("""^(\s*)User (\d+):""")
    private val GRANT_LINE = Regex("""^\s*([A-Za-z0-9_.]+): granted=(true|false)""")

    /**
     * Runtime permission grants of one user from `dumpsys package <pkg>`: the
     * `<perm>: granted=…` lines indented under that user's "User N:" header.
     * Returns null when the user's section isn't there (format changed or not installed).
     */
    fun parseUserGrants(lines: List<String>, user: Int): Map<String, Boolean>? {
        val grants = LinkedHashMap<String, Boolean>()
        var found = false
        var inUser = false
        var indent = 0
        for (line in lines) {
            val header = USER_HEADER.find(line)
            if (header != null) {
                inUser = header.groupValues[2].toInt() == user
                indent = header.groupValues[1].length
                if (inUser) found = true
                continue
            }
            if (!inUser || line.isBlank()) continue
            if (line.length - line.trimStart().length <= indent) {
                inUser = false
                continue
            }
            GRANT_LINE.find(line)?.let { grants.putIfAbsent(it.groupValues[1], it.groupValues[2] == "true") }
        }
        return if (found) grants else null
    }
}
