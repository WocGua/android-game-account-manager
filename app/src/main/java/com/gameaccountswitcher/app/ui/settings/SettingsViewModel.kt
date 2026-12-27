package com.gameaccountswitcher.app.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gameaccountswitcher.app.data.AppDatabase
import com.gameaccountswitcher.app.root.RootAccountSwitcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 快照存储占用统计。 */
data class SnapshotUsage(
    val totalBytes: Long = 0L,
    val slotDirCount: Int = 0,
    val fileCount: Int = 0
)

/**
 * 设置页 ViewModel：Root 状态检测 / 重新申请、一键重置「今日已完成」、快照占用空间统计。
 */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val appContext: Application get() = getApplication()

    private val slotDao = AppDatabase.getInstance(app).accountSlotDao()
    private val switcher = RootAccountSwitcher(app)

    private val _rootGranted = MutableStateFlow<Boolean?>(null)
    val rootGranted: StateFlow<Boolean?> = _rootGranted.asStateFlow()

    private val _checkingRoot = MutableStateFlow(false)
    val checkingRoot: StateFlow<Boolean> = _checkingRoot.asStateFlow()

    private val _snapshotUsage = MutableStateFlow<SnapshotUsage?>(null)
    val snapshotUsage: StateFlow<SnapshotUsage?> = _snapshotUsage.asStateFlow()

    private val _calculatingUsage = MutableStateFlow(false)
    val calculatingUsage: StateFlow<Boolean> = _calculatingUsage.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private var rootCheckJob: Job? = null

    /** 检测 Root 状态；requestPermission=true 用于「重新申请权限」，会真正触发一次 su。 */
    fun checkRoot(requestPermission: Boolean = false) {
        rootCheckJob?.cancel()
        rootCheckJob = viewModelScope.launch {
            _checkingRoot.value = true
            _rootGranted.value = null
            try {
                _rootGranted.value = switcher.checkRoot(requestPermission)
            } catch (_: Throwable) {
                _rootGranted.value = false
            } finally {
                _checkingRoot.value = false
            }
        }
    }

    /** 遍历 filesDir/backups 统计快照占用总空间（IO 线程）。 */
    fun refreshSnapshotUsage() {
        if (_calculatingUsage.value) return
        viewModelScope.launch {
            _calculatingUsage.value = true
            try {
                _snapshotUsage.value = withContext(Dispatchers.IO) { calculateUsage() }
            } catch (_: Throwable) {
                _snapshotUsage.value = SnapshotUsage()
            } finally {
                _calculatingUsage.value = false
            }
        }
    }

    private fun calculateUsage(): SnapshotUsage {
        val root = File(appContext.filesDir, "backups")
        if (!root.exists()) return SnapshotUsage()
        var totalBytes = 0L
        var fileCount = 0
        try {
            root.walkTopDown().forEach { f ->
                if (f.isFile) {
                    totalBytes += f.length()
                    fileCount++
                }
            }
        } catch (_: Throwable) {
        }
        var slotDirs = 0
        root.listFiles()?.forEach { gameDir ->
            if (gameDir.isDirectory) {
                slotDirs += gameDir.listFiles()?.count { it.isDirectory } ?: 0
            }
        }
        return SnapshotUsage(totalBytes = totalBytes, slotDirCount = slotDirs, fileCount = fileCount)
    }

    /** 一键重置所有账号的「今日已完成」。 */
    fun resetAllDoneToday() {
        viewModelScope.launch {
            try {
                val count = slotDao.resetAllDoneToday()
                _messages.trySend(
                    if (count > 0) "已重置 $count 个账号的「今日已完成」" else "当前没有标记为已完成的账号"
                )
            } catch (t: Throwable) {
                _messages.trySend("重置失败：${t.message ?: t.javaClass.simpleName}")
            }
        }
    }
}