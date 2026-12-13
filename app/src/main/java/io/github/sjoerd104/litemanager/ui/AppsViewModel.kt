package io.github.sjoerd104.litemanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.sjoerd104.litemanager.data.AppFilter
import io.github.sjoerd104.litemanager.data.AppInfo
import io.github.sjoerd104.litemanager.data.AppRepository
import io.github.sjoerd104.litemanager.data.RunningApp
import io.github.sjoerd104.litemanager.data.RunningApps
import io.github.sjoerd104.litemanager.data.SettingsStore
import io.github.sjoerd104.litemanager.root.AndroidUser
import io.github.sjoerd104.litemanager.data.BatchProgress
import io.github.sjoerd104.litemanager.data.BatchRunner
import io.github.sjoerd104.litemanager.root.BackgroundControl
import io.github.sjoerd104.litemanager.root.BackupMeta
import io.github.sjoerd104.litemanager.root.BackupParts
import io.github.sjoerd104.litemanager.root.Backups
import io.github.sjoerd104.litemanager.root.CmdResult
import io.github.sjoerd104.litemanager.root.PackageActions
import io.github.sjoerd104.litemanager.root.UserInstall
import io.github.sjoerd104.litemanager.root.Users
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Something that can be done to many selected apps at once. */
enum class BatchAction(val title: String, val doing: String, val needsConfirm: Boolean = false) {
    Backup("Back up", "Backing up"),
    ForceStop("Force stop", "Stopping"),
    Freeze("Freeze", "Freezing"),
    Unfreeze("Unfreeze", "Unfreezing"),
    ClearCache("Clear cache", "Clearing cache"),
    BlockBackground("Block background", "Blocking"),
    AllowBackground("Allow background", "Allowing"),
    BlockData("Block background data", "Blocking data"),
    AllowData("Allow background data", "Allowing data"),
    BlockWakeups("Block wake-ups", "Blocking wake-ups"),
    AllowWakeups("Allow wake-ups", "Allowing wake-ups"),
    Uninstall("Uninstall", "Uninstalling", needsConfirm = true),
}

enum class AppSort(val title: String) {
    Name("Name"),
    Updated("Last updated"),
    Installed("Install date"),
}

class AppsViewModel(application: Application) : AndroidViewModel(application) {

    val repository = AppRepository(application)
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

    private val _running = MutableStateFlow<List<RunningApp>>(emptyList())
    val running: StateFlow<List<RunningApp>> = _running.asStateFlow()

    private val _runningLoading = MutableStateFlow(false)
    val runningLoading: StateFlow<Boolean> = _runningLoading.asStateFlow()

    /** The list shown on screen: filter + search + sort applied. */
    val visibleApps: StateFlow<List<AppInfo>> =
        combine(allApps, _query, _filter, _sort) { apps, q, f, s ->
            val needle = q.trim()
            apps.filter { app ->
                f.matches(app) && (
                    needle.isEmpty() ||
                        app.label.contains(needle, ignoreCase = true) ||
                        app.packageName.contains(needle, ignoreCase = true)
                    )
            }.let { list ->
                when (s) {
                    AppSort.Name -> list.sortedBy { it.label.lowercase() }
                    AppSort.Updated -> list.sortedByDescending { it.lastUpdateTime }
                    AppSort.Installed -> list.sortedByDescending { it.firstInstallTime }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            allApps.value = repository.loadAll()
            _blocked.value = BackgroundControl.blockedPackages(getApplication())
            _loading.value = false
            refreshUsers()
            refreshRunning()
        }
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
        viewModelScope.launch {
            _runningLoading.value = true
            _running.value = RunningApps.load(getApplication(), allApps.value.map { it.packageName }.toSet())
            _runningLoading.value = false
        }
    }

    fun refreshBlocked() {
        _blocked.value = BackgroundControl.blockedPackages(getApplication())
    }

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setFilter(value: AppFilter) {
        _filter.value = value
    }

    fun setSort(value: AppSort) {
        _sort.value = value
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
        _backups.value = Backups.list(settings.current().backupDir)
    }

    /** Backs up one app: the main user, plus data of each of its clones. */
    private suspend fun backupApp(app: AppInfo): CmdResult {
        val s = settings.current()
        val main = Backups.backup(getApplication(), app, 0, s.backupParts, s.backupDir)
        if (!main.isSuccess) return main
        for (user in userIdsFor(app.packageName).drop(1)) {
            // Clones use the main app's APK, so only their data is saved.
            val r = Backups.backup(getApplication(), app, user, s.backupParts.copy(apk = false), s.backupDir)
            if (!r.isSuccess) return r
        }
        return main
    }

    /** Backs up a single app right away (from app details). */
    fun backupOne(app: AppInfo): Boolean = BatchRunner.start(
        getApplication(), "Back up", "Backing up", listOf(app), { it.label },
        work = { backupApp(it) },
        after = { refreshBackups() },
    )

    /** Restores [metas] (main user before clones, so clones find the app installed). */
    fun restore(metas: List<BackupMeta>, parts: BackupParts? = null): Boolean = BatchRunner.start(
        getApplication(), "Restore", "Restoring", metas.sortedWith(compareBy({ it.label.lowercase() }, { it.user })), { m ->
            if (m.user == 0) m.label else "${m.label} (${userLabel(m.user)})"
        },
        work = { Backups.restore(getApplication(), it, parts ?: it.parts) },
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
            BatchAction.Backup -> backupApp(app)
            BatchAction.Uninstall -> PackageActions.uninstall(pkg, app.isSystem)
        }
    }

    /** Re-reads everything after a batch without the full-screen loading state. */
    private suspend fun reloadQuietly() {
        allApps.value = repository.loadAll()
        _blocked.value = BackgroundControl.blockedPackages(getApplication())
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
