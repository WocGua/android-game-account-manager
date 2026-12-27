package com.gameaccountswitcher.app.root

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.gameaccountswitcher.app.data.AccountSlot
import com.gameaccountswitcher.app.data.GameProfile
import com.gameaccountswitcher.app.data.targetPaths
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * 切号完成、但第 6 步「自动启动游戏」失败时返回的错误。
 *
 * 此时账号文件其实已经切换成功且权限已修复，调用方应照常提交数据库状态（activeSlotId / lastUsedTime），
 * 只是额外提示用户手动启动游戏。
 */
class LaunchAfterSwitchException(message: String) : IOException(message)

/**
 * 切号核心（任务书第 4 节）。
 *
 * 所有 Root 命令一律通过 libsu 的 [Shell.cmd] 执行，绝不使用 `Runtime.exec("su")`；
 * 所有 Shell 命令都在 [Dispatchers.IO] 上执行。
 *
 * 三个公共挂起函数：
 * 1. [checkRoot]        —— Root 状态检测 / 重新申请
 * 2. [saveAccount]      —— 提取 / 回写当前账号（4.2）
 * 3. [switchAccount]    —— 切号核心 6 步（4.3）
 */
class RootAccountSwitcher(context: Context) {

    private val appContext: Context = context.applicationContext

    // =====================================================================
    // 1. Root 状态检测 / 重新申请
    // =====================================================================

    /**
     * 检测当前是否拥有可用的 Root 权限。
     *
     * @param requestPermission true 时强制执行一次 `su`（用于「重新申请权限」，
     *   会再次触发模拟器的超级用户授权弹窗）；false 时先读取 libsu 的授权状态，
     *   已明确未授权则直接返回 false，避免无谓弹窗。
     */
    suspend fun checkRoot(requestPermission: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        try {
            if (!requestPermission) {
                val granted: Boolean? = Shell.isAppGrantedRoot()
                if (granted == false) return@withContext false
            }
            val result = Shell.cmd("id").exec()
            val text = (result.out + result.err).joinToString("\n")
            result.isSuccess && text.contains("uid=0")
        } catch (t: Throwable) {
            false
        }
    }

    // =====================================================================
    // 2. saveAccount：提取 / 回写当前账号（4.2）
    // =====================================================================

    /**
     * 把当前游戏账号相关文件保存到快照目录 [backupDir]。
     *
     * 步骤：`am force-stop` → `mkdir -p "$backupDir"` → 遍历 targetPaths，
     * 源路径存在则 `mkdir -p "$(dirname "$dst")"` 后 `cp -af "$src" "$dst"`。
     *
     * 若所有目标路径在设备上都不存在，返回失败（附带原因）；部分存在则保存存在的那部分并返回成功。
     */
    suspend fun saveAccount(game: GameProfile, backupDir: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val pkg = game.packageName.trim()
            if (pkg.isEmpty()) return@withContext Result.failure(IllegalArgumentException("游戏包名不能为空"))
            if (backupDir.isBlank()) return@withContext Result.failure(IllegalArgumentException("快照目录为空"))

            val targets = game.targetPaths().mapNotNull { sanitizeTargetPath(it) }
            if (targets.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("该游戏未配置有效的目标路径"))
            }
            val dir = normalizeSlashes(backupDir)

            val script = buildString {
                appendLine("_gas_save() {")
                // 1) 强杀进程，确保文件已落盘、无写入锁
                appendLine("  am force-stop ${shellQuote(pkg)} >/dev/null 2>&1 || true")
                // 2) 创建快照目录
                appendLine("  mkdir -p ${shellQuote(dir)} || return 10")
                targets.forEach { target ->
                    val src = resolveRealPath(pkg, target)
                    val dst = resolveSnapshotPath(dir, target)
                    val dstParent = dst.substringBeforeLast('/')
                    appendLine("  if [ -e ${shellQuote(src)} ]; then")
                    appendLine("    mkdir -p ${shellQuote(dstParent)} || return 11")
                    // 先清掉旧快照：避免 dst 已存在且为目录时 cp -af 把 src 嵌套拷进 dst 里
                    appendLine("    rm -rf ${shellQuote(dst)} || return 12")
                    appendLine("    cp -af ${shellQuote(src)} ${shellQuote(dst)} || return 13")
                    appendLine("    echo $MARK_OK")
                    appendLine("  else")
                    appendLine("    echo $MARK_MISSING")
                    appendLine("  fi")
                }
                appendLine("  return 0")
                appendLine("}")
                appendLine("_gas_save")
            }

