package com.novraai.newsbot

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object SyncEngine {
    private val isRunning = AtomicBoolean(false)

    fun isBusy(): Boolean = isRunning.get()

    suspend fun runSync(context: Context, triggerLabel: String = "Manuel"): Boolean {
        if (!isRunning.compareAndSet(false, true)) {
            return false
        }

        val store = ConfigStore(context)
        val log: (String, String) -> Unit = { level, msg ->
            store.appendLog(level, msg)
        }

        return try {
            try {
                File(context.filesDir, "last_raw_timeline.json").delete()
            } catch (_: Exception) {
            }

            store.updateStats(status = "RUNNING", message = "$triggerLabel senkronizasyon sürüyor...", updateTime = false)
            log("INFO", "[$triggerLabel] Haber çekme başlatıldı.")

            if (!store.hasCookies()) {
                val msg = "TWITTER_COOKIES eksik! Ayarlar'dan cookies.json ekleyin."
                log("ERROR", msg)
                store.updateStats("ERROR", msg)
                return false
            }
            if (!store.hasFirebaseKey()) {
                val msg = "Firebase servis anahtarı eksik! Ayarlar'dan firebase-key.json ekleyin."
                log("ERROR", msg)
                store.updateStats("ERROR", msg)
                return false
            }

            val listCfg = store.getListConfig()
            val fetcher = XTimelineFetcher(context)
            val fetchResult = fetcher.fetchListTimeline(listCfg.url, store.cookiesJson, log)

            if (fetchResult is FetchResult.Error) {
                log("ERROR", fetchResult.reason)
                store.updateStats("ERROR", fetchResult.reason)
                return false
            }

            val rawJson = (fetchResult as FetchResult.Success).rawJson
            val res = withContext(Dispatchers.IO) {
                val (detectedListName, entries) = NewsExtractor.parseTimelineEntries(rawJson)
                val finalCfg = if (!detectedListName.isNullOrBlank() && store.listName.isBlank()) {
                    listCfg.copy(name = detectedListName, category = ConfigStore.slugify(detectedListName))
                } else {
                    listCfg
                }

                if (entries.isEmpty()) {
                    log("WARN", "Liste API yanıtında TimelineAddEntries bulunamadı.")
                    return@withContext SyncCounts(0, 0, 0, 0, 0, 0)
                }

                val extractedDocs = entries.mapNotNull { entry ->
                    NewsExtractor.extractFullNewsData(
                        entry = entry,
                        listConfig = finalCfg,
                        retentionDays = store.retentionDays
                    )
                }

                val firestore = FirestoreRestClient(store.firebaseKeyJson)

                if (extractedDocs.isEmpty()) {
                    val deletedOnly = firestore.deleteExpiredNews(store.mainCollection, store.retentionDays)
                    log("WARN", "${entries.size} giriş tarandı ancak son ${store.retentionDays} güne ait haber bulunamadı.")
                    return@withContext SyncCounts(0, 0, 0, deletedOnly, 0, 0)
                }

                val totalPhotos = extractedDocs.sumOf { (it["image_count"] as? Int) ?: 0 }
                val totalVideos = extractedDocs.sumOf { (it["video_count"] as? Int) ?: 0 }

                log(
                    "INFO",
                    "${extractedDocs.size} haber ayrıştırıldı ($totalPhotos görsel, $totalVideos video) — Firestore'a yazılıyor..."
                )
                val (savedCount, updatedCount) = firestore.saveNewsBatch(
                    newsDocs = extractedDocs,
                    saveMode = store.saveMode,
                    mainCollection = store.mainCollection
                )

                val deletedCount = firestore.deleteExpiredNews(store.mainCollection, store.retentionDays)
                if (deletedCount > 0) {
                    log("INFO", "2 günlük temizleme: $deletedCount eski/hatalı kayıt silindi.")
                }
                SyncCounts(savedCount, updatedCount, extractedDocs.size, deletedCount, totalPhotos, totalVideos)
            }

            val summary = "${res.saved} yeni, ${res.updated} güncellendi (${res.photos} görsel • ${res.videos} video)" +
                if (res.deleted > 0) " • ${res.deleted} eski silindi" else ""
            log("SUCCESS", "Tamamlandı: $summary")
            store.updateStats(
                status = if (res.tweets > 0) "SUCCESS" else "WARN",
                message = summary,
                saved = res.saved,
                updated = res.updated,
                tweets = res.tweets,
                deleted = res.deleted
            )
            res.tweets > 0
        } catch (e: Exception) {
            val err = "Hata: ${e.message ?: e.javaClass.simpleName}"
            log("ERROR", err)
            store.updateStats("ERROR", err)
            false
        } finally {
            isRunning.set(false)
        }
    }

    private data class SyncCounts(
        val saved: Int,
        val updated: Int,
        val tweets: Int,
        val deleted: Int,
        val photos: Int,
        val videos: Int
    )
}
