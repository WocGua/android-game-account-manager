package com.gameaccountswitcher.app.root

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Root 文件浏览器中的一个条目。 */
data class FileEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean
)

/**
 * 供「Root 文件浏览器弹窗」使用的目录枚举工具：通过 libsu 以 root 身份列目录。
 */
object RootFileBrowser {

    /**
     * 列出 [path] 下的直接子项（含隐藏项），目录在前、文件在后，同类按名称不区分大小写排序。
     */
    suspend fun listDirectory(path: String): Result<List<FileEntry>> = withContext(Dispatchers.IO) {
        val dir = RootAccountSwitcher.normalizeSlashes(path)
        if (!dir.startsWith("/")) {
            return@withContext Result.failure(IllegalArgumentException("路径必须以 / 开头：$path"))
        }
        val q = RootAccountSwitcher.shellQuote(dir)
        val script = buildString {
            appendLine("_gas_ls() {")
            appendLine("  [ -d $q ] || return 21")
            appendLine("  for _f in $q/* $q/.[!.]* $q/..?*; do")
            appendLine("    [ -e \"\$_f\" ] || continue")
            appendLine("    if [ -d \"\$_f\" ]; then")
            appendLine("      printf 'D\\t%s\\n' \"\${_f##*/}\"")
            appendLine("    else")
            appendLine("      printf 'F\\t%s\\n' \"\${_f##*/}\"")
            appendLine("    fi")
            appendLine("  done")
            appendLine("  return 0")
            appendLine("}")
            appendLine("_gas_ls")
        }

        val result = try {
            Shell.cmd(script).exec()
        } catch (t: Throwable) {
            return@withContext Result.failure(
                IllegalStateException("无法获取 Root 权限或执行 shell 失败：${t.message ?: t.javaClass.simpleName}", t)
            )
        }

        if (result.code != 0) {
            val detail = (result.out + result.err).joinToString(" | ").trim()
            val msg = if (result.code == 21) {
                "目录不存在或无法访问：$dir"
            } else {
                "列目录失败（退出码 ${result.code}）${if (detail.isNotEmpty()) "：$detail" else ""}"
            }
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val entries = ArrayList<FileEntry>()
        for (raw in result.out) {
            val line = raw.trimEnd('\r')
            if (line.length < 3) continue
            val type = line[0]
            if (line[1] != '\t') continue
            if (type != 'D' && type != 'F') continue
            val name = line.substring(2)
            if (name.isEmpty() || name == "." || name == "..") continue
            val fullPath = if (dir == "/") "/$name" else "$dir/$name"
            entries.add(FileEntry(name = name, fullPath = fullPath, isDirectory = type == 'D'))
        }
        val sorted = entries.sortedWith(
            compareBy<FileEntry> { !it.isDirectory }.thenBy { it.name.lowercase() }
        )
        Result.success(sorted)
    }
}