            val outcome = runScript(script).getOrElse { return@withContext Result.failure(it) }
            if (!outcome.isSuccess) {
                return@withContext Result.failure(
                    IOException("保存失败（${saveErrorStep(outcome.code)}）：${outcome.errorSummary()}")
                )
            }
            if (outcome.count(MARK_OK) == 0) {
                return@withContext Result.failure(
                    IOException("保存失败：目标路径 ${targets.joinToString("、")} 在设备上均不存在，请确认游戏已登录过账号、包名与路径配置正确")
                )
            }
            Result.success(Unit)
        }

    // =====================================================================
    // 3. switchAccount：切号核心 6 步（4.3）
    // =====================================================================

    /**
     * 把游戏切换到 [targetSlot] 对应的账号。严格按 6 步执行，关键步骤失败立即中断并返回错误信息：
     *
     * 1. 强杀进程 `am force-stop`
     * 2. 回写旧号（`backupBeforeSwitch && currentActiveSlot != null && currentActiveSlot.id != targetSlot.id`）
     * 3. 清理目标旧文件（`rm -rf "$realPath"`；`clearCache` 时清空 cache/ 与 code_cache/）
     * 4. 覆盖新文件（快照 `dst` 存在时 `mkdir -p "$(dirname "$realPath")"` + `cp -af "$dst" "$realPath"`）
     * 5. 修复权限与 SELinux：`chown -R uid:uid`、`restorecon -RF`、/data/data 下目录 700、文件 660
     * 6. 自动启动游戏（`autoLaunch` 时）
     */
    suspend fun switchAccount(
        game: GameProfile,
        targetSlot: AccountSlot,
        currentActiveSlot: AccountSlot?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val pkg = game.packageName.trim()
        if (pkg.isEmpty()) return@withContext Result.failure(IllegalArgumentException("游戏包名不能为空"))
        if (targetSlot.backupDir.isBlank()) {
            return@withContext Result.failure(IllegalStateException("目标槽位「${targetSlot.alias}」没有快照目录，无法切换"))
        }
        val targets = game.targetPaths().mapNotNull { sanitizeTargetPath(it) }
        if (targets.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("该游戏未配置有效的目标路径"))
        }
        val targetDir = normalizeSlashes(targetSlot.backupDir)

        // 取游戏真实 uid（修复权限用）；包名不存在直接失败
        val uid: Int = try {
            appContext.packageManager.getApplicationInfo(pkg, 0).uid
        } catch (_: PackageManager.NameNotFoundException) {
            return@withContext Result.failure(IllegalStateException("未找到游戏应用：$pkg（请确认包名正确且已安装）"))
        }

        // (target, 真实路径, 快照路径)
        val pairs = targets.map { target ->
            Triple(target, resolveRealPath(pkg, target), resolveSnapshotPath(targetDir, target))
        }

        // 预检查：快照目录在 App 私有 filesDir 下，可直接用 File 判断；至少要有 1 个快照文件才允许清空目标
        val snapshotCount = pairs.count { File(it.third).exists() }
        if (snapshotCount == 0) {
            return@withContext Result.failure(
                IllegalStateException("槽位「${targetSlot.alias}」的快照为空或不存在，请先保存当前账号")
            )
        }

        // ---------- 第 1 步：强杀进程 ----------
        val stopRes = runScript("am force-stop ${shellQuote(pkg)} >/dev/null 2>&1 || true")
            .getOrElse { return@withContext Result.failure(it) }
        if (!stopRes.isSuccess) {
            return@withContext Result.failure(IOException("强杀游戏进程失败：${stopRes.errorSummary()}"))
        }

        // ---------- 第 2 步：回写旧号（可选） ----------
        if (game.backupBeforeSwitch && currentActiveSlot != null && currentActiveSlot.id != targetSlot.id) {
            val saveRes = saveAccount(game, currentActiveSlot.backupDir)
            if (saveRes.isFailure) {
                return@withContext Result.failure(
                    IOException(
                        "回写旧号「${currentActiveSlot.alias}」失败，已中止切换：${saveRes.exceptionOrNull()?.message}"
                    )
                )
            }
        }

        // ---------- 第 3~5 步：清理旧文件 → 覆盖新文件 → 修复权限与 SELinux ----------
        val switchScript = buildString {
            appendLine("_gas_switch() {")
            // 第 3 步：清理目标旧文件
            pairs.forEach { (_, real, _) ->
                appendLine("  rm -rf ${shellQuote(real)} || return 31")
            }
            if (game.clearCache) {
                val cache = "/data/data/$pkg/cache"
                val codeCache = "/data/data/$pkg/code_cache"
                appendLine("  rm -rf ${shellQuote(cache)}/* ${shellQuote(codeCache)}/* || return 32")
            }
            // 第 4 步：覆盖新文件
            pairs.forEach { (_, real, dst) ->
                appendLine("  if [ -e ${shellQuote(dst)} ]; then")
                appendLine("    mkdir -p ${shellQuote(real.substringBeforeLast('/'))} || return 41")
                appendLine("    cp -af ${shellQuote(dst)} ${shellQuote(real)} || return 42")
                appendLine("    echo $MARK_OK")
                appendLine("  else")
                appendLine("    echo $MARK_MISSING")
                appendLine("  fi")
            }
            // 第 5 步：修复权限与 SELinux
            pairs.forEach { (_, real, dst) ->
                if (!File(dst).exists()) return@forEach
                appendLine("  chown -R $uid:$uid ${shellQuote(real)} || return 51")
                appendLine("  restorecon -RF ${shellQuote(real)} 2>/dev/null || true")
                if (isAppDataPath(real)) {
                    appendLine("  find ${shellQuote(real)} -type d -exec chmod 700 {} + || return 52")
                    appendLine("  find ${shellQuote(real)} -type f -exec chmod 660 {} + || return 52")
                    // 目标父目录若由 mkdir -p 新建（root 属主 755），或原本就是游戏目录结构的一部分，确保属主与权限正确
                    val parent = real.substringBeforeLast('/')
                    if (parent.startsWith("/data/data/$pkg/") && parent != "/data/data/$pkg") {
                        appendLine("  chown $uid:$uid ${shellQuote(parent)} || return 53")
                        appendLine("  chmod 700 ${shellQuote(parent)} || return 53")
                        appendLine("  restorecon -F ${shellQuote(parent)} 2>/dev/null || true")
                    }
                }
            }
            appendLine("  return 0")
            appendLine("}")
            appendLine("_gas_switch")
        }

        val switchRes = runScript(switchScript).getOrElse { return@withContext Result.failure(it) }
        if (!switchRes.isSuccess) {
            return@withContext Result.failure(
                IOException("切换失败（${switchErrorStep(switchRes.code)}）：${switchRes.errorSummary()}")
            )
        }
        if (switchRes.count(MARK_OK) == 0) {
            return@withContext Result.failure(IOException("切换失败：没有恢复任何快照文件（快照可能已被删除）"))
        }

        // ---------- 第 6 步：自动启动游戏（可选） ----------
        if (game.autoLaunch) {
            val launchRes = launchGame(pkg)
            if (launchRes.isFailure) {
                return@withContext Result.failure(
                    LaunchAfterSwitchException(
                        "账号文件已切换成功，但自动启动游戏失败：${launchRes.exceptionOrNull()?.message}"
                    )
                )
            }
        }
        Result.success(Unit)
    }

    // =====================================================================
    // 4. 删除快照目录（供删除槽位 / 删除游戏使用）
    // =====================================================================

    /**
     * 通过 Root 删除 App 私有 backups 目录下的某个快照目录（如 `filesDir/backups/<gameId>/<slotId>`）。
     *
     * 快照目录由 root shell 的 `mkdir -p` 创建，属主是 root，普通 `File.deleteRecursively()`
     * 以 App uid 运行时删不掉，所以统一走 root 的 `rm -rf`。
     * 删除前用 canonicalPath 校验目标必须位于 [backupsRoot] 内，避免越界删除。
     *
     * @return true 表示目标已不存在（删除成功或本来就为空）；false 表示校验失败或删除失败。
     */
    suspend fun deleteBackupsDir(dir: File, backupsRoot: File): Boolean = withContext(Dispatchers.IO) {
        val target: File
        val rootPrefix: String
        try {
            rootPrefix = backupsRoot.canonicalPath + File.separator
            target = dir.canonicalFile
        } catch (_: Throwable) {
            return@withContext false
        }
        if (!target.path.startsWith(rootPrefix)) return@withContext false
        if (!target.exists()) return@withContext true
        val outcome = runScript("rm -rf ${shellQuote(target.path)}").getOrNull()
        if (outcome == null || !outcome.isSuccess) return@withContext false
        !target.exists()
    }

    // =====================================================================
    // 内部实现
    // =====================================================================

    private suspend fun launchGame(pkg: String): Result<Unit> = withContext(Dispatchers.IO) {
        // 优先走 packageManager.getLaunchIntentForPackage
        try {
            val intent: Intent? = appContext.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                appContext.startActivity(intent)
                return@withContext Result.success(Unit)
            }
        } catch (_: Throwable) {
            // 继续走 monkey 兜底
        }
        // 兜底：monkey -p <pkg> -c android.intent.category.LAUNCHER 1
        val res = runScript("monkey -p ${shellQuote(pkg)} -c android.intent.category.LAUNCHER 1")
        val outcome = res.getOrNull()
        if (outcome != null && outcome.isSuccess && !outcome.output.contains("No activities found")) {
            Result.success(Unit)
        } else {
            Result.failure(
                IOException("无法启动 $pkg：${outcome?.errorSummary() ?: res.exceptionOrNull()?.message ?: "未知错误"}")
            )
        }
    }

    private fun saveErrorStep(code: Int): String = when (code) {
        10 -> "创建快照目录失败"
        11 -> "创建快照父目录失败"
        12 -> "清理旧快照失败"
        13 -> "复制到快照失败"
        else -> "shell 退出码 $code"
    }

    private fun switchErrorStep(code: Int): String = when (code) {
        31 -> "清理目标旧文件失败"
        32 -> "清理缓存失败"
        41 -> "创建目标父目录失败"
        42 -> "恢复快照文件失败"
        51 -> "修复文件属主(chown)失败"
        52 -> "修复文件权限(chmod)失败"
        53 -> "修复目标父目录属主/权限失败"
        else -> "shell 退出码 $code"
    }

    /** 一次 Root 脚本的执行结果。 */
    private data class ScriptOutcome(val code: Int, val output: String) {
        val isSuccess: Boolean get() = code == 0

        fun count(marker: String): Int = output.lineSequence().count { it.trim() == marker }

        /** 取输出中有限的几行作为错误摘要，避免把超长输出直接抛给 UI。 */
        fun errorSummary(): String {
            val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return "无命令输出"
            return lines.takeLast(4).joinToString(" | ")
        }
    }

    /**
     * 通过 libsu 执行一段 sh 脚本（脚本必须以换行结尾，libsu 会在其后追加 `$?` 采集逻辑）。
     * 脚本内部用函数 + `return N` 传递退出码，不用 `exit`，以免杀掉 libsu 的常驻 root shell。
     */
    private suspend fun runScript(script: String): Result<ScriptOutcome> = withContext(Dispatchers.IO) {
        try {
            val result = Shell.cmd(script).exec()
            val out = buildString {
                result.out.forEach { appendLine(it) }
                // 未开启 stderr 重定向时错误信息在 err 里；开启后 err 通常为空，这里做去重合并
                result.err.forEach { line -> if (line !in result.out) appendLine(line) }
            }.trim()
            Result.success(ScriptOutcome(result.code, out))
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    "无法获取 Root 权限或执行 shell 失败：${t.message ?: t.javaClass.simpleName}",
                    t
                )
            )
        }
    }

    companion object {
        private const val MARK_OK = "__GAS_OK"
        private const val MARK_MISSING = "__GAS_MISSING"

        /**
         * 用双引号包裹路径 / 参数并转义 `" \ $ ` 四个特殊字符：
         * 含空格路径会被双引号包住，含特殊字符时也不会被 shell 误解析。
         */
        fun shellQuote(value: String): String {
            val sb = StringBuilder(value.length + 2)
            sb.append('"')
            for (ch in value) {
                when (ch) {
                    '"', '\\', '$', '`' -> sb.append('\\').append(ch)
                    else -> sb.append(ch)
                }
            }
            sb.append('"')
            return sb.toString()
        }

        /** 折叠重复的 `/` 并去掉末尾 `/`（根目录 `/` 除外）。 */
        fun normalizeSlashes(path: String): String {
            var p = path.trim().replace(Regex("/+"), "/")
            if (p.length > 1 && p.endsWith("/")) p = p.dropLast(1)
            return p
        }

        /**
         * 4.1 路径解析规则：以 `/` 开头视为绝对路径；否则相对 `/data/data/<packageName>/`。
         */
        fun resolveRealPath(packageName: String, targetPath: String): String {
            val trimmed = normalizeSlashes(targetPath.trim())
            return if (trimmed.startsWith("/")) {
                trimmed
            } else {
                normalizeSlashes("/data/data/$packageName/$trimmed")
            }
        }

        /**
         * 快照路径：`backupDir + "/" + targetPath.trimStart('/')`，按完整层级镜像保存。
         */
        fun resolveSnapshotPath(backupDir: String, targetPath: String): String {
            val rel = normalizeSlashes(targetPath.trim()).trimStart('/')
            return normalizeSlashes(backupDir) + "/" + rel
        }

        /**
         * 规范化用户输入的目标路径；空路径、根目录、包含 `.` / `..` 段的路径返回 null，
         * 防止快照写入或 `rm -rf` 越界到快照目录 / 游戏数据目录之外。
         */
        fun sanitizeTargetPath(targetPath: String): String? {
            val trimmed = normalizeSlashes(targetPath.trim())
            if (trimmed.isEmpty() || trimmed == "/" || trimmed == ".") return null
            val segments = trimmed.split('/')
            if (segments.any { it == ".." || it == "." }) return null
            // 至少要有一级真实路径段（排除 "///" 之类）
            if (segments.none { it.isNotEmpty() }) return null
            return trimmed
        }

        /** 是否属于应用私有数据目录（需要做 700/660 权限修复）。 */
        fun isAppDataPath(path: String): Boolean =
            path.startsWith("/data/data/") ||
                path.startsWith("/data/user/") ||
                path.startsWith("/data/user_de/")
    }
}