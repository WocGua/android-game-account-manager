package com.gameaccountswitcher.app.root

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** 自动识别出的一个账号数据路径候选。 */
data class PathSuggestion(
    /** 相对 /data/data/<包名>/ 的路径，如 shared_prefs/user.xml 或 shared_prefs（目录）。 */
    val path: String,
    /** 推荐理由（展示给用户看的简短中文说明）。 */
    val reason: String,
    /** 文件 / 目录大小（字节，仅用于展示）。 */
    val sizeBytes: Long,
    /** 是否默认勾选。 */
    val recommended: Boolean,
    val isDirectory: Boolean = false
)

/** 一次「账号数据自动识别」的结果。 */
data class AccountDetection(
    val packageName: String,
    /** 命中内置游戏规则时的游戏名（如「明日方舟」）。 */
    val presetName: String? = null,
    val suggestions: List<PathSuggestion> = emptyList(),
    /** 出错或需要用户留意时的说明。 */
    val error: String? = null
) {
    val recommendedPaths: List<String>
        get() = suggestions.filter { it.recommended }.map { it.path }

    val hasRecommended: Boolean get() = suggestions.any { it.recommended }

    val recommendedSizeBytes: Long
        get() = suggestions.filter { it.recommended }.sumOf { it.sizeBytes }
}

/**
 * 账号数据路径自动识别器（只读扫描，不修改任何游戏文件）。
 *
 * 思路：多数手游把登录态 / 账号信息存在 `/data/data/<pkg>/shared_prefs/` 下的 xml 文件，
 * 其次是 `databases/` 下的数据库或 `files/` 下的少量文件。这里用 root 一次性列出这三处的文件，
 * 对 shared_prefs 统计「账号关键词」命中行数，再综合文件名关键词与噪声词（推送 / 崩溃统计等）打分：
 *
 * 1. 命中内置规则（如明日方舟）：直接给出已验证的账号文件；
 * 2. 通用规则：shared_prefs 中文件名或内容命中账号关键词、且不属于推送 / 统计等噪声的文件；
 * 3. 兜底：若没有明确命中，则推荐整个 shared_prefs 目录、非噪声数据库、文件名与账号相关的 files 文件；
 * 4. 其它低分候选作为「可选」返回，由用户在高级设置里决定是否勾选。
 */
object AccountPathDetector {

    private data class Preset(val gameName: String, val paths: List<String>)

    private data class SpFile(val name: String, val size: Long, val hits: Int)

    private data class NamedSize(val name: String, val size: Long)

    /** 内置规则：只收录已在真机 / 模拟器上确认过的游戏。 */
    private val PRESETS: Map<String, Preset> = mapOf(
        "com.hypergryph.arknights" to Preset(
            gameName = "明日方舟",
            paths = listOf(
                "shared_prefs/HypergryphSdkPreferences.xml",
                "shared_prefs/com.hypergryph.arknights.v2.playerprefs.xml"
            )
        ),
        // 第七史诗（国际服 / STOVE）：只有 STOVE 登录态文件，Cocos2dxPrefsFile 等是本地设置与 SDK 缓存
        "com.stove.epic7.google" to Preset(
            gameName = "第七史诗（国际服）",
            paths = listOf(
                "shared_prefs/com.stove.auth.xml"
            )
        ),
        // 第七史诗（国服 / 紫龙 PDSDK）：登录票据、用户信息，以及 PDSDK 的账号列表数据库
        // （databases/1611630374326_new.db 的 pd_acc 表里 state=1 的那一行是当前账号，只换前两个文件的话
        // 游戏启动时 PDSDK 会按数据库里的当前账号把登录信息改回去）
        "com.zlongame.cn.epicseven" to Preset(
            gameName = "第七史诗（国服）",
            paths = listOf(
                "shared_prefs/pdsdk_logininfo_sp_file.xml",
                "shared_prefs/pdsdk_userinfo_sp.xml",
                "databases/1611630374326_new.db"
            )
        )
    )

    /** 扫描 shared_prefs 内容时统计的账号关键词（忽略大小写）；裸 user 太宽泛（user.region 等），用更具体的词代替。 */
    private const val CONTENT_KEYWORD_PATTERN =
        "token|uid|account|userid|user_id|user_name|username|login|session|openid|passport|credential"

    /** 文件名中出现时加分的账号关键词（小写匹配）；不包含 sdk，避免命中各种第三方 SDK 缓存文件。 */
    private val FILENAME_KEYWORDS = listOf(
        "account", "user", "login", "auth", "token", "session", "uid", "openid", "passport", "playerprefs"
    )

