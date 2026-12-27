package com.gameaccountswitcher.app.data

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Room TypeConverter：使用 gson 在 `List<String>` 与 JSON 字符串之间转换。
 */
class Converters {

    @TypeConverter
    fun fromStringList(value: List<String>?): String = encodeStringList(value ?: emptyList())

    @TypeConverter
    fun toStringList(value: String?): List<String> = decodeStringList(value)

    companion object {
        private val GSON = Gson()
        private val STRING_LIST_TYPE = object : TypeToken<List<String>>() {}.type

        fun encodeStringList(list: List<String>): String = GSON.toJson(list)

        fun decodeStringList(json: String?): List<String> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val parsed: List<String>? = GSON.fromJson(json, STRING_LIST_TYPE)
                parsed ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}