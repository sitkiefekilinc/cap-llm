package com.google.mediapipe.examples.llminference.data

import android.content.Context

object ApiKeyManager {
    private const val PREF_NAME = "app_prefs"
    private const val KEY_CLAUDE_API = "claude_api_key"

    fun getApiKey(context: Context): String =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CLAUDE_API, "") ?: ""

    fun saveApiKey(context: Context, key: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_CLAUDE_API, key).apply()
    }

    fun hasApiKey(context: Context): Boolean = getApiKey(context).isNotBlank()
}
