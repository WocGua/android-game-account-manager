package com.gameaccountswitcher.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gameaccountswitcher.app.ui.components.SectionCard
import com.gameaccountswitcher.app.ui.components.formatBytes
import com.gameaccountswitcher.app.ui.theme.StatusAmber
import com.gameaccountswitcher.app.ui.theme.StatusGreen
import com.gameaccountswitcher.app.ui.theme.StatusRed

/**
 * 设置页：Root 状态检测与重新申请、一键重置所有账号「今日已完成」、快照占用总空间。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, compact: Boolean = false) {
    val rootGranted by viewModel.rootGranted.collectAsStateWithLifecycle()
    val checkingRoot by viewModel.checkingRoot.collectAsStateWithLifecycle()
    val usage by viewModel.snapshotUsage.collectAsStateWithLifecycle()
    val calculating by viewModel.calculatingUsage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.checkRoot(false)
        viewModel.refreshSnapshotUsage()
        viewModel.messages.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = message, withDismissAction = true)
        }
    }

    val statusColor = when (rootGranted) {
        true -> StatusGreen
        false -> StatusRed
        null -> StatusAmber
    }
    val statusTitle = when (rootGranted) {
        true -> "Root 已授权"
        false -> "Root 未授权"
        null -> "正在检测…"
    }
    val statusDesc = when (rootGranted) {
        true -> "已获得超级用户权限，可以执行切号与文件浏览操作。"
        false -> "未获得 Root 权限。请在模拟器设置中开启 Root，然后点「重新申请权限」。"
        null -> "正在通过 su 获取超级用户权限…"
    }

    Scaffold(
        topBar = {
            if (compact) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("设置", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                TopAppBar(
                    title = { Text("设置", style = MaterialTheme.typography.titleLarge) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = if (compact) 2.dp else 4.dp, bottom = if (compact) 16.dp else 28.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)
        ) {
            // ---------- Root 状态 ----------
            SectionCard(title = "Root 状态") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = statusTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = statusColor
                        )
                        Text(
                            text = statusDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (checkingRoot) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { viewModel.checkRoot(false) },
                        enabled = !checkingRoot,
                        modifier = Modifier.weight(1f)
                    ) { Text("重新检测") }
                    FilledTonalButton(
                        onClick = { viewModel.checkRoot(true) },
                        enabled = !checkingRoot,
                        modifier = Modifier.weight(1f)
                    ) { Text("重新申请权限") }
                }
            }

            // ---------- 数据管理 ----------
            SectionCard(title = "数据管理") {
                Text(
                    text = "一键把所有账号槽位的「今日已完成」标记重置为未完成，方便新的一天重新记录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { viewModel.resetAllDoneToday() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("一键重置所有账号「今日已完成」")
                }
            }

            // ---------- 快照存储 ----------
            SectionCard(title = "快照存储") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("快照占用总空间", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "统计 filesDir/backups 下全部游戏槽位快照",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = when {
                            usage == null -> "统计中…"
                            else -> formatBytes(usage?.totalBytes ?: 0L)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "槽位快照数量",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${usage?.slotDirCount ?: 0} 个槽位 / ${usage?.fileCount ?: 0} 个文件",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.refreshSnapshotUsage() },
                    enabled = !calculating,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (calculating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("统计中…")
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("刷新占用统计")
                    }
                }
            }

            // ---------- 关于 ----------
            SectionCard(title = "关于") {
                Text("GameAccountSwitcher · 版本 1.0.0", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "通过 Root 直接替换游戏账号数据文件（shared_prefs / databases 等），在单模拟器内切换多个游戏账号。所有文件操作均在本机完成，不联网。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}