package app.mcleaner.ui.apps

import app.mcleaner.core.i18n.tr
import app.mcleaner.core.log.L
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mcleaner.AppContainer
import app.mcleaner.core.model.AppInfo
import app.mcleaner.core.policy.BoostPolicy
import app.mcleaner.privileged.shellQuote
import app.mcleaner.ui.common.Formatters
import app.mcleaner.ui.common.SystemScreens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

enum class AppSort { NAME, MEMORY, CPU, CACHE }

data class CacheStuck(val packageName: String, val label: String, val bytes: Long, val pageOpened: Boolean)

data class AppsUi(
    val loading: Boolean = true,
    val apps: List<AppInfo> = emptyList(),
    val sort: AppSort = AppSort.CPU,
    val onlyRunning: Boolean = false,
    /** «Без системных»: only apps the user installed. */
    val hideSystem: Boolean = false,
    /** Search by app name or package; blank = everything. */
    val query: String = "",
    val message: String? = null,
    /** Launchers and the keyboard: never frozen. Null until loaded, and then nothing may be frozen. */
    val freezeProtected: Set<String>? = null,
    /** «Кэш» did not help: the system kept the internal cache. Shown as an explanation dialog. */
    val cacheStuck: CacheStuck? = null,
    /** Just unfrozen: the screen offers «Открыть». */
    val unfrozen: AppInfo? = null,
    /** Packages with an action running now: their buttons are off, so a double tap does not run it twice. */
    val busy: Set<String> = emptySet(),
    /** One-shot: the screen opens this app's system page (the ViewModel holds no Activity) and reports back. */
    val openDetails: String? = null,
) {
    val visible: List<AppInfo>
        get() = apps
            .filter { !onlyRunning || it.isRunning }
            .filter { !hideSystem || !it.isSystem }
            .filter { a -> query.isBlank() || query.trim().let { q -> a.label.contains(q, ignoreCase = true) || a.packageName.contains(q, ignoreCase = true) } }
            .sortedWith(
                when (sort) {
                    AppSort.NAME -> compareBy<AppInfo> { it.label.lowercase() }.thenBy { it.packageName }
                    AppSort.MEMORY -> compareByDescending<AppInfo> { it.pssKb ?: -1L }.thenByDescending { it.cacheBytes ?: -1L }
                    AppSort.CPU -> compareByDescending<AppInfo> { it.cpuPercent ?: -1.0 }.thenByDescending { it.pssKb ?: -1L }
                    AppSort.CACHE -> compareByDescending<AppInfo> { it.cacheBytes ?: -1L }.thenByDescending { it.pssKb ?: -1L }
                },
            )
}

/** «Диагностика» of one app: [step] while running, then [result] or [error]. */
data class DiagState(
    val label: String,
    val step: String? = null,
    val result: app.mcleaner.domain.DiagSummary? = null,
    val error: String? = null,
    val packageName: String = "",
    /** «Проверка без папки»: where the app's folder is; null while looking. */
    val lookup: app.mcleaner.domain.FolderTests.Lookup? = null,
    /** Folders the app recreated during earlier tests (…mcleaner-new-…), offered for deletion. */
    val leftovers: List<String> = emptyList(),
    val folderBusy: Boolean = false,
    val folderMessage: String? = null,
    /** This app's saved reports, newest first. */
    val reports: List<app.mcleaner.domain.DiagReports.Report> = emptyList(),
)

class AppsViewModel(private val c: AppContainer) : ViewModel() {
    private val _diag = MutableStateFlow<DiagState?>(null)
    val diag: kotlinx.coroutines.flow.StateFlow<DiagState?> = _diag

    private var diagJob: kotlinx.coroutines.Job? = null

    /** Opens the app card; nothing runs until «Запустить диагностику». */
    fun diagnose(app: AppInfo) {
        if (_diag.value?.step != null) return
        val pkg = app.packageName
        _diag.value = DiagState(app.label, packageName = pkg)
        viewModelScope.launch { loadFolder(pkg) }
    }

