package com.gameaccountswitcher.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 游戏配置表（表名：game_profiles）。
 *
 * @property id 主键，自增
 * @property name 游戏名称（如：XX游戏）
 * @property packageName 游戏包名（唯一索引）
 * @property targetPathsJson JSON 数组字符串，存储需要替换的路径。
 *   元素可以是相对 `/data/data/<packageName>/` 的相对路径（如 `shared_prefs/user.xml`），
 *   也可以是以 `/` 开头的绝对路径（如 `/sdcard/Android/data/xxx/files/login.dat`）。
 * @property backupBeforeSwitch 默认 true：切换前自动把当前账号最新文件回写到原槽位
 * @property clearCache 默认 false：切换时清空 `cache/` 和 `code_cache/`
 * @property autoLaunch 默认 true：切换完成后自动启动游戏
 * @property activeSlotId 当前生效的账号槽位 ID，可空
 */
@Entity(
    tableName = "game_profiles",
    indices = [Index(value = ["packageName"], unique = true)]
)
data class GameProfile(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val packageName: String,
    val targetPathsJson: String = "[]",
    val backupBeforeSwitch: Boolean = true,
    val clearCache: Boolean = false,
    val autoLaunch: Boolean = true,
    val activeSlotId: Long? = null
)

/** 把 `targetPathsJson` 解析为路径列表（解析失败时返回空列表）。 */
fun GameProfile.targetPaths(): List<String> = Converters.decodeStringList(targetPathsJson)

/** 把路径列表序列化为 `targetPathsJson`（会做去空、去重、trim）。 */
fun encodeTargetPathsJson(paths: List<String>): String =
    Converters.encodeStringList(paths.map { it.trim() }.filter { it.isNotEmpty() }.distinct())