package io.github.sjoerd104.litemanager.root

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import androidx.core.graphics.drawable.toBitmap
import io.github.sjoerd104.litemanager.ShortcutActivity

/**
 * Opens any activity of an app with root (also ones the app doesn't export, like hidden
 * settings pages), and puts one on the home screen. The home screen shortcut points to
 * LiteManager's own [ShortcutActivity], which then opens the activity with root.
 */
object ActivityLauncher {

    private val CLASS = Regex("^[A-Za-z0-9_.$]+$")

    suspend fun open(pkg: String, cls: String): CmdResult {
        val p = Root.checkPackage(pkg)
        require(CLASS.matches(cls)) { "Invalid class name: $cls" }
        // Single quotes: inner class names contain '$'.
        val r = Root.exec("am start --user 0 -n '$p/$cls' 2>&1")
        // am prints "Error: …" but still exits with 0 in some cases.
        val error = r.out.firstOrNull { it.startsWith("Error") }
        return if (r.isSuccess && error == null) r else CmdResult(1, emptyList(), listOf(error ?: r.message))
    }

    /** Asks the launcher to pin a shortcut; false when the launcher doesn't support that. */
    fun pin(context: Context, pkg: String, cls: String): Boolean {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        val pm = context.packageManager
        val component = ComponentName(pkg, cls)
        val info = runCatching { pm.getActivityInfo(component, PackageManager.ComponentInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong())) }.getOrNull()
        val label = info?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: cls.substringAfterLast('.')
        val icon = runCatching { pm.getActivityIcon(component) }.getOrNull() ?: runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
        val size = (context.resources.displayMetrics.density * 108).toInt()
        val intent = Intent(context, ShortcutActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(ShortcutActivity.EXTRA_PACKAGE, pkg)
            .putExtra(ShortcutActivity.EXTRA_CLASS, cls)
        val shortcut = ShortcutInfo.Builder(context, "activity:$pkg/$cls")
            .setShortLabel(label)
            .setLongLabel(label)
            .apply { icon?.let { setIcon(Icon.createWithBitmap(it.toBitmap(size, size))) } }
            .setIntent(intent)
            .build()
        return runCatching { sm.requestPinShortcut(shortcut, null) }.getOrDefault(false)
    }
}
