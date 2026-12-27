package com.gameaccountswitcher.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GameProfileDao {

    @Query("SELECT * FROM game_profiles ORDER BY id ASC")
    fun observeAll(): Flow<List<GameProfile>>

    @Query("SELECT * FROM game_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): GameProfile?

    @Query("SELECT * FROM game_profiles WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): GameProfile?

    /** 包名唯一索引冲突时抛 SQLiteConstraintException，由调用方捕获提示。 */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(game: GameProfile): Long

    @Update
    suspend fun update(game: GameProfile)

    @Delete
    suspend fun delete(game: GameProfile)

    @Query("UPDATE game_profiles SET activeSlotId = :slotId WHERE id = :gameId")
    suspend fun updateActiveSlot(gameId: Long, slotId: Long?)
}