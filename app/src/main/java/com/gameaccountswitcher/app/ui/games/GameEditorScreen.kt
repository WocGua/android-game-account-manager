package com.gameaccountswitcher.app.ui.games

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gameaccountswitcher.app.data.GameProfile
import com.gameaccountswitcher.app.data.targetPaths
import com.gameaccountswitcher.app.root.AccountDetection
import com.gameaccountswitcher.app.root.PathSuggestion
import com.gameaccountswitcher.app.root.RootAccountSwitcher
import com.gameaccountswitcher.app.ui.components.SectionCard
import com.gameaccountswitcher.app.ui.components.formatBytes
import com.gameaccountswitcher.app.ui.theme.StatusGreen
import kotlinx.coroutines.delay

/**
 * 新增 / 编辑游戏表单页（简化版）：
 *
 * 选应用后自动识别账号数据文件并默认勾选，用户不用了解 / 填写「目标路径」；
 * 手动输入路径、Root 文件浏览器、切号选项统一折叠在「高级设置」里。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameEditorScreen(
    editing: GameProfile?,
    viewModel: GamesViewModel,
    onBack: () -> Unit,
    compact: Boolean = false
) {
    var name by remember { mutableStateOf(editing?.name.orEmpty()) }
    var packageName by remember { mutableStateOf(editing?.packageName.orEmpty()) }
    var paths by remember { mutableStateOf(editing?.targetPaths().orEmpty()) }
    var backupBeforeSwitch by remember { mutableStateOf(editing?.backupBeforeSwitch ?: true) }
    var clearCache by remember { mutableStateOf(editing?.clearCache ?: false) }
    var autoLaunch by remember { mutableStateOf(editing?.autoLaunch ?: true) }

    var newPath by remember { mutableStateOf("") }
    var pathError by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showFilePicker by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(editing != null) }

    // ---- 自动识别状态 ----
    var detection by remember { mutableStateOf<AccountDetection?>(null) }
    var detecting by remember { mutableStateOf(false) }
    // 新增游戏时自动识别一次；编辑已有游戏默认保留原路径，点「重新自动识别」才会覆盖
    var detectRequest by remember { mutableIntStateOf(if (editing == null) 1 else 0) }
    var autoFillPaths by remember { mutableStateOf(editing == null) }

    LaunchedEffect(packageName, detectRequest) {
        if (detectRequest == 0 && !autoFillPaths) return@LaunchedEffect
        val pkg = packageName.trim()
        if (pkg.isEmpty()) {
            detecting = false
            autoFillPaths = false
            detection = null
            return@LaunchedEffect
        }
        detecting = true
        delay(300) // 输入包名时防抖；重新选择应用时立刻触发
        val result = viewModel.detectAccountPaths(pkg)
        detecting = false
        if (pkg == packageName.trim()) {
            detection = result
            if (autoFillPaths) {
                autoFillPaths = false
                val recommended = result.recommendedPaths
                if (recommended.isNotEmpty()) {
                    paths = recommended
                    pathError = null
                }
            }
        }
    }

    fun tryAddPaths(candidates: List<String>) {
        val result = paths.toMutableList()
        var invalid = 0
        for (raw in candidates) {
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) continue
            val sanitized = RootAccountSwitcher.sanitizeTargetPath(cleaned)
            if (sanitized == null) {
                invalid++
                continue
            }
            if (sanitized !in result) result.add(sanitized)
        }
        paths = result
        pathError = if (invalid > 0) "有 $invalid 条路径非法（不能为空、不能是根目录、不能包含 ..）" else null
    }

    fun togglePath(path: String) {
        paths = if (path in paths) paths - path else paths + path
    }

    fun requestDetect() {
        autoFillPaths = true
        detectRequest = detectRequest + 1
    }

    fun submit() {
        if (saving) return
        formError = null
        if (name.isBlank()) {
            formError = "请输入游戏名称"
            return
        }
        if (packageName.isBlank()) {
            formError = "请先选择游戏或填写包名"
            return
        }
        if (paths.isEmpty()) {
            formError = "还没有选择账号数据：请等待自动识别完成，或展开「高级设置」手动选择"
            return
        }
        saving = true
        viewModel.saveGame(
            editing = editing,
            name = name,
            packageName = packageName,
            targetPaths = paths,
            backupBeforeSwitch = backupBeforeSwitch,
            clearCache = clearCache,
            autoLaunch = autoLaunch
        ) { ok, msg ->
            saving = false
            if (ok) onBack() else formError = msg
        }
    }

    Scaffold(
        topBar = {
            if (compact) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 4.dp, end = 16.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (editing == null) "新增游戏" else "编辑游戏",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            } else {
                TopAppBar(
                    title = { Text(if (editing == null) "新增游戏" else "编辑游戏", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(top = if (compact) 2.dp else 4.dp, bottom = if (compact) 16.dp else 28.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)
        ) {
            // ---------- 选择游戏 ----------
            SectionCard(title = "选择游戏") {
                FilledTonalButton(
                    onClick = { showAppPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (packageName.isBlank()) "从已安装应用选择" else "重新选择应用")
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("游戏名称") },
                    placeholder = { Text("选择应用后自动填入，可改") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = packageName,
                    onValueChange = {
                        packageName = it.trim()
                        autoFillPaths = true
                        detection = null
                    },
                    label = { Text("游戏包名") },
                    placeholder = { Text("例如：com.xxx.yyy") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // ---------- 账号数据（自动识别） ----------
            SectionCard(title = "账号数据（自动识别，不用手动填路径）") {
                when {
                    packageName.isBlank() -> {
                        Text(
                            text = "选好游戏后，App 会自动扫描它的数据目录，找出需要备份 / 替换的账号文件并勾选好。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    detecting || autoFillPaths -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "正在自动识别账号数据…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    detection != null -> {
                        val d = detection!!
                        val recommended = d.suggestions.filter { it.recommended }
                        val optional = d.suggestions.filter { !it.recommended }

                        if (d.presetName != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = StatusGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "已匹配内置规则：${d.presetName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusGreen
                                )
                            }
                        }
                        if (recommended.isNotEmpty()) {
                            Text(
                                text = "已自动识别 ${recommended.size} 项（约 ${formatBytes(recommended.sumOf { it.sizeBytes })}），保存后即可直接切号。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (d.error != null) {
                            Text(
                                text = d.error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        recommended.forEach { suggestion ->
                            SuggestionRow(
                                suggestion = suggestion,
                                checked = suggestion.path in paths,
                                onToggle = { togglePath(suggestion.path) }
                            )
                        }
                        if (optional.isNotEmpty()) {
                            Text(
                                text = if (recommended.isEmpty()) "可勾选的候选：" else "其他可选（不确定时不用勾）：",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            optional.forEach { suggestion ->
                                SuggestionRow(
                                    suggestion = suggestion,
                                    checked = suggestion.path in paths,
                                    onToggle = { togglePath(suggestion.path) }
                                )
                            }
                        }
                        TextButton(onClick = { requestDetect() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("重新自动识别")
                        }
                    }

                    else -> {
                        // 编辑已有游戏：保留原路径，不自动覆盖
                        Text(
                            text = "已配置 ${paths.size} 项账号数据。点下方按钮可重新扫描识别（会替换当前路径）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { requestDetect() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("自动识别账号数据")
                        }
                    }
                }
            }

            // ---------- 高级设置折叠 ----------
            OutlinedButton(
                onClick = { showAdvanced = !showAdvanced },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(if (showAdvanced) "收起高级设置" else "高级设置（手动选路径 / 切号选项）")
            }

            if (showAdvanced) {
                // ---------- 当前已选路径 ----------
                SectionCard(title = "当前已选路径（${paths.size}）") {
                    if (paths.isEmpty()) {
                        Text(
                            text = "还没有选择路径：可在上方自动识别结果里勾选，或在下方手动添加。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            paths.forEachIndexed { index, path ->
                                val looksLikeFile = path.substringAfterLast('/').contains('.')
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                        .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (looksLikeFile) Icons.AutoMirrored.Rounded.InsertDriveFile else Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = if (looksLikeFile) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.tertiary
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = path,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    IconButton(
                                        onClick = { paths = paths.filterIndexed { i, _ -> i != index } },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "移除 $path",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 手动输入添加
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newPath,
                            onValueChange = { newPath = it; pathError = null },
                            placeholder = { Text("手动添加：shared_prefs/user.xml") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val sanitized = RootAccountSwitcher.sanitizeTargetPath(newPath)
                                if (sanitized == null) {
                                    pathError = "路径非法：不能为空、不能是根目录、不能包含 .."
                                } else {
                                    if (sanitized !in paths) paths = paths + sanitized
                                    newPath = ""
                                    pathError = null
                                }
                            },
                            enabled = newPath.isNotBlank()
                        ) { Text("添加") }
                    }
                    pathError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    // Root 文件浏览器
                    OutlinedButton(
                        onClick = { showFilePicker = true },
                        enabled = packageName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("用 Root 文件浏览器手动选择")
                    }
                    if (packageName.isBlank()) {
                        Text(
                            text = "填写游戏包名后才能打开文件浏览器（默认进入 /data/data/<包名>/）。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // ---------- 切号选项 ----------
                SectionCard(title = "切号选项（默认已够用）") {
                    SwitchRow(
                        title = "切号前自动回写旧号",
                        subtitle = "切换前把当前账号的最新文件保存回原槽位",
                        checked = backupBeforeSwitch,
                        onCheckedChange = { backupBeforeSwitch = it }
                    )
                    SwitchRow(
                        title = "切号时清空缓存",
                        subtitle = "切换时清空 cache/ 和 code_cache/",
                        checked = clearCache,
                        onCheckedChange = { clearCache = it }
                    )
                    SwitchRow(
                        title = "切号后自动启动游戏",
                        subtitle = "切换完成后自动拉起游戏",
                        checked = autoLaunch,
                        onCheckedChange = { autoLaunch = it }
                    )
                }
            }

            formError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = { submit() },
                enabled = !saving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(if (saving) "保存中…" else "保存游戏")
            }
        }
    }

    // ---------- 弹窗：从已安装应用选择 ----------
    if (showAppPicker) {
        AppPickerDialog(
            viewModel = viewModel,
            onDismiss = { showAppPicker = false },
            onPick = { app ->
                packageName = app.packageName
                if (name.isBlank()) name = app.label
                detection = null
                autoFillPaths = true
                showAppPicker = false
            }
        )
    }

    // ---------- 弹窗：Root 文件浏览器 ----------
    if (showFilePicker) {
        RootFilePickerDialog(
            viewModel = viewModel,
            packageName = packageName,
            existingPaths = paths,
            onDismiss = { showFilePicker = false },
            onAddPaths = { added ->
                tryAddPaths(added)
                if (added.isNotEmpty()) {
                    // 文件浏览器里新增的路径都经过校验，清掉旧的错误提示
                    pathError = null
                }
            }
        )
    }
}

/** 一条自动识别候选：勾选 / 取消即可决定是否作为切号时备份、替换的目标。 */
@Composable
private fun SuggestionRow(
    suggestion: PathSuggestion,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (checked) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                }
            )
            .clickable(onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Icon(
            imageVector = if (suggestion.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
            contentDescription = null,
            tint = if (suggestion.isDirectory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = suggestion.path,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${formatBytes(suggestion.sizeBytes)} · ${suggestion.reason}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(6.dp))
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}