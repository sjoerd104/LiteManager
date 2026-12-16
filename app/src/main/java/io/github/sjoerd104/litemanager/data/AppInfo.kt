package io.github.sjoerd104.litemanager.data

/** Everything the list and detail screens need about one package. */
data class AppInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val uid: Int,
    val isSystem: Boolean,
    val isUpdatedSystem: Boolean,
    /** False when frozen (disabled). */
    val isEnabled: Boolean,
    /** False when a system app was uninstalled for this user (still restorable). */
    val isInstalled: Boolean,
    val targetSdk: Int,
    val minSdk: Int,
    val sourceDir: String,
    val dataDir: String,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
) {
    val isFrozen get() = isInstalled && !isEnabled
}

enum class AppFilter(val title: String) {
    All("All"),
    User("User"),
    System("System"),
    Frozen("Frozen"),
    Uninstalled("Uninstalled"),
    /** Apps with an icon that weren't opened for [UNUSED_DAYS] days; refined with usage data in the list. */
    Unused("Unused"),
    /** Apps with anything blocked by LiteManager (background, data, wake-ups, components); refined in the list. */
    Blocked("Blocked"),
    /** Installed apps on the bloatware list; refined by safety level in the list. */
    Bloatware("Bloatware");

    fun matches(app: AppInfo): Boolean = when (this) {
        All -> app.isInstalled
        User -> app.isInstalled && !app.isSystem
        System -> app.isInstalled && app.isSystem
        Frozen -> app.isFrozen
        Uninstalled -> !app.isInstalled
        Unused -> app.isInstalled && !app.isFrozen
        Blocked -> app.isInstalled
        Bloatware -> app.isInstalled
    }

    companion object {
        const val UNUSED_DAYS = 30
    }
}
