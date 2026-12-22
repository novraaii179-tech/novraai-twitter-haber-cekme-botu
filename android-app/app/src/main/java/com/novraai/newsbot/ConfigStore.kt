package com.novraai.newsbot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LogEntry(
    val timestamp: String,
    val level: String, // "INFO", "SUCCESS", "WARN", "ERROR"
    val message: String
)

data class BotStats(
    val lastRunTime: String = "Henüz çalışmadı",
    val lastStatus: String = "IDLE", // IDLE, RUNNING, SUCCESS, WARN, ERROR
    val lastMessage: String = "Hazır. Çerez ve Firebase anahtarını ekleyip başlatın.",
    val lastSaved: Int = 0,
    val lastUpdated: Int = 0,
    val lastTweetCount: Int = 0,
    val lastDeleted: Int = 0,
    val totalSaved: Int = 0,
    val totalUpdated: Int = 0
)

data class TwitterListConfig(
    val listId: String,
    val url: String,
    val name: String,
    val category: String
)

class ConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("novra_news_bot_prefs", Context.MODE_PRIVATE)

    var cookiesJson: String
        get() = prefs.getString("cookies_json", "") ?: ""
        set(value) = prefs.edit().putString("cookies_json", value.trim()).apply()

    var firebaseKeyJson: String
        get() = prefs.getString("firebase_key_json", "") ?: ""
        set(value) = prefs.edit().putString("firebase_key_json", value.trim()).apply()

    var listUrl: String
        get() = prefs.getString("list_url", DEFAULT_LIST_URL) ?: DEFAULT_LIST_URL
        set(value) = prefs.edit().putString("list_url", value.trim()).apply()

    var listName: String
        get() = prefs.getString("list_name", DEFAULT_LIST_NAME) ?: DEFAULT_LIST_NAME
        set(value) = prefs.edit().putString("list_name", value.trim()).apply()

    var category: String
        get() = prefs.getString("category", DEFAULT_CATEGORY) ?: DEFAULT_CATEGORY
        set(value) = prefs.edit().putString("category", slugify(value.trim())).apply()

    var intervalMinutes: Int
        get() = prefs.getInt("interval_minutes", 15).coerceAtLeast(15)
        set(value) = prefs.edit().putInt("interval_minutes", value.coerceAtLeast(15)).apply()

    var retentionDays: Int
        get() = prefs.getInt("retention_days", 2).coerceIn(1, 30)
        set(value) = prefs.edit().putInt("retention_days", value.coerceIn(1, 30)).apply()

    var saveMode: String
        get() = prefs.getString("save_mode", "both") ?: "both"
        set(value) = prefs.edit().putString("save_mode", value.lowercase(Locale.ROOT)).apply()

    var mainCollection: String
        get() = prefs.getString("main_collection", "haberler") ?: "haberler"
        set(value) = prefs.edit().putString("main_collection", value.trim().ifEmpty { "haberler" }).apply()

    var autoSyncEnabled: Boolean
        get() = prefs.getBoolean("auto_sync_enabled", false)
        set(value) = prefs.edit().putBoolean("auto_sync_enabled", value).apply()

    var darkMode: Boolean
        get() = prefs.getBoolean("dark_mode", true)
        set(value) = prefs.edit().putBoolean("dark_mode", value).apply()

    fun getListConfig(): TwitterListConfig {
        val raw = listUrl.ifBlank { DEFAULT_LIST_URL }
        val listId = extractListId(raw) ?: DEFAULT_LIST_ID
        val normalizedUrl = if (raw.startsWith("http")) raw else "https://x.com/i/lists/$listId"
        val cleanName = listName.ifBlank { DEFAULT_LIST_NAME }
        val cleanCategory = category.ifBlank { slugify(cleanName) }
        return TwitterListConfig(listId, normalizedUrl, cleanName, cleanCategory)
    }

    fun getStats(): BotStats = BotStats(
        lastRunTime = prefs.getString("stat_last_run_time", "Henüz çalışmadı") ?: "Henüz çalışmadı",
        lastStatus = prefs.getString("stat_last_status", "IDLE") ?: "IDLE",
        lastMessage = prefs.getString("stat_last_message", "Hazır. Çerez ve Firebase anahtarını ekleyip başlatın.") ?: "",
        lastSaved = prefs.getInt("stat_last_saved", 0),
        lastUpdated = prefs.getInt("stat_last_updated", 0),
        lastTweetCount = prefs.getInt("stat_last_tweets", 0),
        lastDeleted = prefs.getInt("stat_last_deleted", 0),
        totalSaved = prefs.getInt("stat_total_saved", 0),
        totalUpdated = prefs.getInt("stat_total_updated", 0)
    )

    fun updateStats(
        status: String,
        message: String,
        saved: Int? = null,
        updated: Int? = null,
        tweets: Int? = null,
        deleted: Int? = null,
        updateTime: Boolean = true
    ) {
        val editor = prefs.edit()
        editor.putString("stat_last_status", status)
        editor.putString("stat_last_message", message)
        if (updateTime) {
            editor.putString("stat_last_run_time", nowFormatted())
        }
        if (saved != null) {
            editor.putInt("stat_last_saved", saved)
            editor.putInt("stat_total_saved", prefs.getInt("stat_total_saved", 0) + saved)
        }
        if (updated != null) {
            editor.putInt("stat_last_updated", updated)
            editor.putInt("stat_total_updated", prefs.getInt("stat_total_updated", 0) + updated)
        }
        if (tweets != null) editor.putInt("stat_last_tweets", tweets)
        if (deleted != null) editor.putInt("stat_last_deleted", deleted)
        editor.apply()
    }

    fun getLogs(): List<LogEntry> {
        val raw = prefs.getString("logs_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        LogEntry(
                            timestamp = obj.optString("t"),
                            level = obj.optString("l", "INFO"),
                            message = obj.optString("m")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun appendLog(level: String, message: String) {
        val current = getLogs().toMutableList()
        current.add(0, LogEntry(nowTimeOnly(), level, message))
        val trimmed = if (current.size > 120) current.subList(0, 120) else current
        val arr = JSONArray()
        for (entry in trimmed) {
            arr.put(
                JSONObject()
                    .put("t", entry.timestamp)
                    .put("l", entry.level)
                    .put("m", entry.message)
            )
        }
        prefs.edit().putString("logs_json", arr.toString()).apply()
    }

    fun clearLogs() {
        prefs.edit().putString("logs_json", "[]").apply()
    }

    fun hasCookies(): Boolean = cookiesJson.isNotBlank() && (cookiesJson.startsWith("[") || cookiesJson.startsWith("{"))
    fun hasFirebaseKey(): Boolean = firebaseKeyJson.isNotBlank() && firebaseKeyJson.contains("private_key") && firebaseKeyJson.contains("client_email")

    fun cookieSummary(): String {
        if (!hasCookies()) return "Eksik"
        return try {
            var count = 0
            var hasAuth = false
            var hasCt0 = false
            if (cookiesJson.startsWith("[")) {
                val arr = JSONArray(cookiesJson)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("name")
                    if (name.isNotBlank()) {
                        count++
                        if (name == "auth_token") hasAuth = true
                        if (name == "ct0") hasCt0 = true
                    }
                }
            } else {
                val obj = JSONObject(cookiesJson)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    count++
                    if (k == "auth_token") hasAuth = true
                    if (k == "ct0") hasCt0 = true
                }
            }
            when {
                hasAuth && hasCt0 -> "Hazır ($count çerez)"
                hasAuth -> "ct0 eksik ($count çerez)"
                else -> "auth_token eksik ($count çerez)"
            }
        } catch (_: Exception) {
            "Geçersiz JSON"
        }
    }

    fun firebaseProjectId(): String {
        if (!hasFirebaseKey()) return "Bağlı değil"
        return try {
            JSONObject(firebaseKeyJson).optString("project_id", "Yapılandırıldı")
        } catch (_: Exception) {
            "Geçersiz JSON"
        }
    }

    companion object {
        const val DEFAULT_LIST_ID = "1975820683461460354"
        const val DEFAULT_LIST_URL = "https://x.com/i/lists/1975820683461460354"
        const val DEFAULT_LIST_NAME = "Gündem ve Haberler"
        const val DEFAULT_CATEGORY = "gundem"

        fun extractListId(urlOrId: String): String? {
            val clean = urlOrId.trim()
            if (clean.all { it.isDigit() } && clean.isNotEmpty()) return clean
            Regex("""lists?/(\d+)""").find(clean)?.groupValues?.get(1)?.let { return it }
            Regex("""(\d{10,25})""").find(clean)?.groupValues?.get(1)?.let { return it }
            return null
        }

        fun slugify(text: String): String {
            if (text.isBlank()) return "genel"
            val normalized = text
                .replace('ç', 'c').replace('Ç', 'c')
                .replace('ğ', 'g').replace('Ğ', 'g')
                .replace('ı', 'i').replace('I', 'i').replace('İ', 'i')
                .replace('ö', 'o').replace('Ö', 'o')
                .replace('ş', 's').replace('Ş', 's')
                .replace('ü', 'u').replace('Ü', 'u')
                .lowercase(Locale.ROOT)
                .replace(Regex("""[^a-z0-9\-_]+"""), "-")
                .replace(Regex("""-+"""), "-")
                .trim('-')
            return normalized.ifBlank { "genel" }
        }

        fun nowFormatted(): String =
            SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale("tr", "TR")).format(Date())

        fun nowTimeOnly(): String =
            SimpleDateFormat("HH:mm:ss", Locale("tr", "TR")).format(Date())
    }
}
