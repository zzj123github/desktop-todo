package com.lazasons.desktoptodo.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import org.json.JSONObject
import java.io.File
import java.util.UUID

object SyncConfig {
    private const val PREFS = "desk_sync"

    fun deviceId(context: Context): String {
        val prefs = plain(context)
        val existing = prefs.getString("deviceId", null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString("deviceId", created).apply()
        return created
    }

    fun cursor(context: Context): Long = plain(context).getLong("cursor", 0L)

    fun setCursor(context: Context, cursor: Long) {
        plain(context).edit().putLong("cursor", cursor).apply()
    }

    fun needsBootstrap(context: Context): Boolean = !plain(context).getBoolean("bootstrapped", false)

    fun markBootstrapped(context: Context) {
        plain(context).edit().putBoolean("bootstrapped", true).apply()
    }

    fun rememberOk(context: Context) {
        plain(context).edit().putLong("lastOk", System.currentTimeMillis()).remove("lastError").apply()
    }

    fun rememberError(context: Context, message: String) {
        plain(context).edit().putString("lastError", message.take(500)).apply()
    }

    /** 没有 sync.json 就不同步。口令读进加密存储。 */
    fun load(context: Context): Pair<String, String>? {
        val file = File(context.filesDir, "sync.json")
        if (!file.exists()) return null
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        val serverUrl = json.optString("serverUrl").trim().trimEnd('/')
        if (serverUrl.isBlank() || !allowedUrl(serverUrl)) return null
        val fromFile = json.optString("token")
        val token = encryptedToken(context) ?: fromFile
        if (token.isBlank()) return null
        if (fromFile.isNotBlank() && encryptedToken(context) == null) {
            runCatching { encryptedPrefs(context).edit().putString("token", fromFile).apply() }
        }
        return serverUrl to token
    }

    private fun allowedUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.startsWith("https://")) return true
        if (!lower.startsWith("http://")) return false
        return lower.startsWith("http://127.0.0.1") || lower.startsWith("http://localhost")
    }

    private fun encryptedToken(context: Context): String? =
        runCatching { encryptedPrefs(context).getString("token", null) }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun encryptedPrefs(context: Context): SharedPreferences {
        return EncryptedSharedPreferences.create(
            "desk_sync_secret",
            MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun plain(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
