package com.gameaccountswitcher.app.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gameaccountswitcher.app.data.GameProfile
import com.gameaccountswitcher.app.data.targetPaths
import com.gameaccountswitcher.app.root.RootAccountSwitcher
import com.gameaccountswitcher.app.ui.components.AppIcon
import com.gameaccountswitcher.app.ui.components.PillTag
import com.gameaccountswitcher.app.ui.components.SectionCard

/**
 * 游戏管理页：已添加游戏列表（新增 / 编辑 / 删除），编辑时进入全屏表单页。
 */
@Composable
fun GamesScreen(viewModel: GamesViewModel, compact: Boolean = false) {
    val games by viewModel.games.collectAsStateWithLifecycle()
    val slotCounts by viewModel.slotCounts.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = message, withDismissAction = true)
        }
    }

    var editorOpen by remember { mutableStateOf(false) }
    var editorTarget by remember { mutableStateOf<GameProfile?>(null) }
    var deleteTarget by remember { mutableStateOf<GameProfile?>(null) }

    if (editorOpen) {
        GameEditorScreen(
            editing = editorTarget,
            viewModel = viewModel,
            onBack = {
                editorOpen = false
                editorTarget = null
            },
            compact = compact
        )
    } else {
        GamesListContent(
            games = games,
            slotCounts = slotCounts,
            snackbarHostState = snackbarHostState,
            compact = compact,
            onAdd = {
                editorTarget = null
                editorOpen = true
            },
            onEdit = { game ->
                editorTarget = game
                editorOpen = true
            },
            onDelete = { game -> deleteTarget = game }
        )
    }

    deleteTarget?.let { game ->
        DeleteGameDialog(
            game = game,
            slotCount = slotCounts[game.id] ?: 0,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                viewModel.deleteGame(game)
                deleteTarget = null
            }
        )
    }
}

// =========================================================================
// 游戏列表页
// =========================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GamesListContent(
    games: List<GameProfile>,
    slotCounts: Map<Long, Int>,
    snackbarHostState: SnackbarHostState,
    compact: Boolean,
    onAdd: () -> Unit,
    onEdit: (GameProfile) -> Unit,
    onDelete: (GameProfile) -> Unit
) {
    Scaffold(
        topBar = {
            if (compact) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("游戏管理", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = onAdd,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("新增游戏", style = MaterialTheme.typography.labelMedium)
                    }
                }
            } else {
                TopAppBar(
                    title = { Text("游戏管理", style = MaterialTheme.typography.titleLarge) },
                    actions = {
                        IconButton(onClick = onAdd) {
                            Icon(Icons.Rounded.Add, contentDescription = "新增游戏")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        floatingActionButton = {
            if (!compact && games.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onAdd,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("新增游戏") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (games.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(if (compact) 16.dp else 32.dp),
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
                    text = "点「新增游戏」，从已安装应用里选一个游戏即可——App 会自动识别它的账号数据文件，不需要手动填路径。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(if (compact) 10.dp else 18.dp))
                Button(
                    onClick = onAdd,
                    contentPadding = if (compact) PaddingValues(horizontal = 14.dp, vertical = 4.dp) else ButtonDefaults.ContentPadding
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("新增游戏")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (compact) 4.dp else 8.dp,
                    bottom = if (compact) 16.dp else 100.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
            ) {
                items(games, key = { it.id }) { game ->
                    GameCard(
                        game = game,
                        slotCount = slotCounts[game.id] ?: 0,
                        onEdit = { onEdit(game) },
                        onDelete = { onDelete(game) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GameCard(
    game: GameProfile,
    slotCount: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val pathList = remember(game.targetPathsJson) { game.targetPaths() }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(packageName = game.packageName, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = game.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = game.packageName,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "编辑 ${game.name}",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "删除 ${game.name}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillTag(
                    text = "$slotCount 个槽位",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                PillTag(
                    text = "${pathList.size} 项账号数据",
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (game.backupBeforeSwitch) {
                    PillTag(
                        text = "切前回写",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (game.clearCache) {
                    PillTag(
                        text = "清缓存",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (game.autoLaunch) {
                    PillTag(
                        text = "自动启动",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            if (pathList.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = pathList.joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DeleteGameDialog(
    game: GameProfile,
    slotCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除游戏") },
        text = {
            Text("确定删除「${game.name}」吗？\n将同时删除该游戏的 $slotCount 个账号槽位及其快照文件，无法恢复。")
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