    /**
     * Counts diagnosis runs; closing the card counts too. A run that was cancelled while blocked (the code scan does not
     * check for cancellation) must not touch a card opened after it, even for the same app.
     */
    private var diagRun = 0

    /** «Запустить диагностику» in the open card. */
    fun runDiagnosis() {
        val d = _diag.value ?: return
        if (d.step != null || d.folderBusy) return
        val pkg = d.packageName
        val run = ++diagRun
        _diag.value = d.copy(step = tr("Начинаю", "Starting"), result = null, error = null, folderMessage = null)
        diagJob = viewModelScope.launch {
            var result: app.mcleaner.domain.DiagSummary? = null
            var error: String? = null
            try {
                result = kotlinx.coroutines.withTimeout(DIAG_TIMEOUT_MS) {
                    c.diagnostics.run(pkg) { s -> if (diagRun == run) updateDiag(pkg) { it.copy(step = s) } }
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                L.w("Diag", "diagnosis timed out")
                error = tr("не уложилась в 2 минуты — Shizuku не отвечает?", "took over 2 minutes — is Shizuku responding?")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                L.w("Diag", "diagnosis failed", e)
                error = e.message ?: e.javaClass.simpleName
            }
            if (diagRun != run) return@launch
            updateDiag(pkg) { it.copy(step = null, result = result, error = error) }
            loadFolder(pkg)
            if (diagScreenShown) refreshDiagScreen()
        }
    }

    /** Running «Проверка без папки» tests, for the banner and the dialog. */
    val folderTests: StateFlow<List<app.mcleaner.core.diag.FolderTestRecord>> =
        c.settings.settings.map { it.folderTests }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun updateDiag(pkg: String, f: (DiagState) -> DiagState) {
        _diag.value?.takeIf { it.packageName == pkg }?.let { _diag.value = f(it) }
    }

    /** Like runCatching, but a cancelled scope stays cancelled. */
    private suspend fun <T> orDefault(default: T, block: suspend () -> T): T = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        L.w("Diag", "folder query failed", e)
        default
    }

    private suspend fun loadFolder(pkg: String) {
        val lookup = orDefault<app.mcleaner.domain.FolderTests.Lookup>(app.mcleaner.domain.FolderTests.Lookup.Failed) { c.folderTests.find(pkg) }
        val leftovers = orDefault(emptyList<String>()) { c.folderTests.leftovers(pkg) }
        val reports = app.mcleaner.domain.DiagReports.forApp(pkg)
        updateDiag(pkg) { it.copy(lookup = lookup, leftovers = leftovers, reports = reports) }
    }

    private val _copyMissing = MutableStateFlow<Set<String>>(emptySet())

    /** Backups (by path) whose last restore found no copy: «Забыть проверку» is offered for them. */
    val copyMissing: StateFlow<Set<String>> = _copyMissing.asStateFlow()

    private fun markMissing(backup: String, missing: Boolean) =
        _copyMissing.update { if (missing) it + backup else it - backup }

    private val _measuring = MutableStateFlow<String?>(null)

    /** The backup being measured before [RestoreConfirm]; taps on «Вернуть папку» wait for it. */
    val measuring: StateFlow<String?> = _measuring.asStateFlow()

    private var folderJob: kotlinx.coroutines.Job? = null

    /**
     * Runs one folder action at a time. The result goes to the dialog if it shows this app, else to the screen
     * message; [after] may refresh the dialog.
     */
    private fun folderAction(pkg: String, action: suspend () -> app.mcleaner.domain.FolderTests.Result, after: (DiagState, app.mcleaner.domain.FolderTests.Result) -> DiagState = { d, _ -> d }) {
        if (folderJob?.isActive == true) {
            message(tr("Подождите, предыдущее действие с папкой ещё выполняется", "Wait, the previous folder action is still running"))
            return
        }
        updateDiag(pkg) { it.copy(folderBusy = true, folderMessage = null) }
        folderJob = viewModelScope.launch {
            val r = action()
            if (_diag.value?.packageName == pkg) {
                updateDiag(pkg) { after(it.copy(folderBusy = false, folderMessage = r.message), r) }
                loadFolder(pkg)
            } else {
                message(r.message)
            }
            if (diagScreenShown) refreshDiagScreen()
        }
    }

