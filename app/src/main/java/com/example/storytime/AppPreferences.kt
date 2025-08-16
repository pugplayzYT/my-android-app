package com.example.storytime

import android.content.Context
import android.content.SharedPreferences

object AppPreferences {
    private const val NAME = "StoryTimePrefs"
    private const val MODE = Context.MODE_PRIVATE
    private lateinit var preferences: SharedPreferences

    // Existing Keys
    private const val IS_LOW_BANDWIDTH = "is_low_bandwidth"
    private const val USERNAME = "username"
    private const val IS_PRO_USER = "is_pro_user"

    // New Keys
    private const val PASSWORD = "password" // For auto-login
    private const val IS_DATA_BLOCKED = "is_data_blocked"
    private const val BLOCK_START_TIME = "block_start_time"


    fun init(context: Context) {
        preferences = context.getSharedPreferences(NAME, MODE)
    }

    private inline fun SharedPreferences.edit(operation: (SharedPreferences.Editor) -> Unit) {
        val editor = edit()
        operation(editor)
        editor.apply()
    }

    var isLowBandwidth: Boolean
        get() = preferences.getBoolean(IS_LOW_BANDWIDTH, false)
        set(value) = preferences.edit { it.putBoolean(IS_LOW_BANDWIDTH, value) }

    var username: String?
        get() = preferences.getString(USERNAME, null)
        set(value) = preferences.edit { it.putString(USERNAME, value) }

    var password: String?
        get() = preferences.getString(PASSWORD, null)
        set(value) = preferences.edit { it.putString(PASSWORD, value) }

    var isProUser: Boolean
        get() = preferences.getBoolean(IS_PRO_USER, false)
        set(value) = preferences.edit { it.putBoolean(IS_PRO_USER, value) }

    var isDataBlocked: Boolean
        get() = preferences.getBoolean(IS_DATA_BLOCKED, false)
        set(value) = preferences.edit { it.putBoolean(IS_DATA_BLOCKED, value) }

    var blockStartTime: Long
        get() = preferences.getLong(BLOCK_START_TIME, 0)
        set(value) = preferences.edit { it.putLong(BLOCK_START_TIME, value) }


    fun logout() {
        preferences.edit {
            it.remove(USERNAME)
            it.remove(PASSWORD)
            it.remove(IS_PRO_USER)
        }
    }

    fun clearBlock() {
        preferences.edit {
            it.remove(IS_DATA_BLOCKED)
            it.remove(BLOCK_START_TIME)
        }
    }
}