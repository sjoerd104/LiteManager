package io.github.sjoerd104.litemanager.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppRepository(context: Context) {

    private val pm: PackageManager = context.packageManager
    // Sized in bytes (~24 MB, a few hundred list icons), so scrolling back rarely reloads icons.
    private val iconCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private val flags = PackageManager.PackageInfoFlags.of(
        PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong() or
            PackageManager.MATCH_DISABLED_COMPONENTS.toLong(),
    )

    suspend fun loadAll(): List<AppInfo> = withContext(Dispatchers.IO) {
        pm.getInstalledPackages(flags)
            .mapNotNull { it.toAppInfo() }
            .sortedBy { it.label.lowercase() }
    }

    suspend fun load(packageName: String): AppInfo? = withContext(Dispatchers.IO) {
        runCatching { pm.getPackageInfo(packageName, flags) }.getOrNull()?.toAppInfo()
    }

    /** The icon if it's already in memory, without loading anything. */
    fun cachedIcon(packageName: String): Bitmap? = iconCache.get(packageName)

    /** App icon at roughly list size, cached in memory. */
    suspend fun icon(packageName: String, sizePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        iconCache.get(packageName) ?: runCatching {
            pm.getApplicationIcon(packageName).toBitmap(sizePx, sizePx)
        }.getOrNull()?.also { iconCache.put(packageName, it) }
    }

    fun launchIntent(packageName: String) = pm.getLaunchIntentForPackage(packageName)

    private fun PackageInfo.toAppInfo(): AppInfo? {
        val ai = applicationInfo ?: return null
        return AppInfo(
            packageName = packageName,
            label = ai.loadLabel(pm).toString(),
            versionName = versionName ?: "",
            versionCode = longVersionCode,
            uid = ai.uid,
            isSystem = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0,
            isUpdatedSystem = ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0,
            isEnabled = ai.enabled,
            isInstalled = ai.flags and ApplicationInfo.FLAG_INSTALLED != 0,
            targetSdk = ai.targetSdkVersion,
            minSdk = ai.minSdkVersion,
            sourceDir = ai.sourceDir ?: "",
            dataDir = ai.dataDir ?: "",
            firstInstallTime = firstInstallTime,
            lastUpdateTime = lastUpdateTime,
        )
    }
}
