package com.gameaccountswitcher.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * 应用本地数据库：包含游戏配置表与账号槽位表（外键 CASCADE 删除）。
 */
@Database(
    entities = [GameProfile::class, AccountSlot::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun gameProfileDao(): GameProfileDao

    abstract fun accountSlotDao(): AccountSlotDao

    companion object {
        private const val DB_NAME = "game_account_switcher.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                ).build().also { INSTANCE = it }
            }
        }
    }
}