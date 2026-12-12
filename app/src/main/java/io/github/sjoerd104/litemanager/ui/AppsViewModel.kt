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
import io.github.sjoerd104.litemanager.root.BackgroundControl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
            refreshRunning()
        }
    }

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
    }
}
