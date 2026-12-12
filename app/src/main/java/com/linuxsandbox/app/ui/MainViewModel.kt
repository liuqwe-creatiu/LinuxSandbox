package com.linuxsandbox.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linuxsandbox.app.sandbox.FailureKind
import com.linuxsandbox.app.sandbox.InstallException
import com.linuxsandbox.app.sandbox.InstallProgress
import com.linuxsandbox.app.sandbox.ProotLauncher
import com.linuxsandbox.app.sandbox.ResumeInfo
import com.linuxsandbox.app.sandbox.RootfsInstaller
import com.linuxsandbox.app.sandbox.SandboxPaths
import com.linuxsandbox.app.sandbox.StorageReport
import com.linuxsandbox.app.terminal.TerminalSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface UiState {
    data object Idle : UiState
    data class Installing(val progress: InstallProgress) : UiState
    data class Failed(
        val kind: FailureKind,
        val message: String,
        val storage: StorageReport?,
        val resume: ResumeInfo?,
    ) : UiState
    data object Ready : UiState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    val paths = SandboxPaths(app)
    private val installer = RootfsInstaller(app, paths)

    private val _state = MutableStateFlow<UiState>(UiState.Idle)
    val state: StateFlow<UiState> = _state

    var session: TerminalSession? = null
        private set

    private var installJob: Job? = null

    /** 已初始化 → 直接进终端；否则开始（或从断点继续）初始化 */
    fun begin() {
        val s = _state.value
        if (s is UiState.Installing || s is UiState.Ready || s is UiState.Failed) return
        if (paths.isInitialized()) startTerminal() else install()
    }

    /** 开始或从断点继续 */
    fun install() {
        if (installJob?.isActive == true) return
        installJob = viewModelScope.launch {
            _state.value = UiState.Installing(
                InstallProgress(com.linuxsandbox.app.sandbox.InstallStage.CHECK_STORAGE, "准备中…")
            )
            try {
                installer.install { p -> _state.value = UiState.Installing(p) }
                startTerminal()
            } catch (e: CancellationException) {
                _state.value = UiState.Failed(
                    FailureKind.CANCELLED, "已暂停。下载进度已保存，点击“继续”从断点恢复。",
                    null, installer.resumeInfo(),
                )
            } catch (e: InstallException) {
                _state.value = UiState.Failed(e.kind, e.message ?: "", e.storage, installer.resumeInfo())
            } catch (e: Exception) {
                _state.value = UiState.Failed(FailureKind.UNKNOWN, e.message ?: e.toString(), null, installer.resumeInfo())
            }
        }
    }

    /** 暂停下载（保留进度） */
    fun pause() {
        installJob?.cancel()
    }

    /** 重新检测存储空间：够了就继续安装 */
    fun recheckStorage() {
        val r = installer.checkStorage()
        if (r.enough) install()
        else _state.value = UiState.Failed(
            FailureKind.INSUFFICIENT_STORAGE,
            "仍然空间不足：可用 ${com.linuxsandbox.app.sandbox.formatBytes(r.availableBytes)}，" +
                "至少需要 ${com.linuxsandbox.app.sandbox.formatBytes(r.requiredBytes)}。",
            r, installer.resumeInfo(),
        )
    }

    /** 清除所有中间文件后从头开始 */
    fun cleanAndRestart() {
        viewModelScope.launch {
            installJob?.cancel()
            installJob?.join()
            installer.clean()
            install()
        }
    }

    fun reinstall() {
        session?.destroy()
        session = null
        installer.clean()
        _state.value = UiState.Idle
        install()
    }

    private fun startTerminal() {
        paths.prepareRuntimeDirs()
        val s = session ?: TerminalSession(ProotLauncher(paths)).also { session = it }
        s.start()
        _state.value = UiState.Ready
    }

    override fun onCleared() {
        session?.destroy()
        super.onCleared()
    }
}
