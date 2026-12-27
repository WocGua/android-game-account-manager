package com.gameaccountswitcher.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gameaccountswitcher.app.data.AccountSlot
import com.gameaccountswitcher.app.data.GameProfile
import com.gameaccountswitcher.app.ui.components.AppIcon
import com.gameaccountswitcher.app.ui.components.PillTag
import com.gameaccountswitcher.app.ui.components.RootStatusBadge
import com.gameaccountswitcher.app.ui.components.formatTimestamp

/**
 * 首页：账号切换台。
 *
 * 顶部：标题 + Root 状态小圆点；下方依次是游戏横向芯片、搜索框、分组筛选、账号卡片列表；
 * 右下角 FAB「保存当前账号」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onGoToGames: () -> Unit,
    compact: Boolean = false
) {
    val games by viewModel.games.collectAsStateWithLifecycle()
    val selectedGame by viewModel.selectedGame.collectAsStateWithLifecycle()
    val slots by viewModel.slots.collectAsStateWithLifecycle()
    val filteredSlots by viewModel.filteredSlots.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val groupFilter by viewModel.groupFilter.collectAsStateWithLifecycle()
    val rootGranted by viewModel.rootGranted.collectAsStateWithLifecycle()
    val busySlotId by viewModel.busySlotId.collectAsStateWithLifecycle()
    val savingNewSlot by viewModel.savingNewSlot.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    // 进入页面时检测 Root，并持续收集操作结果消息用 Snackbar 展示
    LaunchedEffect(Unit) {
        viewModel.refreshRoot()
        viewModel.messages.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = message, withDismissAction = true)
        }
    }

    // 分组被清空 / 重命名后，若当前筛选的分组已不存在则自动回到「全部」
    LaunchedEffect(groups, groupFilter) {
        val current = groupFilter
        if (current != null && current !in groups) {
            viewModel.setGroupFilter(null)
        }
    }

    var showSaveDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<AccountSlot?>(null) }
    var deleteTarget by remember { mutableStateOf<AccountSlot?>(null) }

    Scaffold(
        topBar = {
            if (!compact) {
                TopAppBar(
                    title = { Text(text = "账号切换台", style = MaterialTheme.typography.titleLarge) },
                    actions = {
                        RootStatusBadge(
                            granted = rootGranted,
                            modifier = Modifier.padding(end = 14.dp)
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        floatingActionButton = {
            if (!compact && selectedGame != null) {
                ExtendedFloatingActionButton(
                    onClick = { showSaveDialog = true },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("保存当前账号") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (compact) {
                CompactHomeHeader(
                    hasGame = selectedGame != null,
                    rootGranted = rootGranted,
                    onSave = { showSaveDialog = true }
                )
            }
            if (games.isEmpty()) {
                EmptyGamesHint(onGoToGames = onGoToGames, compact = compact)
            } else {
                if (!compact) {
                    Spacer(Modifier.height(4.dp))
                    GameChipsRow(
                        games = games,
                        selectedId = selectedGame?.id,
                        onSelect = { viewModel.selectGame(it) }
                    )
                    Spacer(Modifier.height(12.dp))

                    // 搜索框（按备注名搜索）
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { viewModel.setSearchQuery(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        placeholder = { Text("按备注名搜索") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空搜索")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                } else {
                    // 横屏：游戏芯片与紧凑搜索框同一行
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GameChipsRow(
                            games = games,
                            selectedId = selectedGame?.id,
                            onSelect = { viewModel.selectGame(it) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(end = 8.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        CompactSearchField(
                            value = searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            onClear = { viewModel.setSearchQuery("") },
                            modifier = Modifier.width(190.dp)
                        )
                    }
                }

                // 分组筛选标签（只有一个分组时不显示筛选行）
                if (groups.size > 1) {
                    Spacer(Modifier.height(if (compact) 2.dp else 8.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item(key = "__all__") {
                            FilterChip(
                                selected = groupFilter == null,
                                onClick = { viewModel.setGroupFilter(null) },
                                label = { Text("全部") }
                            )
                        }
                        items(groups, key = { it }) { group ->
                            FilterChip(
                                selected = groupFilter == group,
                                onClick = {
                                    viewModel.setGroupFilter(if (groupFilter == group) null else group)
                                },
                                label = { Text(group) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(if (compact) 2.dp else 6.dp))

                when {
                    slots.isEmpty() -> NoSlotsHint(gameName = selectedGame?.name.orEmpty(), compact = compact)
                    filteredSlots.isEmpty() -> NoMatchHint(compact = compact)
                    else -> LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = if (compact) 12.dp else 100.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
                    ) {
                        items(filteredSlots, key = { it.id }) { slot ->
                            AccountSlotCard(
                                slot = slot,
                                isActive = selectedGame?.activeSlotId == slot.id,
                                isBusy = busySlotId == slot.id,
                                anyBusy = busySlotId != null,
                                onSwitch = { viewModel.switchTo(slot) },
                                onToggleDone = { viewModel.toggleDoneToday(slot) },
                                onRename = { renameTarget = slot },
                                onOverwrite = { viewModel.overwriteSlotWithCurrent(slot) },
                                onDelete = { deleteTarget = slot }
                            )
                        }
                    }
                }
            }
        }
    }

    // ---------------- 对话框 ----------------

    if (showSaveDialog) {
        SaveSlotDialog(
            saving = savingNewSlot,
            onDismiss = { if (!savingNewSlot) showSaveDialog = false },
            onConfirm = { alias, group ->
                viewModel.saveCurrentAsNewSlot(alias, group) { ok ->
                    if (ok) showSaveDialog = false
                }
            }
        )
    }

    renameTarget?.let { slot ->
        RenameSlotDialog(
            slot = slot,
            onDismiss = { renameTarget = null },
            onConfirm = { alias, group ->
                viewModel.renameSlot(slot, alias, group)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { slot ->
        DeleteSlotDialog(
            slot = slot,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                viewModel.deleteSlot(slot)
                deleteTarget = null
            }
        )
    }
}

// =========================================================================
// 顶部游戏芯片
// =========================================================================

@Composable
private fun CompactHomeHeader(
    hasGame: Boolean,
    rootGranted: Boolean?,
    onSave: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 16.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = "账号切换台", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.weight(1f))
        if (hasGame) {
            Button(
                onClick = onSave,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("保存当前账号", style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.width(12.dp))
        }
        RootStatusBadge(granted = rootGranted)
    }
}

/** 横屏紧凑搜索框：比默认 OutlinedTextField 矮，节省纵向空间。 */
@Composable
private fun CompactSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = "按备注名搜索",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = onClear, modifier = Modifier.size(24.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "清空搜索",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun GameChipsRow(
    games: List<GameProfile>,
    selectedId: Long?,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp)
) {
    LazyRow(
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        items(games, key = { it.id }) { game ->
            val selected = game.id == selectedId
            val shape = RoundedCornerShape(50)
            val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
            val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(bg)
                    .border(1.dp, borderColor, shape)
                    .clickable { onSelect(game.id) }
                    .padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(packageName = game.packageName, size = 24.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = game.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// =========================================================================
// 账号卡片
// =========================================================================

@Composable
private fun AccountSlotCard(
    slot: AccountSlot,
    isActive: Boolean,
    isBusy: Boolean,
    anyBusy: Boolean,
    onSwitch: () -> Unit,
    onToggleDone: () -> Unit,
    onRename: () -> Unit,
    onOverwrite: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // 第一行：备注名 + 当前生效角标 + 更多菜单
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = slot.alias,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isActive) {
                    ActiveBadge()
                    Spacer(Modifier.width(4.dp))
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        enabled = !anyBusy,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "更多操作",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("重命名 / 编辑分组") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("重新覆盖保存当前账号到此槽位") },
                            leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOverwrite()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("删除槽位", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // 第二行：分组标签 + 上次使用时间
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillTag(
                    text = slot.groupName,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "上次使用：${formatTimestamp(slot.lastUsedTime)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(12.dp))

            // 第三行：今日已完成标签 + 主按钮「切换」
            Row(verticalAlignment = Alignment.CenterVertically) {
                DoneTodayToggle(
                    done = slot.isDoneToday,
                    enabled = !anyBusy,
                    onClick = onToggleDone
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = onSwitch,
                    enabled = !anyBusy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("处理中…")
                    } else {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isActive) "重新应用" else "切换")
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveBadge() {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onPrimary)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "当前生效",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary
        )
    }
}

@Composable
private fun DoneTodayToggle(done: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val bg = if (done) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (done) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val iconTint = if (done) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(text = "今日已完成", style = MaterialTheme.typography.labelMedium, color = fg)
    }
}

// =========================================================================
// 空状态提示
// =========================================================================

@Composable
private fun EmptyGamesHint(onGoToGames: () -> Unit, compact: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(if (compact) 12.dp else 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.SportsEsports,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(if (compact) 40.dp else 64.dp)
        )
        Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
        Text("还没有添加游戏", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "去「游戏管理」选择已安装的游戏，App 会自动识别账号数据，就可以开始切号了。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(if (compact) 10.dp else 18.dp))
        Button(
            onClick = onGoToGames,
            contentPadding = if (compact) PaddingValues(horizontal = 14.dp, vertical = 4.dp) else ButtonDefaults.ContentPadding
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("去添加游戏")
        }
    }
}

@Composable
private fun NoSlotsHint(gameName: String, compact: Boolean) {
    val title = if (gameName.isNotBlank()) "「$gameName」还没有账号槽位" else "还没有账号槽位"
    val desc = "在游戏里登录要保存的账号后回到这里，点${if (compact) "右上角" else "右下角"}「保存当前账号」创建第一个槽位。"
    if (compact) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.SportsEsports,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.SportsEsports,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(52.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun NoMatchHint(compact: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 16.dp else 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "没有匹配的账号",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// =========================================================================
// 对话框：保存当前账号 / 重命名 / 删除
// =========================================================================

@Composable
private fun SaveSlotDialog(
    saving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (alias: String, group: String) -> Unit
) {
    var alias by remember { mutableStateOf("") }
    var group by remember { mutableStateOf(AccountSlot.DEFAULT_GROUP_NAME) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !saving, dismissOnClickOutside = !saving),
        title = { Text("保存当前账号") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "把游戏当前登录账号的数据文件保存为一个新槽位，并设为当前生效。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = { Text("备注名") },
                    placeholder = { Text("例如：大号-主C") },
                    singleLine = true,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = group,
                    onValueChange = { group = it },
                    label = { Text("分组 / 区服") },
                    singleLine = true,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(alias, group) },
                enabled = !saving && alias.isNotBlank()
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("保存中…")
                } else {
                    Text("保存")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text("取消") }
        }
    )
}

@Composable
private fun RenameSlotDialog(
    slot: AccountSlot,
    onDismiss: () -> Unit,
    onConfirm: (alias: String, group: String) -> Unit
) {
    var alias by remember(slot.id) { mutableStateOf(slot.alias) }
    var group by remember(slot.id) { mutableStateOf(slot.groupName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重命名 / 编辑分组") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = { Text("备注名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = group,
                    onValueChange = { group = it },
                    label = { Text("分组 / 区服") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(alias, group) },
                enabled = alias.isNotBlank()
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun DeleteSlotDialog(
    slot: AccountSlot,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除槽位") },
        text = {
            Text("确定删除槽位「${slot.alias}」吗？\n对应的快照文件会一并删除，无法恢复。")
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) { Text("删除") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}