package com.gameaccountswitcher.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 账号槽位表（表名：account_slots）。
 *
 * 外键关联 [GameProfile]（`game_profiles.id`），删除游戏时 CASCADE 级联删除槽位。
 *
 * @property id 主键，自增
 * @property gameId 外键，关联 `game_profiles.id`
 * @property alias 账号备注名（如：大号-主C）
 * @property groupName 分组/区服，默认 "默认分组"
 * @property isDoneToday 今日日常是否已完成，默认 false
 * @property backupDir 快照目录绝对路径：`<app.filesDir>/backups/<gameId>/<slotId>`
 * @property lastUsedTime 上次切换时间戳（毫秒），0 表示从未使用
 */
@Entity(
    tableName = "account_slots",
    foreignKeys = [
        ForeignKey(
            entity = GameProfile::class,
            parentColumns = ["id"],
            childColumns = ["gameId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["gameId"])]
)
data class AccountSlot(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val gameId: Long,
    val alias: String,
    val groupName: String = DEFAULT_GROUP_NAME,
    val isDoneToday: Boolean = false,
    val backupDir: String = "",
    val lastUsedTime: Long = 0L
) {
    companion object {
        const val DEFAULT_GROUP_NAME = "默认分组"
    }
}