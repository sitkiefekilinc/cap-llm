package com.google.mediapipe.examples.llminference.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Global, lightweight state holder for the Hugging Face login session.
 *
 * The UI observes [isLoggedIn] and [username]; [refresh] fetches the username
 * from `huggingface.co/api/whoami-v2` whenever the token changes.
 */
object HuggingFaceAuth {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val _username = MutableStateFlow<String?>(null)
    val username: StateFlow<String?> = _username.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    fun hasToken(context: Context): Boolean =
        !SecureStorage.getToken(context).isNullOrEmpty()

    suspend fun refresh(context: Context) {
        val token = SecureStorage.getToken(context)
        if (token.isNullOrEmpty()) {
            _username.value = null
            _isLoggedIn.value = false
            return
        }
        _isRefreshing.value = true
        try {
            val name = withContext(Dispatchers.IO) { fetchUsername(token) }
            if (name != null) {
                _username.value = name
                _isLoggedIn.value = true
            } else {
                // Token rejected by HF — clear it so the UI returns to "logged out".
                SecureStorage.removeToken(context)
                _username.value = null
                _isLoggedIn.value = false
            }
        } catch (_: Exception) {
            // Network failure: still treat as logged in (token present) but no name yet.
            _isLoggedIn.value = true
        } finally {
            _isRefreshing.value = false
        }
    }

    fun logout(context: Context) {
        SecureStorage.removeToken(context)
        _username.value = null
        _isLoggedIn.value = false
    }

    private fun fetchUsername(token: String): String? {
        val request = Request.Builder()
            .url("https://huggingface.co/api/whoami-v2")
            .addHeader("Authorization", "Bearer $token")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            return try {
                JSONObject(body).optString("name").ifBlank {
                    JSONObject(body).optString("fullname").ifBlank { null }
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
