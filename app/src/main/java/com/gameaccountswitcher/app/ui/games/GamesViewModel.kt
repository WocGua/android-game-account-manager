package com.gameaccountswitcher.app.ui.games

import android.app.Application
import android.content.pm.ApplicationInfo
import android.database.sqlite.SQLiteConstraintException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gameaccountswitcher.app.data.AppDatabase
import com.gameaccountswitcher.app.data.GameProfile
import com.gameaccountswitcher.app.data.encodeTargetPathsJson
import com.gameaccountswitcher.app.root.AccountDetection
import com.gameaccountswitcher.app.root.AccountPathDetector
import com.gameaccountswitcher.app.root.FileEntry
import com.gameaccountswitcher.app.root.RootAccountSwitcher
import com.gameaccountswitcher.app.root.RootFileBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Collator
import java.util.Locale

/** 已安装应用信息（只保存轻量字段，图标由 UI 按需异步加载）。 */
data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

/**
 * 游戏管理页 ViewModel：游戏列表、已安装应用列表、保存/删除游戏、Root 目录枚举。
 */
class GamesViewModel(app: Application) : AndroidViewModel(app) {

    private val appContext: Application get() = getApplication()

    private val db: AppDatabase = AppDatabase.getInstance(app)
    private val gameDao = db.gameProfileDao()
    private val slotDao = db.accountSlotDao()
    private val switcher = RootAccountSwitcher(app)

    /** 已添加的游戏列表。 */
    val games: StateFlow<List<GameProfile>> = gameDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 每个游戏的槽位数量（gameId -> count）。 */
    val slotCounts: StateFlow<Map<Long, Int>> = slotDao.observeAll()
        .map { list -> list.groupingBy { it.gameId }.eachCount() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _loadingApps = MutableStateFlow(false)
    val loadingApps: StateFlow<Boolean> = _loadingApps.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    /**
     * 读取已安装的第三方应用（排除自身与系统应用），按应用名中文排序。
     * 已在 IO 线程读取 PackageManager。
     */
    fun loadInstalledApps(force: Boolean = false) {
        if (_loadingApps.value) return
        if (!force && _installedApps.value.isNotEmpty()) return
        viewModelScope.launch {
            _loadingApps.value = true
            try {
                _installedApps.value = withContext(Dispatchers.IO) { queryInstalledApps() }
            } catch (_: Throwable) {
                _installedApps.value = emptyList()
            } finally {
                _loadingApps.value = false
            }
        }
    }

    private fun queryInstalledApps(): List<InstalledAppInfo> {
        val pm = appContext.packageManager
        val collator = Collator.getInstance(Locale.CHINA)
        return pm.getInstalledApplications(0)
            .asSequence()
            .filter { it.packageName != appContext.packageName }
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .map { info ->
                val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrNull().orEmpty()
                InstalledAppInfo(label = label.ifBlank { info.packageName }, packageName = info.packageName)
            }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
            .toList()
    }

    /**
     * 新增或更新游戏配置。
     * @param editing null 表示新增，否则为要更新的原记录
     * @param onResult 主线程回调：(是否成功, 失败原因)
     */
    fun saveGame(
        editing: GameProfile?,
        name: String,
        packageName: String,
        targetPaths: List<String>,
        backupBeforeSwitch: Boolean,
        clearCache: Boolean,
        autoLaunch: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        val trimmedName = name.trim()
        val trimmedPkg = packageName.trim()
        if (trimmedName.isEmpty()) {
            onResult(false, "请输入游戏名称")
            return
        }
        if (trimmedPkg.isEmpty()) {
            onResult(false, "请输入游戏包名")
            return
        }
        viewModelScope.launch {
            val json = encodeTargetPathsJson(targetPaths)
            try {
                if (editing == null) {
                    gameDao.insert(
                        GameProfile(
                            name = trimmedName,
                            packageName = trimmedPkg,
                            targetPathsJson = json,
                            backupBeforeSwitch = backupBeforeSwitch,
                            clearCache = clearCache,
                            autoLaunch = autoLaunch
                        )
                    )
                } else {
                    gameDao.update(
                        editing.copy(
                            name = trimmedName,
                            packageName = trimmedPkg,
                            targetPathsJson = json,
                            backupBeforeSwitch = backupBeforeSwitch,
                            clearCache = clearCache,
                            autoLaunch = autoLaunch
                        )
                    )
                }
                _messages.trySend("已保存「$trimmedName」")
                onResult(true, "")
            } catch (_: SQLiteConstraintException) {
                onResult(false, "包名 $trimmedPkg 已存在，不能重复添加")
            } catch (t: Throwable) {
                onResult(false, "保存失败：${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    /** 删除游戏：Room 外键 CASCADE 会级联删除其槽位；同时清理该游戏的快照目录。 */
    fun deleteGame(game: GameProfile) {
        viewModelScope.launch {
            try {
                val slotCount = slotDao.countByGame(game.id)
                gameDao.delete(game)
                withContext(Dispatchers.IO) {
                    // 快照目录属主是 root，需走 root 的 rm -rf 才能删掉
                    val backupsRoot = File(appContext.filesDir, "backups")
                    val gameDir = File(backupsRoot, game.id.toString())
                    switcher.deleteBackupsDir(gameDir, backupsRoot)
                }
                _messages.trySend("已删除「${game.name}」及 $slotCount 个槽位快照")
            } catch (t: Throwable) {
                _messages.trySend("删除失败：${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    /** 通过 Root 列出目录内容（供 Root 文件浏览器弹窗调用）。 */
    suspend fun listDirectory(path: String): Result<List<FileEntry>> = RootFileBrowser.listDirectory(path)

    /** 自动识别指定应用的账号数据路径（只读 Root 扫描，不改动任何游戏文件）。 */
    suspend fun detectAccountPaths(packageName: String): AccountDetection =
        AccountPathDetector.detect(packageName)
}