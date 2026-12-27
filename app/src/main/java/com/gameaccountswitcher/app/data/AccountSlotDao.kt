package com.gameaccountswitcher.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountSlotDao {

    /** 全部槽位（游戏管理页统计每个游戏的槽位数量用）。 */
    @Query("SELECT * FROM account_slots ORDER BY id ASC")
    fun observeAll(): Flow<List<AccountSlot>>

    /** 槽位列表：最近使用过的排在前面，从未使用的按 id 升序排在后面。 */
    @Query(
        "SELECT * FROM account_slots WHERE gameId = :gameId " +
            "ORDER BY CASE WHEN lastUsedTime > 0 THEN 0 ELSE 1 END, lastUsedTime DESC, id ASC"
    )
    fun observeByGame(gameId: Long): Flow<List<AccountSlot>>

    @Query("SELECT * FROM account_slots WHERE gameId = :gameId ORDER BY id ASC")
    suspend fun getByGame(gameId: Long): List<AccountSlot>

    @Query("SELECT * FROM account_slots WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AccountSlot?

    @Query("SELECT COUNT(*) FROM account_slots WHERE gameId = :gameId")
    suspend fun countByGame(gameId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(slot: AccountSlot): Long

    @Update
    suspend fun update(slot: AccountSlot)

    @Query("UPDATE account_slots SET alias = :alias, groupName = :groupName WHERE id = :id")
    suspend fun updateAliasAndGroup(id: Long, alias: String, groupName: String)

    @Query("UPDATE account_slots SET backupDir = :backupDir WHERE id = :id")
    suspend fun updateBackupDir(id: Long, backupDir: String)

    @Query("UPDATE account_slots SET isDoneToday = :done WHERE id = :id")
    suspend fun setDoneToday(id: Long, done: Boolean)

    @Query("UPDATE account_slots SET lastUsedTime = :time WHERE id = :id")
    suspend fun updateLastUsedTime(id: Long, time: Long)

    /** 一键重置所有账号的「今日已完成」，返回受影响行数。 */
    @Query("UPDATE account_slots SET isDoneToday = 0 WHERE isDoneToday = 1")
    suspend fun resetAllDoneToday(): Int

    @Delete
    suspend fun delete(slot: AccountSlot)

    @Query("DELETE FROM account_slots WHERE gameId = :gameId")
    suspend fun deleteByGame(gameId: Long)
}