    private fun message(text: String) = _ui.update { it.copy(message = text) }

    fun startFolderTest() {
        val d = _diag.value ?: return
        val found = d.lookup as? app.mcleaner.domain.FolderTests.Lookup.Found ?: return
        folderAction(d.packageName, { c.folderTests.start(d.packageName, found.folder.path) })
    }

    /** A test restored from settings.json waits for this confirmation, with both folders measured. */
    data class RestoreConfirm(
        val record: app.mcleaner.core.diag.FolderTestRecord,
        val copy: app.mcleaner.domain.FolderTests.Lookup,
        val current: app.mcleaner.domain.FolderTests.Lookup,
    )

    private val _restoreConfirm = MutableStateFlow<RestoreConfirm?>(null)
    val restoreConfirm: StateFlow<RestoreConfirm?> = _restoreConfirm.asStateFlow()

    /** From the dialog or the banner. A record that came from settings.json is shown to the user first. */
    fun restoreFolderTest(record: app.mcleaner.core.diag.FolderTestRecord, confirmed: Boolean = false) {
        if (record.fromBackup && !confirmed) {
            if (_measuring.value != null) return
            _measuring.value = record.backup
            viewModelScope.launch {
                try {
                    val failed: app.mcleaner.domain.FolderTests.Lookup = app.mcleaner.domain.FolderTests.Lookup.Failed
                    val copy = orDefault(failed) { c.folderTests.measure(record.backup) }
                    val current = orDefault(failed) { c.folderTests.measure(record.original) }
                    _restoreConfirm.value = RestoreConfirm(record, copy, current)
                } finally {
                    _measuring.value = null
                }
            }
            return
        }
        _restoreConfirm.value = null
        folderAction(record.packageName, { c.folderTests.restore(record).also { markMissing(record.backup, it.copyMissing) } })
    }

    fun cancelRestoreConfirm() {
        _restoreConfirm.value = null
    }

    fun forgetFolderTest(record: app.mcleaner.core.diag.FolderTestRecord) =
        folderAction(record.packageName, { c.folderTests.forget(record).also { if (it.ok) markMissing(record.backup, false) } })

    fun deleteLeftover(path: String) {
        val pkg = _diag.value?.packageName ?: return
        folderAction(pkg, { c.folderTests.deleteNew(pkg, path) })
    }

    /** From the «Диагностика» screen, where no app dialog is open. */
    fun deleteLeftoverOf(leftover: app.mcleaner.core.diag.FolderTest.Leftover) =
        folderAction(leftover.packageName, { c.folderTests.deleteNew(leftover.packageName, leftover.path) })

    private val _allLeftovers = MutableStateFlow<List<app.mcleaner.core.diag.FolderTest.Leftover>>(emptyList())

    /** Moved-aside folders of every app, for the «Диагностика» screen. */
    val allLeftovers: StateFlow<List<app.mcleaner.core.diag.FolderTest.Leftover>> = _allLeftovers.asStateFlow()

    private val _reports = MutableStateFlow<List<app.mcleaner.domain.DiagReports.Report>>(emptyList())

    /** The newest saved «Диагностика» reports. */
    val reports: StateFlow<List<app.mcleaner.domain.DiagReports.Report>> = _reports.asStateFlow()

    /** A report opened for reading: the report and its text (null text = could not read). */
    data class OpenReport(val report: app.mcleaner.domain.DiagReports.Report, val text: String?)

    private val _openReport = MutableStateFlow<OpenReport?>(null)
    val openReport: StateFlow<OpenReport?> = _openReport.asStateFlow()

    /** The «Диагностика» screen is on display: its lists follow folder actions and new reports. */
    private var diagScreenShown = false

    fun diagScreenShown(shown: Boolean) {
        diagScreenShown = shown
        if (shown) refreshDiagScreen()
    }

    private var refreshJob: kotlinx.coroutines.Job? = null

