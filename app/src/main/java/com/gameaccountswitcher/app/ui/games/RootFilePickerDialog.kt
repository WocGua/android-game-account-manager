package com.gameaccountswitcher.app.ui.games

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gameaccountswitcher.app.root.FileEntry
import com.gameaccountswitcher.app.root.RootAccountSwitcher

/**
 * Root 文件浏览器弹窗：
 * - 默认打开 `/data/data/<packageName>/`，可逐级点进 shared_prefs、databases 等目录；
 * - 点击文件夹进入，点击左侧复选框可勾选文件或整个文件夹（跨目录累积）；
 * - `/data/data/<packageName>/` 下的所选路径会自动转成相对路径加入目标路径列表，其余保持绝对路径。
 */
@Composable
fun RootFilePickerDialog(
    viewModel: GamesViewModel,
    packageName: String,
    existingPaths: List<String>,
    onDismiss: () -> Unit,
    onAddPaths: (List<String>) -> Unit
) {
    val pkgRoot = remember(packageName) {
        RootAccountSwitcher.normalizeSlashes("/data/data/${packageName.trim()}")
    }
    var currentPath by remember { mutableStateOf(pkgRoot) }
    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<String?>(null) }
    val selected = remember { mutableStateListOf<String>() }
    val listState = rememberLazyListState()

    // 目录变化 / 点刷新时，通过 Root 重新枚举目录
    LaunchedEffect(currentPath, reloadTick) {
        loading = true
        error = null
        hint = null
        viewModel.listDirectory(currentPath)
            .onSuccess { list ->
                entries = list
                loading = false
            }
            .onFailure { t ->
                entries = emptyList()
                error = t.message ?: "读取目录失败"
                loading = false
            }
    }

    LaunchedEffect(currentPath) {
        // 进入新目录后回到列表顶部
        listState.scrollToItem(0)
    }

    fun toggle(entry: FileEntry) {
        if (entry.fullPath in selected) selected.remove(entry.fullPath) else selected.add(entry.fullPath)
    }

    fun confirmAdd() {
        val rootPrefix = "$pkgRoot/"
        val converted = ArrayList<String>()
        var skippedRoot = 0
        for (abs in selected) {
            val p = RootAccountSwitcher.normalizeSlashes(abs)
            when {
                p == pkgRoot -> skippedRoot++
                p.startsWith(rootPrefix) -> converted.add(p.removePrefix(rootPrefix))
                else -> converted.add(p)
            }
        }
        val existing = existingPaths.toSet()
        val fresh = converted
            .filter { it !in existing && RootAccountSwitcher.sanitizeTargetPath(it) != null }
            .distinct()
        when {
            converted.isEmpty() -> hint = "不能直接添加应用数据根目录，请勾选其中的文件或文件夹"
            fresh.isEmpty() -> hint = "所选路径已全部在目标路径列表中"
            else -> {
                onAddPaths(fresh)
                onDismiss()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(top = 12.dp)) {

                // 标题 + 当前路径
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Root 文件浏览器", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = currentPath,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                }

                // 快捷跳转
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    item(key = "home") { PillButton("应用数据目录") { currentPath = pkgRoot } }
                    item(key = "root") { PillButton("根目录 /") { currentPath = "/" } }
                    item(key = "sdcard") { PillButton("内部存储") { currentPath = "/sdcard" } }
                    item(key = "refresh") { PillButton("刷新") { reloadTick++ } }
                }

                // 上一级 + 操作提示
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PillButton("⬆ 上一级", enabled = currentPath != "/") {
                        currentPath = parentOf(currentPath)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "点文件夹进入，点方框勾选",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 目录内容
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    when {
                        loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        error != null -> Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = error ?: "读取目录失败",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { reloadTick++ }) { Text("重试") }
                        }
                        entries.isEmpty() -> Text(
                            text = "（空目录）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center)
                        )
                        else -> LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(entries, key = { it.fullPath }) { entry ->
                                EntryRow(
                                    entry = entry,
                                    checked = entry.fullPath in selected,
                                    onToggle = { toggle(entry) },
                                    onNavigate = { currentPath = entry.fullPath }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 底部操作栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("已选 ${selected.size} 项", style = MaterialTheme.typography.labelLarge)
                        hint?.let { text ->
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = { confirmAdd() }, enabled = selected.isNotEmpty()) {
                        Text("添加选中 (${selected.size})")
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryRow(
    entry: FileEntry,
    checked: Boolean,
    onToggle: () -> Unit,
    onNavigate: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f) else Color.Transparent
            )
            .clickable { if (entry.isDirectory) onNavigate() else onToggle() }
            .padding(start = 8.dp, end = 14.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Icon(
            imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
            contentDescription = null,
            tint = if (entry.isDirectory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (entry.isDirectory) {
                Text(
                    text = "文件夹 · 点击进入",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (entry.isDirectory) {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PillButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = if (enabled) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    }
    val fg = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelMedium, color = fg)
    }
}

/** 取上一级目录；已到根目录时返回 "/"。 */
private fun parentOf(path: String): String {
    val p = RootAccountSwitcher.normalizeSlashes(path)
    if (p == "/") return "/"
    val index = p.lastIndexOf('/')
    return if (index <= 0) "/" else p.substring(0, index)
}