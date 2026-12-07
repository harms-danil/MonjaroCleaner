package app.mcleaner.ui.autostart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mcleaner.AppContainer
import app.mcleaner.core.autostart.AutostartApp
import app.mcleaner.core.autostart.AutostartPolicy
import app.mcleaner.core.autostart.StartReason
import app.mcleaner.core.i18n.tr
import app.mcleaner.core.log.L
import app.mcleaner.ui.common.SystemScreens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AutostartUi(
    val loading: Boolean = true,
    val apps: List<AutostartApp> = emptyList(),
    val reasons: Map<String, StartReason> = emptyMap(),
    val logCoversBoot: Boolean = false,
    val showSystem: Boolean = false,
    /** Package → label, for «открыто: MConfig+». */
    val labels: Map<String, String> = emptyMap(),
    /** How MCleaner itself started in this boot (null: opened by hand). */
    val selfTrigger: String? = null,
    val message: String? = null,
    /** Just allowed again: offer «Открыть» so it starts with the next boot. */
    val allowed: AutostartApp? = null,
)

class AutostartViewModel(private val c: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(AutostartUi())
    val ui: StateFlow<AutostartUi> = _ui.asStateFlow()
    val settings = c.settings.settings
    val shizuku = c.shizuku.state
    val selfPackage: String = c.appContext.packageName

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true)
            val snap = c.autostart.snapshot()
            val labels = c.apps.installedApps().associate { it.packageName to it.label }
            val st = c.startup
            val self = st.lastTrigger.takeIf { st.lastStartedBoot != null && st.lastStartedBoot == st.bootCount() }
            _ui.value = _ui.value.copy(
                loading = false,
                apps = snap.apps,
                reasons = snap.reasons,
                logCoversBoot = snap.logCoversBoot,
                labels = labels,
                selfTrigger = self,
            )
        }
    }

    fun setShowSystem(on: Boolean) {
        _ui.value = _ui.value.copy(showSystem = on)
    }

    fun canToggle(app: AutostartApp) = AutostartPolicy.canToggle(app, selfPackage)

    /** Off: keep the app stopped (now, and again after each start of the unit). On: forget it; opening it re-arms. */
    fun setAutostart(app: AutostartApp, on: Boolean) {
        viewModelScope.launch {
            c.settings.setNoAutostart(app.packageName, !on)
            L.i("Autostart", "${app.packageName}: autostart ${if (on) "allowed" else "off"}")
            if (on) {
                _ui.value = _ui.value.copy(allowed = app.takeIf { it.stopped })
                if (!app.stopped) _ui.value = _ui.value.copy(message = tr("${app.label}: запустится при следующем включении", "${app.label}: will start with the next boot"))
            } else {
                val stopped = c.autostart.keepFromStarting(app.packageName)
                _ui.value = _ui.value.copy(
                    message = if (stopped) tr("${app.label}: не будет запускаться при включении", "${app.label}: will not start with the unit")
                    else tr("${app.label} сейчас работает — остановлю после следующего включения", "${app.label} is in use now — it will be stopped after the next start"),
                )
            }
            refresh()
        }
    }

    /** Opening clears the stopped mark: the app starts with the unit again. */
    fun open(app: AutostartApp) {
        if (!SystemScreens.openApp(c.appContext, app.packageName)) {
            _ui.value = _ui.value.copy(message = tr("${app.label}: нет экрана для открытия", "${app.label}: no screen to open"))
        }
    }

    fun consumeMessage() {
        _ui.value = _ui.value.copy(message = null)
    }

    fun consumeAllowed() {
        _ui.value = _ui.value.copy(allowed = null)
    }
}
