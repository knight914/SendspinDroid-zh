package com.sendspindroid.lite

import android.content.Context
import android.content.SharedPreferences

/** Persisted configuration for the lite client. */
class LiteConfig(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("sendspin_lite", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = prefs.getString(KEY_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_URL, value).apply()

    var token: String
        get() = prefs.getString(KEY_TOKEN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_TOKEN, value).apply()

    var playerName: String
        get() = prefs.getString(KEY_NAME, DEFAULT_NAME) ?: DEFAULT_NAME
        set(value) = prefs.edit().putString(KEY_NAME, value).apply()

    val isConfigured: Boolean
        get() = serverUrl.isNotBlank()

    companion object {
        private const val KEY_URL = "server_url"
        private const val KEY_TOKEN = "token"
        private const val KEY_NAME = "player_name"
        const val DEFAULT_NAME = "X08E Sendspin Lite"
    }
}
