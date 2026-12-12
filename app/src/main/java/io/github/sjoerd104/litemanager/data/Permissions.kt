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

    suspend fun load(context: Context, pkg: String): List<PermissionState> = withContext(Dispatchers.IO) {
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
    suspend fun setGranted(pkg: String, permission: String, grant: Boolean): CmdResult {
        val verb = if (grant) "grant" else "revoke"
        return Root.exec("pm $verb --user 0 ${Root.checkPackage(pkg)} ${checkPermission(permission)}")
    }
}