    /** 推送 / 统计 / 崩溃 / 第三方 SDK 等明显与账号无关的噪声文件名关键词（小写匹配）。 */
    private val NOISE_KEYWORDS = listOf(
        "jpush", "jiguang", "push", "crash", "eventlog", "event_log", "visitlog", "logger",
        "statistic", "monitor", "ads", "advert", "webview", "annouce", "announce", "ipinfo",
        "ip_info", "sight", "track", "analytics", "analysis", "device", "report", "feedback",
        "update", "catch", ".log", "trace", "temp", "tmp",
        // 第三方 SDK / 统计 / 跟踪 / 热更新 / 商店计费
        "google", "gms", "facebook", "singular", "firebase", "crashlytics", "admob",
        "funding", "measurement", "datatransport", "appevents", "sdk_log", "log_database",
        "iap", "bugly", "emas", "exoplayer", "pri_tencent", "tdpref", "platformproperty",
        "lebian", "cocos2dxprefs", "pcvmspf", "app_set_id", "batch_send_id"
    )

    /** 数据库附属文件（SQLite 日志 / 共享内存等）不需要单独备份。 */
    private val DB_SKIP_SUFFIXES = listOf(
        "-journal", "-wal", "-shm", "-lock", "-mirror", ".db-wal", ".db-shm", ".db-journal"
    )

    /** 兜底自动勾选数据库时的体积上限，避免默认把过大的文件纳入切换。 */
    private const val MAX_DB_AUTO_BYTES = 100L * 1024 * 1024

    /** 自动勾选 files 下文件时的体积上限。 */
    private const val MAX_FILE_AUTO_BYTES = 5L * 1024 * 1024

    private val PACKAGE_NAME_REGEX = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")

