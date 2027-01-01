package io.github.sjoerd104.litemanager.ui

import io.github.sjoerd104.litemanager.wakelocks.Ledger
import io.github.sjoerd104.litemanager.wakelocks.Snapshot
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.sjoerd104.litemanager.data.AppFilter
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.data.AppRepository
import io.github.sjoerd104.litemanager.data.AppUsage
import io.github.sjoerd104.litemanager.data.RunningApp
import io.github.sjoerd104.litemanager.data.RunningApps
import io.github.sjoerd104.litemanager.data.SettingsStore
import io.github.sjoerd104.litemanager.root.AndroidUser
import io.github.sjoerd104.litemanager.BuildConfig
import io.github.sjoerd104.litemanager.data.BatchProgress
import io.github.sjoerd104.litemanager.data.BloatInfo
import io.github.sjoerd104.litemanager.data.Removal
import io.github.sjoerd104.litemanager.data.Debloat
import io.github.sjoerd104.litemanager.data.BatchRunner
import io.github.sjoerd104.litemanager.root.BackgroundControl
import io.github.sjoerd104.litemanager.data.BackupPassword
import io.github.sjoerd104.litemanager.data.StreamKeys
import io.github.sjoerd104.litemanager.root.Accounts
import io.github.sjoerd104.litemanager.root.AppState
import io.github.sjoerd104.litemanager.root.SystemSnapshot
import io.github.sjoerd104.litemanager.root.BackupMeta
import io.github.sjoerd104.litemanager.root.BackupParts
import io.github.sjoerd104.litemanager.root.Backups
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.root.Components
import io.github.sjoerd104.litemanager.root.Root
import io.github.sjoerd104.litemanager.root.PackageActions
import io.github.sjoerd104.litemanager.root.UserInstall
import io.github.sjoerd104.litemanager.root.Users
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Something that can be done to many selected apps at once. */
enum class BatchAction(val title: String, val doing: String, val needsConfirm: Boolean = false) {
    Backup("Back up", "Backing up"),
    ForceStop("Force stop", "Stopping"),
    Freeze("Freeze", "Freezing"),
    Unfreeze("Unfreeze", "Unfreezing"),
    ClearCache("Clear cache", "Clearing cache"),
    Optimise("Optimise", "Optimising"),
    BlockBackground("Block background", "Blocking"),
    AllowBackground("Allow background", "Allowing"),
    BlockData("Block background data", "Blocking data"),
    AllowData("Allow background data", "Allowing data"),
    BlockWakeups("Block wake-ups", "Blocking wake-ups"),
    AllowWakeups("Allow wake-ups", "Allowing wake-ups"),
    BlockTrackers("Block trackers", "Blocking trackers"),
    AllowTrackers("Allow trackers", "Allowing trackers"),
    Uninstall("Uninstall", "Uninstalling", needsConfirm = true),
}

enum class AppSort(val title: String) {
    Name("Name"),
    Updated("Last updated"),
    Installed("Install date"),
    Size("Size"),
}

private data class ListExtras(
    val sizes: Map<String, Long>,
    val usage: AppUsage.ListUsage?,
    val blockedInfo: Map<String, List<String>>?,
    val bloat: Map<String, BloatInfo>?,
    val bloatLevel: Removal?,
)

class AppsViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        /**
         * Since when [app] is known not to have been used: its last use, or else the newest of
         * its install/update time and the start of Android's usage history (so a fresh flash or
         * a new install doesn't count as "unused for ages").
         */
        fun idleSince(app: AppInfo, usage: AppUsage.ListUsage): Long =
            usage.lastUsed[app.packageName]
                ?: maxOf(app.firstInstallTime, app.lastUpdateTime, usage.historyStart ?: Long.MAX_VALUE)
    }

    val repository = AppRepository(application)

    /**
     * Last wakelock reading (ledger, snapshot, time read). Going back to Wakelocks (e.g. from
     * an app's details) shows it straight away instead of reading battery stats again.
     */
    var wakelockCache: Triple<Ledger, Snapshot, Long>? = null

    /**
     * Last read of each app page's background state (by package) and usage (by "package:user").
     * Shown at once when the page opens again, while a fresh read replaces it.
     */
    val bgStateCache = HashMap<String, Map<Int, io.github.sjoerd104.litemanager.root.BackgroundState>>()
    val usageCache = HashMap<String, io.github.sjoerd104.litemanager.data.AppUsageInfo>()
    val settings = SettingsStore(application)

    private val allApps = MutableStateFlow<List<AppInfo>>(emptyList())

    /** Every package, unfiltered. */
    val apps: StateFlow<List<AppInfo>> = allApps.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _filter = MutableStateFlow(AppFilter.User)
    val filter: StateFlow<AppFilter> = _filter.asStateFlow()

    private val _sort = MutableStateFlow(AppSort.Name)
    val sort: StateFlow<AppSort> = _sort.asStateFlow()

    /** App + data size per package; filled when sorting by size. */
    /** Last use and which apps have an icon; filled for the Unused filter. */
    private val _usage = MutableStateFlow<AppUsage.ListUsage?>(null)
    val usage: StateFlow<AppUsage.ListUsage?> = _usage.asStateFlow()
    private var usageLoading = false

    private fun loadUsage() {
        if (usageLoading) return
        usageLoading = true
        viewModelScope.launch {
            var u = AppUsage.forList(getApplication())
            // Apps with clones: a clone that's used means the app is used.
            val cloned = _clones.value.keys
            if (cloned.isNotEmpty()) {
                val other = AppUsage.lastUsedAnyUser(cloned)
                if (other.isNotEmpty()) {
                    val merged = u.lastUsed.toMutableMap()
                    other.forEach { (p, t) -> merged[p] = maxOf(merged[p] ?: 0L, t) }
                    u = AppUsage.ListUsage(merged, u.launchable, u.historyStart)
                }
            }
            _usage.value = u
            usageLoading = false
        }
    }

    /** Permission overview: per permission group, every app that asks for it. Null until read. */
    private val _permissionUses = MutableStateFlow<Map<String, List<io.github.sjoerd104.litemanager.data.GroupUse>>?>(null)
    val permissionUses: StateFlow<Map<String, List<io.github.sjoerd104.litemanager.data.GroupUse>>?> = _permissionUses.asStateFlow()
    var permissionShowSystem = false

    fun loadPermissionUses() {
        viewModelScope.launch { _permissionUses.value = io.github.sjoerd104.litemanager.data.PermissionOverview.load(getApplication()) }
    }

    /** Switches [g] for [u]'s app and reads that app's permissions again. */
    suspend fun setPermissionGroup(
        g: io.github.sjoerd104.litemanager.data.PermGroup,
        u: io.github.sjoerd104.litemanager.data.GroupUse,
        allow: Boolean,
    ): CmdResult {
        val r = io.github.sjoerd104.litemanager.data.PermissionOverview.set(g, u, allow)
        val fresh = io.github.sjoerd104.litemanager.data.PermissionOverview.loadOne(getApplication(), u.pkg)
        _permissionUses.value = _permissionUses.value?.mapValues { (id, list) ->
            val now = fresh[id]
            if (list.none { it.pkg == u.pkg }) list else list.mapNotNull { if (it.pkg == u.pkg) now else it }
        }
        return r
    }

    /** What LiteManager blocks per package (e.g. "background", "3 components"); filled for the Blocked filter. */
    private val _blockedInfo = MutableStateFlow<Map<String, List<String>>?>(null)
    val blockedInfo: StateFlow<Map<String, List<String>>?> = _blockedInfo.asStateFlow()

    private fun loadBlockedInfo() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val out = LinkedHashMap<String, MutableList<String>>()
            fun add(pkg: String, what: String) = out.getOrPut(pkg) { mutableListOf() }.add(what)
            BackgroundControl.blockedPackages(app).forEach { add(it, "background") }
            BackgroundControl.dataBlockedPackages(app).forEach { add(it, "data") }
            BackgroundControl.wakeupsBlockedPackages(app).forEach { add(it, "wake-ups") }
            runCatching { Components.allOwnRules() }.getOrDefault(emptyMap()).forEach { (pkg, rules) ->
                val n = rules.values.sumOf { it.size }
                if (n > 0) add(pkg, "$n component${if (n == 1) "" else "s"}")
            }
            _blockedInfo.value = out
        }
    }

    /** The bundled bloatware list (package → info); null until read. */
    private val _bloat = MutableStateFlow<Map<String, BloatInfo>?>(null)
    val bloat: StateFlow<Map<String, BloatInfo>?> = _bloat.asStateFlow()

    /** Safety level shown under the Bloatware filter; null = every level. Starts at the safe ones. */
    private val _bloatLevel = MutableStateFlow<Removal?>(Removal.Delete)
    val bloatLevel: StateFlow<Removal?> = _bloatLevel.asStateFlow()

    fun setBloatLevel(level: Removal?) {
        _bloatLevel.value = level
        dropSelection()
    }

    /**
     * For another filter or safety level: apps that are no longer in the list shouldn't stay
     * selected for a batch uninstall. During a batch the selection stays, because the bar with
     * its progress and Stop shows as long as apps are selected.
     */
    private fun dropSelection() {
        if (!BatchRunner.isRunning) clearSelection()
    }

    private val _sizes = MutableStateFlow<Map<String, Long>>(emptyMap())
    val sizes: StateFlow<Map<String, Long>> = _sizes.asStateFlow()
    private var sizesLoading = false

    /** After clearing caches: the sizes read before are wrong now, so read them again when shown. */
    private fun reloadSizes() {
        _sizes.value = emptyMap()
        if (_sort.value == AppSort.Size) loadSizes()
    }

    private fun loadSizes() {
        if (sizesLoading) return
        sizesLoading = true
        viewModelScope.launch {
            _sizes.value = AppUsage.sizes(getApplication(), allApps.value.filter { it.isInstalled }.map { it.packageName })
            sizesLoading = false
        }
    }

    /** Packages with "Block background" on (saved choices). */
    private val _blocked = MutableStateFlow<Set<String>>(emptySet())
    val blocked: StateFlow<Set<String>> = _blocked.asStateFlow()

    /** Every Android user on the phone (main user + ColorOS app clone users). */
    private val _users = MutableStateFlow<List<AndroidUser>>(emptyList())
    val users: StateFlow<List<AndroidUser>> = _users.asStateFlow()

    /** Package → its copies in other users (app clones). Apps without clones aren't in the map. */
    private val _clones = MutableStateFlow<Map<String, List<UserInstall>>>(emptyMap())
    val clones: StateFlow<Map<String, List<UserInstall>>> = _clones.asStateFlow()

    /** Package names picked in the app list (long-press to start). Empty = not selecting. */
    private val _selected = MutableStateFlow<Set<String>>(emptySet())
    val selected: StateFlow<Set<String>> = _selected.asStateFlow()

    /** The running batch (from the app list or the backups screen), null when idle. */
    val batch: StateFlow<BatchProgress?> = BatchRunner.progress

    private val _backups = MutableStateFlow<List<BackupMeta>?>(null)
    /** Backups in the chosen folder; null until read. */
    val backups: StateFlow<List<BackupMeta>?> = _backups.asStateFlow()

    private val _hasBackupPassword = MutableStateFlow(false)
    /** Whether a backup password is saved on this phone (needed to back up logins). */
    val hasBackupPassword: StateFlow<Boolean> = _hasBackupPassword.asStateFlow()

    private val _running = MutableStateFlow<List<RunningApp>>(emptyList())
    val running: StateFlow<List<RunningApp>> = _running.asStateFlow()

    private val _runningLoading = MutableStateFlow(false)
    val runningLoading: StateFlow<Boolean> = _runningLoading.asStateFlow()

    /** The list shown on screen: filter + search + sort applied. */
    val visibleApps: StateFlow<List<AppInfo>> =
        combine(
            allApps, _query, _filter, _sort,
            combine(_sizes, _usage, _blockedInfo, _bloat, _bloatLevel) { a, b, c, d, e -> ListExtras(a, b, c, d, e) },
        ) { apps, q, f, s, (sizes, usage, blockedInfo, bloat, bloatLevel) ->
            val needle = q.trim()
            val unusedSince = System.currentTimeMillis() - AppFilter.UNUSED_DAYS * 24L * 60 * 60 * 1000
            apps.filter { app ->
                f.matches(app) && (
                    f != AppFilter.Unused || (
                        usage != null && app.packageName in usage.launchable &&
                            AppsViewModel.idleSince(app, usage) < unusedSince
                        )
                    ) && (
                    f != AppFilter.Blocked || blockedInfo?.containsKey(app.packageName) == true
                    ) && (
                    f != AppFilter.Bloatware ||
                        bloat?.get(app.packageName)?.let { bloatLevel == null || it.removal == bloatLevel } == true
                    ) && (
                    needle.isEmpty() ||
                        app.label.contains(needle, ignoreCase = true) ||
                        app.packageName.contains(needle, ignoreCase = true)
                    )
            }.let { list ->
                when {
                    // Unused with the default sort: longest unused first.
                    f == AppFilter.Unused && s == AppSort.Name && usage != null ->
                        list.sortedWith(compareBy<AppInfo> { idleSince(it, usage) }.thenBy { it.label.lowercase() })
                    else -> when (s) {
                        AppSort.Name -> list.sortedBy { it.label.lowercase() }
                        AppSort.Updated -> list.sortedByDescending { it.lastUpdateTime }
                        AppSort.Installed -> list.sortedByDescending { it.firstInstallTime }
                        AppSort.Size -> list.sortedByDescending { sizes[it.packageName] ?: -1L }
                    }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        refresh()
        // Known before any app page opens, so its ColorOS row is laid out from the start.
        viewModelScope.launch { io.github.sjoerd104.litemanager.root.Rom.detect() }
        compileSelfOnce()
        viewModelScope.launch(Dispatchers.IO) { _hasBackupPassword.value = BackupPassword.isSet(getApplication()) }
    }

    /**
     * After each install or update, compiles LiteManager itself ahead of time with root
     * (`cmd package compile -m speed`), so screens and animations run at full speed from the
     * next start instead of warming up the JIT. Skipped for debug builds, which can't use it.
     */
    private fun compileSelfOnce() {
        if (BuildConfig.DEBUG) return
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val stamp = runCatching { app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0)).lastUpdateTime }.getOrDefault(0L)
            val prefs = app.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
            if (stamp == 0L || prefs.getLong("compiled_for", 0L) == stamp) return@launch
            if (Root.exec("cmd package compile -m speed -f ${app.packageName}").isSuccess) {
                prefs.edit().putLong("compiled_for", stamp).apply()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch { reloadApps() }
    }

    /** Reloads the app list; returns when done (for pull to refresh). */
    suspend fun reloadApps() {
        _loading.value = true
        allApps.value = repository.loadAll()
        refreshBlocked()
        _loading.value = false
        // Read the bundled bloatware list now, so opening an app doesn't parse 1 MB of
        // JSON in the middle of the screen animation.
        viewModelScope.launch { _bloat.value = Debloat.all(getApplication()) }
        refreshUsers()
        refreshRunning()
    }

    /** Reads the users and which apps are cloned into them. Needs root; stays empty without it. */
    suspend fun refreshUsers() {
        val users = Users.list()
        _users.value = users
        _clones.value = if (users.size > 1) Users.installsOutsideMain(users) else emptyMap()
    }

    /** User 0 plus every user that has a clone of [packageName]. */
    fun userIdsFor(packageName: String): List<Int> =
        listOf(AndroidUser.MAIN) + _clones.value[packageName].orEmpty().map { it.userId }

    fun userLabel(userId: Int): String =
        _users.value.find { it.id == userId }?.label ?: if (userId == AndroidUser.MAIN) "Main" else "User $userId"

    fun refreshRunning() {
        viewModelScope.launch { reloadRunning() }
    }

    suspend fun reloadRunning() {
        _runningLoading.value = true
        _running.value = RunningApps.load(getApplication(), allApps.value.map { it.packageName }.toSet())
        _runningLoading.value = false
    }

    fun refreshBlocked() {
        _blocked.value = BackgroundControl.blockedPackages(getApplication())
        if (_filter.value == AppFilter.Blocked || _blockedInfo.value != null) loadBlockedInfo()
    }

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setFilter(value: AppFilter) {
        if (value != _filter.value) dropSelection()
        _filter.value = value
        if (value == AppFilter.Unused) loadUsage()
        if (value == AppFilter.Blocked) loadBlockedInfo()
    }

    fun setSort(value: AppSort) {
        _sort.value = value
        // Sizes are read fresh each time this sort is picked (they change all the time).
        if (value == AppSort.Size) loadSizes()
    }

    fun app(packageName: String): AppInfo? = allApps.value.find { it.packageName == packageName }

    // ---- batch selection ----

    fun toggleSelected(packageName: String) {
        _selected.update { if (packageName in it) it - packageName else it + packageName }
    }

    fun selectAll(packageNames: Collection<String>) {
        _selected.update { it + packageNames }
    }

    fun clearSelection() {
        _selected.value = emptySet()
    }

    /**
     * Runs [action] on every selected app, one after another, in the background
     * ([BatchRunner]), then clears the selection. LiteManager itself is always left out, so it
     * can't freeze, stop or uninstall itself halfway through. Returns false when nothing ran.
     */
    /** Cache size per installed app (not LiteManager itself), for Settings > Clear caches. */
    suspend fun cacheSizes(): Map<AppInfo, Long> {
        val self = getApplication<Application>().packageName
        val apps = allApps.value.filter { it.isInstalled && it.packageName != self }
        val stats = AppUsage.storages(getApplication(), apps.map { it.packageName })
        return apps.mapNotNull { a -> stats[a.packageName]?.cacheBytes?.takeIf { it > 0 }?.let { a to it } }.toMap()
    }

    /** Clears the cache of [apps] in the background, with the usual progress notification. */
    fun clearCaches(apps: List<AppInfo>): Boolean = BatchRunner.start(
        getApplication(), "Clear caches", "Clearing cache", apps.sortedBy { it.label.lowercase() }, { it.label },
        work = { PackageActions.clearCache(it.packageName) },
        after = { reloadSizes() },
    )

    /** Optimises (or undoes it for) one app, with a progress notification like a batch. */
    fun dexopt(app: AppInfo, mode: io.github.sjoerd104.litemanager.root.DexoptMode, after: () -> Unit = {}): Boolean = BatchRunner.start(
        getApplication(), mode.title, if (mode == io.github.sjoerd104.litemanager.root.DexoptMode.Reset) "Undoing" else "Optimising",
        listOf(app), { it.label },
        work = { io.github.sjoerd104.litemanager.root.Dexopt.run(it.packageName, mode) },
        after = { after() },
    )

    /** Android's nightly optimisation job for all apps, run now. */
    fun dexoptAll(): Boolean = BatchRunner.start(
        getApplication(), "Optimise all apps", "Optimising", listOf("all apps"), { it },
        work = { io.github.sjoerd104.litemanager.root.Dexopt.all() },
        after = {},
        keepAwake = true,
        stopNow = { io.github.sjoerd104.litemanager.root.Dexopt.cancelAll() },
        perApp = false,
    )

    fun stopBatch() = BatchRunner.stop()

    fun runBatch(action: BatchAction): Boolean {
        val self = getApplication<Application>().packageName
        val apps = _selected.value.mapNotNull(::app).filter { it.isInstalled && it.packageName != self }.sortedBy { it.label.lowercase() }
        return BatchRunner.start(
            getApplication(), action.title, action.doing, apps, { it.label },
            work = { perform(action, it) },
            after = {
                reloadQuietly()
                _selected.value = emptySet()
                if (action == BatchAction.Backup) refreshBackups()
                if (action == BatchAction.ClearCache) reloadSizes()
            },
        )
    }

    // ---- backups ----

    /** Selected backup folders on the Backups screen. */
    private val _selectedBackups = MutableStateFlow<Set<String>>(emptySet())
    val selectedBackups: StateFlow<Set<String>> = _selectedBackups.asStateFlow()

    fun toggleBackup(dir: String) {
        _selectedBackups.update { if (dir in it) it - dir else it + dir }
    }

    fun selectAllBackups(dirs: Collection<String>) {
        _selectedBackups.update { it + dirs }
    }

    fun clearBackupSelection() {
        _selectedBackups.value = emptySet()
    }

    suspend fun refreshBackups() {
        val dir = settings.current().backupDir
        val list = Backups.list(dir)
        // Another location was picked meanwhile: that change reads its own list.
        if (settings.current().backupDir == dir) _backups.value = list
    }

    init {
        // Another backup location: forget the old folder's backups, so app details can't restore
        // or delete them by mistake.
        viewModelScope.launch {
            settings.settings.map { it.backupDir }.distinctUntilChanged().drop(1).collect {
                _backups.value = null
                if (!BatchRunner.isRunning) clearBackupSelection()
                refreshBackups()
            }
        }
    }

    /** Backs up one app with [parts]: the main user, plus the data of each of its clones. */
    private suspend fun backupApp(app: AppInfo, parts: BackupParts, system: SystemSnapshot? = null): CmdResult {
        val s = settings.current()
        val dir = s.backupDir
        val password = if (parts.accounts || s.encryptBackups) BackupPassword.get(getApplication()) else null
        if (s.encryptBackups && password == null) {
            return CmdResult(1, emptyList(), listOf("Encryption is on, but no backup password is set"))
        }
        if (parts.onlyChanged) {
            val clones = if (parts.data || parts.external || parts.accounts) userIdsFor(app.packageName).drop(1) else emptyList()
            val upToDate = Backups.isUpToDate(getApplication(), app, 0, parts, dir, s.encryptBackups, password) &&
                clones.all { Backups.isUpToDate(getApplication(), app, it, parts.copy(apk = false, obb = false), dir, s.encryptBackups, password) }
            if (upToDate) return CmdResult(0, listOf(BatchRunner.SKIPPED), emptyList())
        }
        val key = if (s.encryptBackups && password != null) withContext(Dispatchers.Default) { StreamKeys.forBackup(password) } else null
        val snap = system ?: AppState.snapshot(getApplication())
        val main = Backups.backup(getApplication(), app, 0, parts, dir, password, snap, key)
        if (!main.isSuccess) return main
        if (parts.data || parts.external || parts.accounts) {
            for (user in userIdsFor(app.packageName).drop(1)) {
                // Clones use the main app's APK, so only their data is saved.
                val r = Backups.backup(getApplication(), app, user, parts.copy(apk = false, obb = false), dir, password, snap, key)
                if (!r.isSuccess) return r
            }
        }
        return main
    }

    /** Backs up [apps] (from app details or a selection) in the background. */
    private var batchSnapshot: SystemSnapshot? = null

    fun backup(apps: List<AppInfo>, parts: BackupParts): Boolean {
        batchSnapshot = null
        val self = getApplication<Application>().packageName
        val list = apps.filter { it.isInstalled && it.packageName != self }.sortedBy { it.label.lowercase() }
        return BatchRunner.start(
            getApplication(), "Back up", "Backing up", list, { it.label },
            // Battery and Keystore state is read once for the whole batch.
            work = {
                val snap = batchSnapshot ?: AppState.snapshot(getApplication()).also { s -> batchSnapshot = s }
                backupApp(it, parts, snap)
            },
            after = {
                batchSnapshot = null
                refreshBackups()
                _selected.value = emptySet()
            },
        )
    }

    /** How many of the apps in a backup dialog have each optional part. */
    data class PartCounts(val external: Int, val obb: Int, val accounts: Int, val keystore: Int = 0)

    /** Which optional parts each of [apps] has, for the backup dialog. */
    suspend fun availableParts(apps: List<AppInfo>): PartCounts {
        var ext = 0
        var obb = 0
        var accounts = 0
        val counts = runCatching { Accounts.typeCounts() }.getOrDefault(emptyMap())
        val snap = AppState.snapshot(getApplication())
        var keystore = 0
        for (app in apps) {
            val a = Backups.available(app.packageName)
            if (a.external) ext++
            if (a.obb) obb++
            val types = withContext(Dispatchers.IO) {
                runCatching { Accounts.accountTypes(getApplication(), app.packageName) }.getOrDefault(emptySet())
            }
            if (types.any { (counts[it] ?: 0) > 0 }) accounts++
            if ((snap.keystoreKeys[app.uid] ?: 0) > 0) keystore++
        }
        return PartCounts(ext, obb, accounts, keystore)
    }

    fun setBackupPassword(password: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            if (password == null) {
                BackupPassword.clear(app)
                settings.setEncryptBackups(false) // can't encrypt without a password
            } else {
                BackupPassword.set(app, password)
            }
            _hasBackupPassword.value = BackupPassword.isSet(app)
        }
    }

    /** Restores [metas] (main user before clones, so clones find the app installed). */
    /** Whether the saved backup password opens [meta] (true for backups that aren't encrypted). */
    suspend fun savedPasswordFits(meta: BackupMeta): Boolean = withContext(Dispatchers.Default) {
        val e = meta.encryption ?: return@withContext true
        val password = BackupPassword.get(getApplication()) ?: return@withContext false
        val salt = runCatching { java.util.Base64.getDecoder().decode(e.salt) }.getOrNull() ?: return@withContext false
        StreamKeys.forRestore(password, salt, e.iterations, e.check) != null
    }

    fun restore(metas: List<BackupMeta>, parts: BackupParts? = null, password: String? = null): Boolean = BatchRunner.start(
        getApplication(), "Restore", "Restoring", metas.sortedWith(compareBy({ it.label.lowercase() }, { it.user })), { m ->
            if (m.user == 0) m.label else "${m.label} (${userLabel(m.user)})"
        },
        work = { Backups.restore(getApplication(), it, parts ?: it.parts, password ?: BackupPassword.get(getApplication())) },
        after = {
            reloadQuietly()
            refreshBackups()
            _selectedBackups.value = emptySet()
        },
    )

    fun deleteBackups(metas: List<BackupMeta>): Boolean = BatchRunner.start(
        getApplication(), "Delete backups", "Deleting", metas, { it.label },
        work = { Backups.delete(it) },
        after = {
            refreshBackups()
            _selectedBackups.value = emptySet()
        },
    )

    private suspend fun perform(action: BatchAction, app: AppInfo): CmdResult {
        val context = getApplication<Application>()
        val pkg = app.packageName
        val users = userIdsFor(pkg)
        val nothing = CmdResult(0, emptyList(), emptyList())
        return when (action) {
            BatchAction.ForceStop -> PackageActions.forceStop(pkg)
            BatchAction.Freeze -> if (app.isFrozen) nothing else PackageActions.freeze(pkg)
            BatchAction.Unfreeze -> if (!app.isFrozen) nothing else PackageActions.unfreeze(pkg)
            BatchAction.ClearCache -> PackageActions.clearCache(pkg)
            BatchAction.BlockBackground -> {
                val states = BackgroundControl.states(pkg, app.uid, users)
                if (states.values.all { it.isBlocked }) nothing else BackgroundControl.block(context, pkg, states)
            }
            BatchAction.AllowBackground -> {
                // Only undo what is (partly) blocked, so app ops set by hand elsewhere stay as they are.
                val states = BackgroundControl.states(pkg, app.uid, users)
                val touched = pkg in _blocked.value || states.values.any { it.isBlocked || it.isPartlyBlocked }
                if (touched) BackgroundControl.unblock(context, pkg, users) else nothing
            }
            BatchAction.BlockData -> BackgroundControl.setBackgroundData(context, pkg, app.uid, users, true)
            BatchAction.AllowData -> BackgroundControl.setBackgroundData(context, pkg, app.uid, users, false)
            BatchAction.BlockWakeups -> BackgroundControl.setWakeupsBlocked(context, pkg, true)
            BatchAction.AllowWakeups -> BackgroundControl.setWakeupsBlocked(context, pkg, false)
            BatchAction.BlockTrackers -> {
                val comps = Components.load(context, pkg).filter { it.tracker != null && !it.blockedByOther && !it.isBlocked }
                if (comps.isEmpty()) nothing else Components.setBlockedMany(pkg, comps, block = true)
            }
            BatchAction.AllowTrackers -> {
                val comps = Components.load(context, pkg).filter { it.tracker != null && (it.blockedByUs || it.disabled) }
                if (comps.isEmpty()) nothing else Components.setBlockedMany(pkg, comps, block = false)
            }
            // Normally started through the backup dialog ([backup]); this keeps the default parts.
            BatchAction.Optimise -> io.github.sjoerd104.litemanager.root.Dexopt.run(pkg, io.github.sjoerd104.litemanager.root.DexoptMode.Optimise)
            BatchAction.Backup -> backupApp(app, settings.current().backupParts)
            BatchAction.Uninstall -> PackageActions.uninstall(pkg, app.isSystem)
        }
    }

    /** Re-reads everything after a batch without the full-screen loading state. */
    private suspend fun reloadQuietly() {
        allApps.value = repository.loadAll()
        refreshBlocked()
        if (_users.value.size > 1) _clones.value = Users.installsOutsideMain(_users.value)
        _running.value = RunningApps.load(getApplication(), allApps.value.map { it.packageName }.toSet())
    }

    fun label(packageName: String): String = app(packageName)?.label ?: packageName

    /** Re-reads one package after an action changed it (or removes it when it's gone). */
    suspend fun reload(packageName: String) {
        val fresh = repository.load(packageName)
        allApps.update { list ->
            when {
                fresh == null -> list.filterNot { it.packageName == packageName }
                list.any { it.packageName == packageName } -> list.map { if (it.packageName == packageName) fresh else it }
                else -> list + fresh
            }
        }
        refreshBlocked()
        if (_users.value.size > 1) _clones.value = Users.installsOutsideMain(_users.value)
    }
}