    /** The newest refresh wins: an older one still running is dropped, so it cannot bring back stale lists. */
    fun refreshDiagScreen() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _allLeftovers.value = orDefault(emptyList()) { c.folderTests.allLeftovers() }
            _reports.value = app.mcleaner.domain.DiagReports.list()
        }
    }

    fun openReport(report: app.mcleaner.domain.DiagReports.Report) {
        viewModelScope.launch { _openReport.value = OpenReport(report, app.mcleaner.domain.DiagReports.read(report)) }
    }

    fun closeReport() {
        _openReport.value = null
    }

    fun rebootUnit() {
        viewModelScope.launch {
            if (!c.folderTests.reboot()) message(tr("Не удалось перезагрузить: нужен Shizuku", "Could not restart: Shizuku needed"))
        }
    }

    /** Closes the result, or cancels a run still in progress. */
    fun closeDiag() {
        diagRun++
        diagJob?.cancel()
        diagJob = null
        _diag.value = null
    }

    private val _ui = MutableStateFlow(AppsUi())
    val ui: StateFlow<AppsUi> = _ui.asStateFlow()

    val whitelist: StateFlow<Set<String>> =
        c.settings.settings.map { it.whitelist }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val shizuku = c.shizuku.state
    val selfPackage: String = c.appContext.packageName

    private val icons = ConcurrentHashMap<String, ImageBitmap>()

    init {
        reload()
    }

    val hasUsageAccess: Boolean get() = c.apps.hasUsageAccess()

    private var loadedAt = 0L
    private var loadJob: kotlinx.coroutines.Job? = null

    private var reloadAgain = false

    /**
     * One load at a time; a request during a load (Shizuku became ready, «Закрыть» finished) is not dropped but
     * runs once more after it, so the list never keeps data from before the change.
     */
    fun reload() {
        if (loadJob?.isActive == true) {
            reloadAgain = true
            return
        }
        reloadAgain = false
        _ui.value = _ui.value.copy(loading = true)
        loadJob = viewModelScope.launch {
            try {
                val apps = c.apps.loadApps()
                val protected = c.apps.freezeProtectedPackages()
                _ui.value = _ui.value.copy(apps = apps, freezeProtected = protected)
                loadedAt = android.os.SystemClock.elapsedRealtime()
            } finally {
                if (!reloadAgain) _ui.value = _ui.value.copy(loading = false)
            }
        }.also { job -> job.invokeOnCompletion { if (reloadAgain) viewModelScope.launch { reload() } } }
    }

    private suspend fun awaitLoads() {
        while (true) {
            val j = loadJob ?: return
            if (!j.isActive && !reloadAgain) return
            j.join()
            kotlinx.coroutines.yield() // let a queued reload start
        }
    }

    private var lastFull: Boolean? = null

    /**
     * The screen is shown, or Shizuku came or went. A mode change reloads (memory and CPU appear or vanish) and
     * drops the full-mode-only filter and sort, which basic mode could not undo; a plain revisit reloads only if stale.
     */
    fun onMode(full: Boolean) {
        val changed = lastFull != null && lastFull != full
        lastFull = full
        if (!full) _ui.value = _ui.value.copy(onlyRunning = false, sort = if (_ui.value.sort == AppSort.CPU) AppSort.MEMORY else _ui.value.sort)
        if (changed) reload() else reloadIfStale()
    }

    /** On return to the screen: skip if the list was loaded a moment ago (first show, quick tab switches). */
    fun reloadIfStale() {
        val waiting = awaitingCache
        if (waiting != null) {
            // Back from the system app page: reload now and see whether the cache went down.
            awaitingCache = null
            viewModelScope.launch {
                awaitLoads()
                reload()
                awaitLoads()
                val after = _ui.value.apps.firstOrNull { it.packageName == waiting.packageName }?.cacheBytes
                L.i("Apps", "cache of ${waiting.packageName}: ${waiting.cacheBytes} -> $after")
                if (app.mcleaner.core.policy.CacheCheck.notCleared(waiting.cacheBytes, after)) {
                    _ui.value = _ui.value.copy(cacheStuck = CacheStuck(waiting.packageName, waiting.label, after ?: 0, pageOpened = true))
                }
            }
            return
        }
        if (loadJob?.isActive == true) return // a load is running: it is fresh
        if (android.os.SystemClock.elapsedRealtime() - loadedAt > STALE_MS) reload()
    }

    fun setSort(sort: AppSort) {
        _ui.value = _ui.value.copy(sort = sort)
    }

    fun setQuery(q: String) {
        _ui.value = _ui.value.copy(query = q)
    }

    fun setOnlyRunning(on: Boolean) {
        _ui.value = _ui.value.copy(onlyRunning = on)
    }

    fun setHideSystem(on: Boolean) {
        _ui.value = _ui.value.copy(hideSystem = on)
    }

    fun consumeMessage() {
        _ui.value = _ui.value.copy(message = null)
    }

    fun canFreeze(app: AppInfo): Boolean {
        val protected = _ui.value.freezeProtected ?: return false
        return BoostPolicy.canFreeze(app, selfPackage, whitelist.value, protected)
    }

    fun canStop(app: AppInfo): Boolean = BoostPolicy.canStopManually(app, selfPackage)

    /** «Закрыть»: running now and allowed to be stopped by hand. */
    fun canClose(app: AppInfo): Boolean = BoostPolicy.canClose(app, selfPackage)

    fun stop(app: AppInfo) = act(app.packageName, tr("${app.label}: закрыто", "${app.label}: closed"), tr("${app.label}: не удалось закрыть", "${app.label}: could not close")) {
        c.shizuku.exec("am force-stop ${shellQuote(app.packageName)}").ok.also { ok ->
            if (ok) c.shizuku.removeTasks(listOf(app.packageName), c.apps.currentUser())
            c.apps.invalidateMemory()
        }
    }

    /**
     * Android 8+ refuses one app's internal cache to non-system callers. Then: clear its external cache
     * and hand over to the system app page ([openSystemPage]) where «Очистить кэш» works.
     */
    /** Set when the system app page was opened for the internal cache: checked when the user comes back. */
    private var awaitingCache: AppInfo? = null

    fun dismissCacheStuck() {
        _ui.value = _ui.value.copy(cacheStuck = null)
    }

    /** Waiting for the screen to open the system page for this app's internal cache. */
    private var pageFor: AppInfo? = null

    /** The Apps screen is on display; set and cleared by the screen. */
    private var screenShown = false

    fun screenShown() {
        screenShown = true
    }

    fun clearCache(app: AppInfo) {
        if (!start(app.packageName)) return
        viewModelScope.launch {
            try {
            val ok = runCatching { c.cacheCleaner.clearOne(app.packageName, c.apps.currentUser()) }.getOrDefault(false)
            L.i("Apps", "clear cache ${app.packageName}: internal ${if (ok) "cleared" else "refused"}")
            if (ok) {
                _ui.value = _ui.value.copy(message = tr("${app.label}: кэш очищен", "${app.label}: cache cleared"))
            } else {
                val ext = c.cacheCleaner.clearExternal(listOf(app.packageName), android.os.Environment.getExternalStorageDirectory().path)
                _ui.value = _ui.value.copy(
                    message = (if (ext.bytes > 0) tr("Внешний кэш очищен (${Formatters.bytes(ext.bytes)}). ", "External cache cleared (${Formatters.bytes(ext.bytes)}). ") else "") +
                        tr("Внутренний — в системной карточке: «Хранилище» → «Очистить кэш»", "Internal cache: Storage → Clear cache in the system page"),
                )
                if (screenShown) {
                    pageFor = app
                    _ui.value = _ui.value.copy(openDetails = app.packageName)
                }
            }
            reload()
            } finally {
                done(app.packageName)
            }
        }
    }

    /** The screen went away before opening the page: do not pop it open on the next visit. */
    fun cancelDetails() {
        screenShown = false
        pageFor = null
        _ui.value = _ui.value.copy(openDetails = null)
    }

    /** The screen opened (or could not open) the system page asked for in [AppsUi.openDetails]. */
    fun detailsOpened(pkg: String, opened: Boolean) {
        _ui.value = _ui.value.copy(openDetails = null)
        val app = pageFor?.takeIf { it.packageName == pkg } ?: return
        pageFor = null
        L.i("Apps", "system app page for $pkg: opened $opened, cache before ${app.cacheBytes}")
        if (opened) awaitingCache = app
        else _ui.value = _ui.value.copy(cacheStuck = CacheStuck(app.packageName, app.label, app.cacheBytes ?: 0, pageOpened = false))
    }

    /** False when an action for [pkg] is already running (a double tap). */
    private fun start(pkg: String): Boolean {
        if (pkg in _ui.value.busy) return false
        _ui.value = _ui.value.copy(busy = _ui.value.busy + pkg)
        return true
    }

    private fun done(pkg: String) {
        _ui.value = _ui.value.copy(busy = _ui.value.busy - pkg)
    }

    fun freeze(app: AppInfo) = act(app.packageName, tr("${app.label}: заморожено", "${app.label}: frozen"), tr("${app.label}: не удалось заморозить", "${app.label}: could not freeze")) {
        // Fresh values, not the cached UI state: the launcher or keyboard may have changed meanwhile.
        c.freezeManager.freeze(app, selfPackage, c.settings.current().whitelist, c.apps.freezeProtectedPackages())
    }

    /** «Разморозить» lifts the freeze only; [open] («Разморозить и открыть») also starts the app. */
    fun unfreeze(app: AppInfo, open: Boolean) {
        if (!start(app.packageName)) return
        viewModelScope.launch {
            val ok = try {
                runCatching { c.freezeManager.unfreeze(app.packageName) }.getOrDefault(false)
            } finally {
                done(app.packageName)
            }
            L.i("Apps", "unfreeze ${app.packageName}: $ok, open $open")
            if (ok) {
                if (open) openApp(app) else _ui.value = _ui.value.copy(unfrozen = app)
                reload()
            } else {
                _ui.value = _ui.value.copy(message = tr("${app.label}: не удалось разморозить", "${app.label}: could not unfreeze"))
            }
        }
    }

    fun openApp(app: AppInfo) {
        if (!SystemScreens.openApp(c.appContext, app.packageName)) {
            _ui.value = _ui.value.copy(message = tr("${app.label} включено, но у него нет экрана для открытия", "${app.label} is enabled but has no screen to open"))
        }
    }

    fun consumeUnfrozen() {
        _ui.value = _ui.value.copy(unfrozen = null)
    }

    fun setWhitelisted(app: AppInfo, on: Boolean) {
        viewModelScope.launch {
            c.settings.setWhitelisted(app.packageName, on)
            L.i("Apps", "whitelist ${if (on) "+" else "-"}${app.packageName}")
            _ui.value = _ui.value.copy(
                message = if (on) tr("${app.label}: в белом списке — «Ускорить» его не тронет", "${app.label}: whitelisted — Boost will not touch it")
                else tr("${app.label}: убрано из белого списка", "${app.label}: removed from the whitelist"),
            )
        }
    }

    suspend fun icon(pkg: String): ImageBitmap? = icons[pkg] ?: withContext(Dispatchers.IO) {
        runCatching {
            c.appContext.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
        }.getOrNull()?.also { icons[pkg] = it }
    }

    private fun act(pkg: String, ok: String, fail: String, block: suspend () -> Boolean) {
        if (!start(pkg)) return
        viewModelScope.launch {
            val success = try {
                runCatching { block() }.onFailure { L.e("Apps", "action failed: $fail", it) }.getOrDefault(false)
            } finally {
                done(pkg)
            }
            L.i("Apps", if (success) ok else fail)
            _ui.value = _ui.value.copy(message = if (success) ok else fail)
            if (success) reload()
        }
    }

    private companion object {
        const val STALE_MS = 3_000L
        const val DIAG_TIMEOUT_MS = 120_000L
    }
}