    /**
     * 扫描 [packageName] 的数据目录并给出账号数据候选路径。
     * 纯只读操作（ls / stat / grep），不会改动游戏数据。
     */
    suspend fun detect(packageName: String): AccountDetection = withContext(Dispatchers.IO) {
        val pkg = packageName.trim()
        if (pkg.isEmpty() || !pkg.matches(PACKAGE_NAME_REGEX)) {
            return@withContext AccountDetection(pkg, error = "包名格式不正确")
        }
        val result = try {
            Shell.cmd(buildScanScript(pkg)).exec()
        } catch (t: Throwable) {
            return@withContext AccountDetection(pkg, error = "无法获取 Root 权限：${t.message ?: t.javaClass.simpleName}")
        }
        when (result.code) {
            0 -> Unit
            21 -> return@withContext AccountDetection(
                pkg,
                error = "未找到 /data/data/$pkg（或当前没有 Root 权限）：请确认包名正确、游戏已安装并启动过，且 App 右上角显示「Root 已授权」"
            )
            else -> {
                val detail = (result.out + result.err).joinToString(" | ").trim().take(160)
                return@withContext AccountDetection(
                    pkg,
                    error = "扫描失败（退出码 ${result.code}）${if (detail.isNotEmpty()) "：$detail" else ""}"
                )
            }
        }

        // ---- 解析 shell 输出 ----
        val spFiles = ArrayList<SpFile>()
        val dbFiles = ArrayList<NamedSize>()
        val filesEntries = ArrayList<NamedSize>()
        for (raw in result.out) {
            val cols = raw.trimEnd('\r').split('\t')
            when (cols.getOrNull(0)) {
                "SP" -> if (cols.size >= 4) {
                    spFiles += SpFile(
                        name = cols[1],
                        size = cols[2].toLongOrNull() ?: 0L,
                        hits = cols[3].toIntOrNull() ?: 0
                    )
                }
                "DB" -> if (cols.size >= 3) {
                    dbFiles += NamedSize(cols[1], cols[2].toLongOrNull() ?: 0L)
                }
                "FL" -> if (cols.size >= 3) {
                    filesEntries += NamedSize(cols[1], cols[2].toLongOrNull() ?: 0L)
                }
            }
        }

        val recommended = ArrayList<PathSuggestion>()
        val optional = ArrayList<PathSuggestion>()
        val usedPaths = HashSet<String>()
        fun add(list: MutableList<PathSuggestion>, suggestion: PathSuggestion) {
            if (usedPaths.add(suggestion.path)) list.add(suggestion)
        }

        // ---- 1. 内置规则 ----
        var presetName: String? = null
        val usedSpNames = HashSet<String>()
        PRESETS[pkg]?.let { preset ->
            val spByName = spFiles.associateBy { it.name }
            val dbByName = dbFiles.associateBy { it.name }
            val fileByName = filesEntries.associateBy { it.name }
            var presetHit = 0
            for (path in preset.paths) {
                val name = path.substringAfterLast('/')
                val size = when {
                    path.startsWith("shared_prefs/") -> spByName[name]?.size
                    path.startsWith("databases/") -> dbByName[name]?.size
                    path.startsWith("files/") -> fileByName[name]?.size
                    else -> null
                } ?: continue
                add(
                    recommended,
                    PathSuggestion(
                        path = path,
                        reason = "内置规则 · ${preset.gameName} 账号数据",
                        sizeBytes = size,
                        recommended = true
                    )
                )
                if (path.startsWith("shared_prefs/")) usedSpNames += name
                presetHit++
            }
            if (presetHit > 0) {
                presetName = preset.gameName
                // 内置规则已确认该游戏的账号文件，直接返回，不再叠加通用扫描的 SDK 噪声
                return@withContext AccountDetection(
                    packageName = pkg,
                    presetName = presetName,
                    suggestions = recommended,
                    error = null
                )
            }
        }

        // ---- 2. 通用规则：shared_prefs 中的账号配置文件 ----
        for (file in spFiles) {
            if (file.name in usedSpNames) continue
            val lower = file.name.lowercase(Locale.US)
            if (NOISE_KEYWORDS.any { lower.contains(it) }) continue
            val nameHit = FILENAME_KEYWORDS.firstOrNull { lower.contains(it) }
            // 只命中 1 处内容、文件名又无账号特征的（多半是某个 SDK 的零散字段）直接忽略，不放进候选列表
            if (file.hits < 2 && (nameHit == null || file.hits < 1)) continue
            val strong = file.hits >= 2 || (nameHit != null && file.hits >= 1)
            val reason = when {
                nameHit != null && file.hits >= 2 -> "账号配置文件（文件名与内容均含账号特征：$nameHit）"
                file.hits >= 2 -> "包含多处账号 / 登录字段"
                nameHit != null -> "账号配置文件（文件名含：$nameHit）"
                else -> "与账号相关的配置"
            }
            val suggestion = PathSuggestion(
                path = "shared_prefs/${file.name}",
                reason = reason,
                sizeBytes = file.size,
                recommended = strong
            )
            add(if (strong) recommended else optional, suggestion)
        }

        // ---- 3. 数据库与 files 候选（过滤明显噪声） ----
        val cleanDbs = dbFiles.filter { (name, size) ->
            size > 0 &&
                DB_SKIP_SUFFIXES.none { name.endsWith(it) } &&
                NOISE_KEYWORDS.none { name.lowercase(Locale.US).contains(it) }
        }
        val dbKeywordHits = cleanDbs.filter { (name, _) ->
            val lower = name.lowercase(Locale.US)
            FILENAME_KEYWORDS.any { lower.contains(it) }
        }
        val fileKeywordHits = filesEntries.filter { (name, size) ->
            if (size <= 0 || size > MAX_FILE_AUTO_BYTES) return@filter false
            val lower = name.lowercase(Locale.US)
            if (NOISE_KEYWORDS.any { lower.contains(it) }) return@filter false
            FILENAME_KEYWORDS.any { lower.contains(it) }
        }

        if (recommended.isEmpty()) {
            // 没有命中明确的账号文件 → 兜底：整个 shared_prefs 目录 + 非噪声数据库 + 文件名相关文件
            if (spFiles.isNotEmpty()) {
                add(
                    recommended,
                    PathSuggestion(
                        path = "shared_prefs",
                        reason = "没发现明确的账号字段，备份整个 shared_prefs 目录（通常存放登录信息）",
                        sizeBytes = spFiles.sumOf { it.size },
                        recommended = true,
                        isDirectory = true
                    )
                )
            }
            for (db in cleanDbs) {
                val auto = db.size <= MAX_DB_AUTO_BYTES
                add(
                    if (auto) recommended else optional,
                    PathSuggestion(
                        path = "databases/${db.name}",
                        reason = if (auto) "数据库文件（账号可能存放在数据库里）" else "数据库文件较大，如确认账号在其中再勾选",
                        sizeBytes = db.size,
                        recommended = auto
                    )
                )
            }
            for (file in fileKeywordHits) {
                add(
                    recommended,
                    PathSuggestion(
                        path = "files/${file.name}",
                        reason = "文件名与账号相关",
                        sizeBytes = file.size,
                        recommended = true
                    )
                )
            }
        } else {
            // 已有明确账号文件：数据库 / files 中命中关键词的也默认勾选，其余作为可选
            for (db in cleanDbs) {
                if (db.size > MAX_DB_AUTO_BYTES) continue
                val isHit = dbKeywordHits.any { it.name == db.name }
                add(
                    if (isHit) recommended else optional,
                    PathSuggestion(
                        path = "databases/${db.name}",
                        reason = if (isHit) "数据库文件名与账号相关" else "数据库文件（若账号存于数据库可勾选）",
                        sizeBytes = db.size,
                        recommended = isHit
                    )
                )
            }
            for (file in fileKeywordHits) {
                add(
                    recommended,
                    PathSuggestion(
                        path = "files/${file.name}",
                        reason = "文件名与账号相关",
                        sizeBytes = file.size,
                        recommended = true
                    )
                )
            }
        }

        val ordered = recommended + optional
        if (recommended.isEmpty()) {
            return@withContext AccountDetection(
                packageName = pkg,
                presetName = presetName,
                suggestions = ordered,
                error = "没有自动识别到账号数据：该游戏可能尚未登录过账号，或账号数据不在常规位置。请展开「高级设置」手动选择（常见位置：shared_prefs、databases、files）。"
            )
        }
        AccountDetection(
            packageName = pkg,
            presetName = presetName,
            suggestions = ordered,
            error = null
        )
    }

