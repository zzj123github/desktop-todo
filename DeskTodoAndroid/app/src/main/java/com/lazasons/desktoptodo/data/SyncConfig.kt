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

    fun needsBaseline(context: Context): Boolean = !plain(context).getBoolean("baselinePulled", false)

    fun markBaseline(context: Context) {
        plain(context).edit().putBoolean("baselinePulled", true).apply()
    }

    fun needsBootstrap(context: Context): Boolean = !plain(context).getBoolean("bootstrapped", false)

    fun markBootstrapped(context: Context) {
        plain(context).edit().putBoolean("bootstrapped", true).apply()
    }

    fun lastOk(context: Context): Long = plain(context).getLong("lastOk", 0L)

    fun rememberOk(context: Context) {
        plain(context).edit().putLong("lastOk", System.currentTimeMillis()).remove("lastError").apply()
    }

    fun rememberError(context: Context, message: String) {
        plain(context).edit().putString("lastError", message.take(500)).apply()
    }

    const val DEFAULT_SERVER = "https://114.132.50.18:8443"

    fun serverUrl(context: Context): String =
        plain(context).getString("serverUrl", null)?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
            ?: DEFAULT_SERVER

    fun hasToken(context: Context): Boolean = !encryptedToken(context).isNullOrBlank()

    /** 设置页保存的地址和令牌优先。没有时再读私有目录里的 sync.json。 */
    fun load(context: Context): Pair<String, String>? {
        val savedUrl = plain(context).getString("serverUrl", null)?.trim()?.trimEnd('/')
        val savedToken = encryptedToken(context)
        if (!savedUrl.isNullOrBlank() && !savedToken.isNullOrBlank() && allowedUrl(savedUrl)) {
            return savedUrl to savedToken
        }
        val file = File(context.filesDir, "sync.json")
        if (!file.exists()) return null
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        val serverUrl = json.optString("serverUrl").trim().trimEnd('/')
        if (serverUrl.isBlank() || !allowedUrl(serverUrl)) return null
        val fromFile = json.optString("token")
        val token = savedToken ?: fromFile
        if (token.isNullOrBlank()) return null
        if (fromFile.isNotBlank() && savedToken == null) {
            runCatching { encryptedPrefs(context).edit().putString("token", fromFile).apply() }
        }
        return serverUrl to token
    }

    /** 令牌留空且已经保存过时，沿用原来的令牌。返回 null 表示已保存。 */
    fun save(context: Context, serverUrl: String, token: String): String? {
        val url = serverUrl.trim().trimEnd('/')
        if (!allowedUrl(url)) return "同步地址必须是 HTTPS"
        val next = token.trim().ifBlank { encryptedToken(context).orEmpty() }
        if (next.isBlank()) return "请填写同步令牌"
        plain(context).edit().putString("serverUrl", url).apply()
        encryptedPrefs(context).edit().putString("token", next).apply()
        return null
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
