package com.gameaccountswitcher.app.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gameaccountswitcher.app.data.AccountSlot
import com.gameaccountswitcher.app.data.AccountSlotDao
import com.gameaccountswitcher.app.data.AppDatabase
import com.gameaccountswitcher.app.data.GameProfile
import com.gameaccountswitcher.app.data.GameProfileDao
import com.gameaccountswitcher.app.root.LaunchAfterSwitchException
import com.gameaccountswitcher.app.root.RootAccountSwitcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 首页「账号切换台」的 ViewModel：
 * 负责游戏选择、槽位列表筛选、Root 状态、切换 / 保存 / 覆盖 / 重命名 / 删除等操作。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val appContext: Application get() = getApplication()

    private val db: AppDatabase = AppDatabase.getInstance(app)
    private val gameDao: GameProfileDao = db.gameProfileDao()
    private val slotDao: AccountSlotDao = db.accountSlotDao()
    private val switcher = RootAccountSwitcher(app)

    // ---------------- 游戏与槽位 ----------------

    val games: StateFlow<List<GameProfile>> = gameDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedGameId = MutableStateFlow<Long?>(null)
    val selectedGameId: StateFlow<Long?> = _selectedGameId.asStateFlow()

    /** 当前选中的游戏；未手动选择或选中的游戏被删除时回退到列表第一个。 */
    val selectedGame: StateFlow<GameProfile?> = combine(games, _selectedGameId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 当前选中游戏的全部账号槽位（随数据库变化自动刷新）。 */
    val slots: StateFlow<List<AccountSlot>> = selectedGame
        .flatMapLatest { game ->
            if (game == null) flowOf(emptyList()) else slotDao.observeByGame(game.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---------------- 搜索与分组筛选 ----------------

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _groupFilter = MutableStateFlow<String?>(null)
    val groupFilter: StateFlow<String?> = _groupFilter.asStateFlow()

    /** 当前游戏下出现过的分组（去重，保持出现顺序）。 */
    val groups: StateFlow<List<String>> = slots
        .map { list -> list.map { it.groupName }.distinct() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 应用「备注名搜索 + 分组筛选」后的槽位列表。 */
    val filteredSlots: StateFlow<List<AccountSlot>> =
        combine(slots, _searchQuery, _groupFilter) { list, query, group ->
            val q = query.trim()
            list.filter { slot ->
                (q.isEmpty() || slot.alias.contains(q, ignoreCase = true)) &&
                    (group == null || slot.groupName == group)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---------------- Root 状态 / 操作中状态 ----------------

    private val _rootGranted = MutableStateFlow<Boolean?>(null)
    val rootGranted: StateFlow<Boolean?> = _rootGranted.asStateFlow()

    /** 正在执行切换 / 覆盖保存的槽位 ID；null 表示空闲。 */
    private val _busySlotId = MutableStateFlow<Long?>(null)
    val busySlotId: StateFlow<Long?> = _busySlotId.asStateFlow()

    private val _savingNewSlot = MutableStateFlow(false)
    val savingNewSlot: StateFlow<Boolean> = _savingNewSlot.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private var rootCheckJob: Job? = null

    // ---------------- Root 状态 ----------------

    /** 重新检测 Root；requestPermission=true 时会真正执行一次 su（用于重新申请权限）。 */
    fun refreshRoot(requestPermission: Boolean = false) {
        rootCheckJob?.cancel()
        rootCheckJob = viewModelScope.launch {
            _rootGranted.value = null
            _rootGranted.value = switcher.checkRoot(requestPermission)
        }
    }

    // ---------------- 选择 / 筛选 ----------------

    fun selectGame(gameId: Long) {
        if (_selectedGameId.value != gameId) {
            _selectedGameId.value = gameId
            _groupFilter.value = null
            _searchQuery.value = ""
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setGroupFilter(group: String?) {
        _groupFilter.value = group
    }

    // ---------------- 今日已完成 ----------------

    fun toggleDoneToday(slot: AccountSlot) {
        viewModelScope.launch {
            try {
                slotDao.setDoneToday(slot.id, !slot.isDoneToday)
            } catch (t: Throwable) {
                _messages.trySend("更新失败：${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    // ---------------- 切换账号（核心） ----------------

    fun switchTo(slot: AccountSlot) {
        if (_busySlotId.value != null) return
        val game = selectedGame.value
        if (game == null) {
            _messages.trySend("请先添加游戏")
            return
        }
        viewModelScope.launch {
            _busySlotId.value = slot.id
            try {
                val activeSlot = game.activeSlotId?.let { slotDao.getById(it) }
                val result = switcher.switchAccount(game, slot, activeSlot)
                val error = result.exceptionOrNull()
                // 文件已切换成功（仅自动启动失败）时也要提交数据库状态，保证 activeSlotId 与设备上的文件一致
                val applied = result.isSuccess || error is LaunchAfterSwitchException
                if (applied) {
                    val now = System.currentTimeMillis()
                    gameDao.updateActiveSlot(game.id, slot.id)
                    slotDao.updateLastUsedTime(slot.id, now)
                    if (result.isSuccess) {
                        _messages.trySend("已切换到「${slot.alias}」" + if (game.autoLaunch) "，正在启动游戏…" else "")
                    } else {
                        _messages.trySend(error?.message ?: "账号已切换，但自动启动游戏失败")
                    }
                } else {
                    _messages.trySend("切换失败：${error?.message ?: "未知错误"}")
                }
            } catch (t: Throwable) {
                _messages.trySend("切换失败：${t.message ?: t.javaClass.simpleName}")
            } finally {
                _busySlotId.value = null
            }
        }
    }

    // ---------------- 保存当前账号为新槽位（FAB） ----------------

    /**
     * 把设备上当前登录的账号文件保存为一个新槽位，并把它设为当前生效槽位。
     * @param onFinished 在主线程回调：true=保存成功，false=失败或被跳过
     */
    fun saveCurrentAsNewSlot(alias: String, groupName: String, onFinished: (Boolean) -> Unit = {}) {
        if (_savingNewSlot.value) return
        val game = selectedGame.value
        if (game == null) {
            _messages.trySend("请先添加游戏")
            onFinished(false)
            return
        }
        val trimmedAlias = alias.trim()
        if (trimmedAlias.isEmpty()) {
            onFinished(false)
            return
        }
        val group = groupName.trim().ifEmpty { AccountSlot.DEFAULT_GROUP_NAME }
        _savingNewSlot.value = true
        viewModelScope.launch {
            var createdSlotId: Long? = null
            try {
                val newSlotId = slotDao.insert(AccountSlot(gameId = game.id, alias = trimmedAlias, groupName = group))
                createdSlotId = newSlotId
                val backupDir = snapshotDirFor(game.id, newSlotId).absolutePath
                val result = switcher.saveAccount(game, backupDir)
                if (result.isSuccess) {
                    slotDao.updateBackupDir(newSlotId, backupDir)
                    slotDao.updateLastUsedTime(newSlotId, System.currentTimeMillis())
                    gameDao.updateActiveSlot(game.id, newSlotId)
                    _messages.trySend("已保存当前账号到「$trimmedAlias」")
                    onFinished(true)
                } else {
                    // 保存失败：撤销刚插入的槽位记录
                    slotDao.getById(newSlotId)?.let { slotDao.delete(it) }
                    _messages.trySend("保存失败：${result.exceptionOrNull()?.message ?: "未知错误"}")
                    onFinished(false)
                }
            } catch (t: Throwable) {
                val id = createdSlotId
                if (id != null && id > 0L) {
                    runCatching { slotDao.getById(id)?.let { slotDao.delete(it) } }
                }
                _messages.trySend("保存失败：${t.message ?: t.javaClass.simpleName}")
                onFinished(false)
            } finally {
                _savingNewSlot.value = false
            }
        }
    }

    // ---------------- 重新覆盖保存当前账号到此槽位 ----------------

    fun overwriteSlotWithCurrent(slot: AccountSlot) {
        if (_busySlotId.value != null) return
        val game = selectedGame.value ?: return
        viewModelScope.launch {
            _busySlotId.value = slot.id
            try {
                val dir = slot.backupDir.ifBlank { snapshotDirFor(game.id, slot.id).absolutePath }
                val result = switcher.saveAccount(game, dir)
                if (result.isSuccess) {
                    slotDao.updateBackupDir(slot.id, dir)
                    slotDao.updateLastUsedTime(slot.id, System.currentTimeMillis())
                    gameDao.updateActiveSlot(game.id, slot.id)
                    _messages.trySend("已用当前账号覆盖「${slot.alias}」的快照")
                } else {
                    _messages.trySend("覆盖保存失败：${result.exceptionOrNull()?.message ?: "未知错误"}")
                }
            } catch (t: Throwable) {
                _messages.trySend("覆盖保存失败：${t.message ?: t.javaClass.simpleName}")
            } finally {
                _busySlotId.value = null
            }
        }
    }

    // ---------------- 重命名 / 编辑分组 ----------------

    fun renameSlot(slot: AccountSlot, newAlias: String, newGroup: String) {
        val alias = newAlias.trim()
        if (alias.isEmpty()) return
        val group = newGroup.trim().ifEmpty { AccountSlot.DEFAULT_GROUP_NAME }
        viewModelScope.launch {
            try {
                slotDao.updateAliasAndGroup(slot.id, alias, group)
                _messages.trySend("已更新「$alias」")
            } catch (t: Throwable) {
                _messages.trySend("更新失败：${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    // ---------------- 删除槽位 ----------------

    fun deleteSlot(slot: AccountSlot) {
        val game = selectedGame.value ?: return
        viewModelScope.launch {
            try {
                slotDao.delete(slot)
                if (game.activeSlotId == slot.id) {
                    gameDao.updateActiveSlot(game.id, null)
                }
                // 删除对应的快照目录（仅限 App 私有 backups 目录内；快照目录属主是 root，需走 root 的 rm -rf）
                withContext(Dispatchers.IO) {
                    val dir = if (slot.backupDir.isNotBlank()) File(slot.backupDir) else snapshotDirFor(game.id, slot.id)
                    switcher.deleteBackupsDir(dir, backupsRootDir())
                }
                _messages.trySend("已删除槽位「${slot.alias}」")
            } catch (t: Throwable) {
                _messages.trySend("删除失败：${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    // ---------------- 工具 ----------------

    private fun backupsRootDir(): File = File(appContext.filesDir, "backups")

    private fun snapshotDirFor(gameId: Long, slotId: Long): File =
        File(backupsRootDir(), "$gameId/$slotId")
}