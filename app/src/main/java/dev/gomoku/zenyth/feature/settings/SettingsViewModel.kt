package dev.gomoku.zenyth.feature.settings

import dev.gomoku.zenyth.core.model.EngineTarget
import dev.gomoku.zenyth.core.model.EngineEndpoint
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.DesktopSettings
import dev.gomoku.zenyth.core.model.LocalEngineProfile
import dev.gomoku.zenyth.core.model.MemoryTier
import dev.gomoku.zenyth.core.model.SettingCategory
import dev.gomoku.zenyth.core.model.SettingEditor
import dev.gomoku.zenyth.core.model.SettingsFile
import dev.gomoku.zenyth.data.engine.DebugLogWriter
import dev.gomoku.zenyth.data.engine.LocalEngineInstaller
import dev.gomoku.zenyth.data.library.AttachedDbStore
import dev.gomoku.zenyth.data.prefs.EndpointStore
import dev.gomoku.zenyth.data.prefs.LocalEngineStore
import dev.gomoku.zenyth.data.settings.SettingsFileIo
import dev.gomoku.zenyth.domain.repository.AppearanceRepository
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val engine: EngineRepository,
    private val appearance: AppearanceRepository,
    private val fileIo: SettingsFileIo,
    private val debugLog: DebugLogWriter,
    private val localEngineStore: LocalEngineStore,
    private val endpointStore: EndpointStore,
    localEngine: LocalEngineInstaller,
    attachedDb: AttachedDbStore,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _state.asStateFlow()

    /** Which desktop file the pending SAF pick refers to. */
    var pendingFile: SettingsFile = SettingsFile.MAIN
        private set

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { s -> _state.update { it.copy(settings = s) } }
        }
        viewModelScope.launch {
            engine.capabilities.collect { c -> _state.update { it.copy(capabilities = c) } }
        }
        viewModelScope.launch {
            engine.state.collect { s -> _state.update { it.copy(connected = s.isLive) } }
        }
        viewModelScope.launch {
            appearance.source.collect { src -> _state.update { it.copy(appearanceSource = src) } }
        }
        viewModelScope.launch {
            localEngineStore.profile.collect { p -> _state.update { it.copy(localProfile = p) } }
        }
        viewModelScope.launch {
            endpointStore.localMode.collect { on -> _state.update { it.copy(localMode = on) } }
        }
        viewModelScope.launch {
            endpointStore.serverEnabled.collect { on -> _state.update { it.copy(serverEnabled = on) } }
        }
        viewModelScope.launch {
            endpointStore.endpoint.collect { e -> _state.update { it.copy(endpoint = e) } }
        }
        viewModelScope.launch {
            val title = runCatching { attachedDb.attachedTitle() }.getOrNull()
            _state.update { it.copy(localDbTitle = title) }
        }
        // Where the device's own database ends up. Worth showing: it is the one
        // file of this app's the user might want to pull off the phone, and it
        // is nowhere a file manager will stumble on it. Since the library (L5-4)
        // that is the attached entry; the old `engine/rapfi.db` until it moves in.
        val localDb = attachedDb.enginePath()?.let { File(it) } ?: File(localEngine.engineDir, LOCAL_DB_NAME)
        _state.update {
            it.copy(
                localDbPath = localDb.path,
                threadChoices = LocalEngineProfile.threadChoices(localEngineStore.defaults.threads),
            )
        }
        viewModelScope.launch {
            localEngineStore.memoryCapMb.collect { cap -> _state.update { it.copy(memoryCapMb = cap) } }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val db = localDb
            // The engine journals saves into `<db>.journal` (DB6) until it folds them in.
            val journal = File(db.path + ".journal")
            val bytes = db.takeIf { it.isFile }?.let { it.length() + journal.length() }
            val warn = MemoryTier.databaseWarnBytes(localEngineStore.totalRamMb)
            _state.update { it.copy(localDbBytes = bytes, localDbWarnBytes = warn) }
        }
        viewModelScope.launch { refreshDebugLogSize() }
    }

    fun onLocalThreads(value: Int) = editLocal { it.copy(threadNum = value) }

    /** A table size picked by the user also lifts the phone's own ceiling (T3). */
    fun onLocalHash(value: Int) {
        editLocal { it.copy(hashSizeMb = value) }
        viewModelScope.launch { localEngineStore.clearMemoryCap() }
    }

    fun onLocalDatabase(on: Boolean) = editLocal { it.copy(useDatabase = on) }

    /**
     * Offer the server engine, or stop offering it. Turning it off also points
     * the app back at the on-device engine — there is no server chip to come
     * back through once it is hidden.
     */
    fun onServerEnabled(on: Boolean) {
        viewModelScope.launch { endpointStore.setServerEnabled(on) }
    }

    /**
     * The on-device engine or the server (L5-5: chosen here, not on the engine
     * tab). Only while nothing is connected — swapping engines mid-session would
     * leave the board talking to the wrong one; the screen greys it out then.
     */
    fun onLocalMode(local: Boolean) {
        if (_state.value.connected) return
        val endpoint = _state.value.endpoint
        viewModelScope.launch {
            endpointStore.save(if (local) EngineTarget.Local else EngineTarget.Remote(endpoint), endpoint)
        }
    }

    /**
     * The server address as typed — kept even while the on-device engine is
     * chosen: picking local is not a decision to forget the server. A port
     * that does not read as one keeps the old.
     */
    fun onEndpoint(host: String, port: String) {
        val now = _state.value
        val endpoint = EngineEndpoint(
            host = host.trim(),
            port = port.filter(Char::isDigit).take(5).toIntOrNull()?.takeIf { it in 1..65535 } ?: now.endpoint.port,
        )
        if (endpoint == now.endpoint) return
        viewModelScope.launch {
            endpointStore.save(if (now.localMode) EngineTarget.Local else EngineTarget.Remote(endpoint), endpoint)
        }
    }

    /**
     * Saved rather than held: the repository watches the store, so a change
     * reaches a *running* on-device engine the same way a desktop setting does.
     */
    private fun editLocal(edit: (LocalEngineProfile) -> LocalEngineProfile) {
        viewModelScope.launch { localEngineStore.save(edit(_state.value.localProfile)) }
    }

    private suspend fun refreshDebugLogSize() {
        val bytes = debugLog.size()
        _state.update { it.copy(debugLogBytes = bytes) }
    }

    fun onExportDebugLog(target: Uri) {
        viewModelScope.launch {
            val result = runCatching { debugLog.export(target) }
            _state.update {
                it.copy(
                    message = result.fold(
                        onSuccess = { n -> tr("디버그 로그 ${n / 1024}KB 를 내보냈습니다", "Exported ${n / 1024}KB of debug log", "已导出调试日志 ${n / 1024}KB", "デバッグログ ${n / 1024}KB を書き出しました") },
                        onFailure = { e -> tr("내보내기 실패: ${e.message}", "Export failed: ${e.message}", "导出失败: ${e.message}", "書き出せませんでした: ${e.message}") },
                    ),
                )
            }
        }
    }

    fun onClearDebugLog() {
        viewModelScope.launch {
            debugLog.clear()
            refreshDebugLogSize()
            _state.update { it.copy(message = tr("디버그 로그를 지웠습니다", "Debug log cleared", "已清除调试日志", "デバッグログを消去しました")) }
        }
    }

    fun onQuery(text: String) = _state.update { it.copy(query = text) }

    fun onCategory(category: SettingCategory?) = _state.update { it.copy(category = category) }

    fun onAdvanced(on: Boolean) = _state.update { it.copy(advanced = on) }

    /**
     * Commit one setting. Numbers are first clamped to the *engine-reported*
     * maximum where there is one (threads, hash), because the spec range only
     * knows the protocol limit — asking for more threads than the server has
     * would silently do nothing useful.
     */
    fun onValue(id: String, raw: String) {
        val spec = DesktopSettings.spec(id)
        val editor = spec?.let { _state.value.editorFor(it) }
        val value = if (editor is SettingEditor.Number) {
            raw.trim().toLongOrNull()?.coerceIn(editor.min, editor.max)?.toString() ?: raw
        } else {
            raw
        }
        viewModelScope.launch { settingsRepository.set(id, value) }
    }

    fun onReset() {
        viewModelScope.launch {
            settingsRepository.resetToDefaults()
            _state.update { it.copy(message = tr("설정을 PC 기본값으로 되돌렸습니다", "Settings are back to the PC defaults", "设置已恢复为 PC 默认值", "設定を PC の初期値に戻しました")) }
        }
    }

    fun prepare(file: SettingsFile) {
        pendingFile = file
    }

    fun onExport(uri: Uri?) {
        val target = uri ?: return
        val file = pendingFile
        viewModelScope.launch {
            val result = runCatching { fileIo.write(target, settingsRepository.export(file)) }
            _state.update {
                it.copy(
                    message = result.fold(
                        onSuccess = { tr("${file.fileName} ${file.lineCount}줄을 내보냈습니다", "Exported ${file.lineCount} lines to ${file.fileName}", "已导出 ${file.fileName} 共 ${file.lineCount} 行", "${file.fileName} を ${file.lineCount}行書き出しました") },
                        onFailure = { e -> tr("내보내기 실패: ${e.message}", "Export failed: ${e.message}", "导出失败: ${e.message}", "書き出せませんでした: ${e.message}") },
                    ),
                )
            }
        }
    }

    fun onImport(uri: Uri?) {
        val source = uri ?: return
        val file = pendingFile
        viewModelScope.launch {
            val result = runCatching {
                settingsRepository.import(fileIo.read(source), file)
            }
            _state.update {
                it.copy(
                    message = result.fold(
                        onSuccess = { n -> tr("${file.fileName} ${n}줄을 불러왔습니다", "Read ${n} lines from ${file.fileName}", "已从 ${file.fileName} 读取 ${n} 行", "${file.fileName} を ${n}行読み込みました") },
                        onFailure = { e -> tr("불러오기 실패: ${e.message}", "Import failed: ${e.message}", "导入失败: ${e.message}", "読み込めませんでした: ${e.message}") },
                    ),
                )
            }
        }
    }

    /**
     * Read `function/` and `language/` out of a picked Yixin folder. The language
     * index is the user's own `language` setting, so the labels arrive in the
     * language they already chose (main.c:14278 defaults it to Korean).
     */
    fun onImportAppearance(tree: Uri) {
        viewModelScope.launch {
            val index = settingsRepository.settings.value.language
            val result = appearance.importFrom(tree, index)
            _state.update {
                it.copy(
                    message = result.fold(
                        onSuccess = { text -> text },
                        onFailure = { e -> tr("불러오기 실패: ${e.message}", "Import failed: ${e.message}", "导入失败: ${e.message}", "読み込めませんでした: ${e.message}") },
                    ),
                )
            }
        }
    }

    fun onResetAppearance() {
        viewModelScope.launch {
            appearance.reset()
            _state.update { it.copy(message = tr("툴바·핫키·언어를 기본값으로 되돌렸습니다", "Toolbar, hotkeys and language are back to their defaults", "工具栏、快捷键和语言已恢复默认", "ツールバー・ホットキー・言語を初期値に戻しました")) }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private companion object {
        /** `[database] url` in the generated config, resolved against the engine's cwd. */
        const val LOCAL_DB_NAME = "rapfi.db"
    }
}