    /**
     * 一次 root shell 扫描：
     * - `SP\t<文件名>\t<字节数>\t<账号关键词命中行数>`  ← shared_prefs 下的文件
     * - `DB\t<文件名>\t<字节数>`                       ← databases 下的文件
     * - `FL\t<文件名>\t<字节数>`                       ← files 下的一级文件（不递归）
     * 目录不存在直接跳过；`/data/data/<pkg>` 不存在返回 21。
     */
    private fun buildScanScript(pkg: String): String {
        val quotedRoot = RootAccountSwitcher.shellQuote("/data/data/$pkg")
        return buildString {
            appendLine("_gas_scan() {")
            appendLine("  _root=$quotedRoot")
            appendLine("  [ -d \"\$_root\" ] || return 21")
            appendLine("  if [ -d \"\$_root/shared_prefs\" ]; then")
            appendLine("    for _f in \"\$_root/shared_prefs\"/*; do")
            appendLine("      [ -f \"\$_f\" ] || continue")
            appendLine("      _sz=\$(stat -c %s \"\$_f\" 2>/dev/null)")
            appendLine("      case \"\$_sz\" in ''|*[!0-9]*) _sz=0;; esac")
            appendLine("      _hits=\$(grep -i -c -E '$CONTENT_KEYWORD_PATTERN' \"\$_f\" 2>/dev/null | head -n 1)")
            appendLine("      case \"\$_hits\" in ''|*[!0-9]*) _hits=0;; esac")
            appendLine("      printf 'SP\\t%s\\t%s\\t%s\\n' \"\${_f##*/}\" \"\$_sz\" \"\$_hits\"")
            appendLine("    done")
            appendLine("  fi")
            appendLine("  if [ -d \"\$_root/databases\" ]; then")
            appendLine("    for _f in \"\$_root/databases\"/*; do")
            appendLine("      [ -f \"\$_f\" ] || continue")
            appendLine("      _sz=\$(stat -c %s \"\$_f\" 2>/dev/null)")
            appendLine("      case \"\$_sz\" in ''|*[!0-9]*) _sz=0;; esac")
            appendLine("      printf 'DB\\t%s\\t%s\\n' \"\${_f##*/}\" \"\$_sz\"")
            appendLine("    done")
            appendLine("  fi")
            appendLine("  if [ -d \"\$_root/files\" ]; then")
            appendLine("    for _f in \"\$_root/files\"/*; do")
            appendLine("      [ -f \"\$_f\" ] || continue")
            appendLine("      _sz=\$(stat -c %s \"\$_f\" 2>/dev/null)")
            appendLine("      case \"\$_sz\" in ''|*[!0-9]*) _sz=0;; esac")
            appendLine("      printf 'FL\\t%s\\t%s\\n' \"\${_f##*/}\" \"\$_sz\"")
            appendLine("    done")
            appendLine("  fi")
            appendLine("  return 0")
            appendLine("}")
            appendLine("_gas_scan")
        }
    }
}