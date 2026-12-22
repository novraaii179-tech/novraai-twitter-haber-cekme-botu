package com.novraai.newsbot

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.round

object NewsExtractor {

    private val TURKISH_PROVINCES = listOf(
        "Adana", "Adıyaman", "Afyonkarahisar", "Ağrı", "Aksaray", "Amasya", "Ankara", "Antalya",
        "Ardahan", "Artvin", "Aydın", "Balıkesir", "Bartın", "Batman", "Bayburt", "Bilecik",
        "Bingöl", "Bitlis", "Bolu", "Burdur", "Bursa", "Çanakkale", "Çankırı", "Çorum",
        "Denizli", "Diyarbakır", "Düzce", "Edirne", "Elazığ", "Erzincan", "Erzurum", "Eskişehir",
        "Gaziantep", "Giresun", "Gümüşhane", "Hakkari", "Hatay", "Iğdır", "Isparta", "İstanbul",
        "İzmir", "Kahramanmaraş", "Karabük", "Karaman", "Kars", "Kastamonu", "Kayseri", "Kırıkkale",
        "Kırklareli", "Kırşehir", "Kilis", "Kocaeli", "Konya", "Kütahya", "Malatya", "Manisa",
        "Mardin", "Mersin", "Muğla", "Muş", "Nevşehir", "Niğde", "Ordu", "Osmaniye",
        "Rize", "Sakarya", "Samsun", "Siirt", "Sinop", "Sivas", "Şanlıurfa", "Şırnak",
        "Tekirdağ", "Tokat", "Trabzon", "Tunceli", "Uşak", "Van", "Yalova", "Yozgat", "Zonguldak"
    )

    private val TURKISH_DISTRICT_MAP: Map<String, Pair<String, String>> = mapOf(
        "kahta" to ("Adıyaman" to "Kahta"), "besni" to ("Adıyaman" to "Besni"),
        "golbasi" to ("Adıyaman" to "Gölbaşı"), "gerger" to ("Adıyaman" to "Gerger"),
        "sincik" to ("Adıyaman" to "Sincik"), "celikhan" to ("Adıyaman" to "Çelikhan"),
        "tut" to ("Adıyaman" to "Tut"), "samsat" to ("Adıyaman" to "Samsat"),
        "kadikoy" to ("İstanbul" to "Kadıköy"), "besiktas" to ("İstanbul" to "Beşiktaş"),
        "sisli" to ("İstanbul" to "Şişli"), "uskudar" to ("İstanbul" to "Üsküdar"),
        "bakirkoy" to ("İstanbul" to "Bakırköy"), "sariyer" to ("İstanbul" to "Sarıyer"),
        "fatih" to ("İstanbul" to "Fatih"), "beyoglu" to ("İstanbul" to "Beyoğlu"),
        "maltepe" to ("İstanbul" to "Maltepe"), "pendik" to ("İstanbul" to "Pendik"),
        "kartal" to ("İstanbul" to "Kartal"), "atasehir" to ("İstanbul" to "Ataşehir"),
        "beylikduzu" to ("İstanbul" to "Beylikdüzü"), "esenyurt" to ("İstanbul" to "Esenyurt"),
        "bagcilar" to ("İstanbul" to "Bağcılar"), "umraniye" to ("İstanbul" to "Ümraniye"),
        "zeytinburnu" to ("İstanbul" to "Zeytinburnu"), "kucukcekmece" to ("İstanbul" to "Küçükçekmece"),
        "basaksehir" to ("İstanbul" to "Başakşehir"), "tuzla" to ("İstanbul" to "Tuzla"),
        "silivri" to ("İstanbul" to "Silivri"), "catalca" to ("İstanbul" to "Çatalca"),
        "buyukcekmece" to ("İstanbul" to "Büyükçekmece"), "avcilar" to ("İstanbul" to "Avcılar"),
        "arnavutkoy" to ("İstanbul" to "Arnavutköy"), "sancaktepe" to ("İstanbul" to "Sancaktepe"),
        "sultanbeyli" to ("İstanbul" to "Sultanbeyli"),
        "cankaya" to ("Ankara" to "Çankaya"), "kecioren" to ("Ankara" to "Keçiören"),
        "yenimahalle" to ("Ankara" to "Yenimahalle"), "mamak" to ("Ankara" to "Mamak"),
        "etimesgut" to ("Ankara" to "Etimesgut"), "sincan" to ("Ankara" to "Sincan"),
        "altindag" to ("Ankara" to "Altındağ"), "pursaklar" to ("Ankara" to "Pursaklar"),
        "polatli" to ("Ankara" to "Polatlı"), "beypazari" to ("Ankara" to "Beypazarı"),
        "kizilcahamam" to ("Ankara" to "Kızılcahamam"),
        "karsiyaka" to ("İzmir" to "Karşıyaka"), "bornova" to ("İzmir" to "Bornova"),
        "cigli" to ("İzmir" to "Çiğli"), "buca" to ("İzmir" to "Buca"),
        "gaziemir" to ("İzmir" to "Gaziemir"), "urla" to ("İzmir" to "Urla"),
        "karabaglar" to ("İzmir" to "Karabağlar"), "bayrakli" to ("İzmir" to "Bayraklı"),
        "menemen" to ("İzmir" to "Menemen"), "torbali" to ("İzmir" to "Torbalı"),
        "cesme" to ("İzmir" to "Çeşme"), "aliaga" to ("İzmir" to "Aliağa"),
        "bergama" to ("İzmir" to "Bergama"), "seferihisar" to ("İzmir" to "Seferihisar"),
        "selcuk" to ("İzmir" to "Selçuk"),
        "nilufer" to ("Bursa" to "Nilüfer"), "osmangazi" to ("Bursa" to "Osmangazi"),
        "yildirim" to ("Bursa" to "Yıldırım"), "mudanya" to ("Bursa" to "Mudanya"),
        "gemlik" to ("Bursa" to "Gemlik"), "inegol" to ("Bursa" to "İnegöl"),
        "orhangazi" to ("Bursa" to "Orhangazi"), "karacabey" to ("Bursa" to "Karacabey"),
        "iznik" to ("Bursa" to "İznik"),
        "muratpasa" to ("Antalya" to "Muratpaşa"), "konyaalti" to ("Antalya" to "Konyaaltı"),
        "kepez" to ("Antalya" to "Kepez"), "alanya" to ("Antalya" to "Alanya"),
        "manavgat" to ("Antalya" to "Manavgat"), "kas" to ("Antalya" to "Kaş"),
        "kemer" to ("Antalya" to "Kemer"), "serik" to ("Antalya" to "Serik"),
        "kumluca" to ("Antalya" to "Kumluca"), "finike" to ("Antalya" to "Finike"),
        "gazipasa" to ("Antalya" to "Gazipaşa"),
        "seyhan" to ("Adana" to "Seyhan"), "cukurova" to ("Adana" to "Çukurova"),
        "yuregir" to ("Adana" to "Yüreğir"), "saricam" to ("Adana" to "Sarıçam"),
        "ceyhan" to ("Adana" to "Ceyhan"), "kozan" to ("Adana" to "Kozan"),
        "selcuklu" to ("Konya" to "Selçuklu"), "meram" to ("Konya" to "Meram"),
        "karatay" to ("Konya" to "Karatay"), "eregli" to ("Konya" to "Ereğli"),
        "aksehir" to ("Konya" to "Akşehir"), "beysehir" to ("Konya" to "Beyşehir"),
        "sahinbey" to ("Gaziantep" to "Şahinbey"), "sehitkamil" to ("Gaziantep" to "Şehitkamil"),
        "nizip" to ("Gaziantep" to "Nizip"), "islahiye" to ("Gaziantep" to "İslahiye"),
        "haliliye" to ("Şanlıurfa" to "Haliliye"), "eyyubiye" to ("Şanlıurfa" to "Eyyübiye"),
        "karakopru" to ("Şanlıurfa" to "Karaköprü"), "siverek" to ("Şanlıurfa" to "Siverek"),
        "viransehir" to ("Şanlıurfa" to "Viranşehir"), "birecik" to ("Şanlıurfa" to "Birecik"),
        "suruc" to ("Şanlıurfa" to "Suruç"), "ceylanpinar" to ("Şanlıurfa" to "Ceylanpınar"),
        "bodrum" to ("Muğla" to "Bodrum"), "fethiye" to ("Muğla" to "Fethiye"),
        "marmaris" to ("Muğla" to "Marmaris"), "mentese" to ("Muğla" to "Menteşe"),
        "milas" to ("Muğla" to "Milas"), "datca" to ("Muğla" to "Datça"),
        "efeler" to ("Aydın" to "Efeler"), "kusadasi" to ("Aydın" to "Kuşadası"),
        "didim" to ("Aydın" to "Didim"), "soke" to ("Aydın" to "Söke"), "nazilli" to ("Aydın" to "Nazilli"),
        "izmit" to ("Kocaeli" to "İzmit"), "gebze" to ("Kocaeli" to "Gebze"),
        "darica" to ("Kocaeli" to "Darıca"), "korfez" to ("Kocaeli" to "Körfez"), "golcuk" to ("Kocaeli" to "Gölcük"),
        "suleymanpasa" to ("Tekirdağ" to "Süleymanpaşa"), "corlu" to ("Tekirdağ" to "Çorlu"),
        "cerkezkoy" to ("Tekirdağ" to "Çerkezköy"),
        "bandirma" to ("Balıkesir" to "Bandırma"), "edremit" to ("Balıkesir" to "Edremit"), "ayvalik" to ("Balıkesir" to "Ayvalık"),
        "tarsus" to ("Mersin" to "Tarsus"), "anamur" to ("Mersin" to "Anamur"), "silifke" to ("Mersin" to "Silifke"),
        "iskenderun" to ("Hatay" to "İskenderun"), "antakya" to ("Hatay" to "Antakya"), "dortyol" to ("Hatay" to "Dörtyol"),
        "baglar" to ("Diyarbakır" to "Bağlar"), "kayapinar" to ("Diyarbakır" to "Kayapınar"),
        "sur" to ("Diyarbakır" to "Sur"), "ergani" to ("Diyarbakır" to "Ergani"), "bismil" to ("Diyarbakır" to "Bismil"),
        "ortahisar" to ("Trabzon" to "Ortahisar"), "akcaabat" to ("Trabzon" to "Akçaabat"), "yomra" to ("Trabzon" to "Yomra"),
        "ilkadim" to ("Samsun" to "İlkadım"), "atakum" to ("Samsun" to "Atakum"),
        "bafra" to ("Samsun" to "Bafra"), "carsamba" to ("Samsun" to "Çarşamba"),
        "yunusemre" to ("Manisa" to "Yunusemre"), "akhisar" to ("Manisa" to "Akhisar"),
        "turgutlu" to ("Manisa" to "Turgutlu"), "salihli" to ("Manisa" to "Salihli"),
        "artuklu" to ("Mardin" to "Artuklu"), "kiziltepe" to ("Mardin" to "Kızıltepe"),
        "midyat" to ("Mardin" to "Midyat"), "nusaybin" to ("Mardin" to "Nusaybin"),
        "cizre" to ("Şırnak" to "Cizre"), "silopi" to ("Şırnak" to "Silopi"), "yuksekova" to ("Hakkari" to "Yüksekova"),
        "elbistan" to ("Kahramanmaraş" to "Elbistan"), "afsin" to ("Kahramanmaraş" to "Afşin"),
        "cayeli" to ("Rize" to "Çayeli"), "bulancak" to ("Giresun" to "Bulancak"),
        "unye" to ("Ordu" to "Ünye"), "fatsa" to ("Ordu" to "Fatsa")
    )

    private val AMBIGUOUS_PROVINCES = setOf("van", "mus", "ordu", "rize", "bolu", "kars", "siirt", "usak", "agri", "aydin", "bartin")
    private val AMBIGUOUS_DISTRICTS = setOf(
        "sur", "tut", "kas", "kumlu", "kartal", "fatih", "korfez", "cesme",
        "kemer", "of", "bor", "kale", "bulanik", "ovacik", "cinar", "saray", "yazihan", "mut"
    )

    private val trFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss")
        .withZone(ZoneId.of("Europe/Istanbul"))

    private fun normalizeTr(input: String): String = input
        .replace('ç', 'c').replace('Ç', 'c')
        .replace('ğ', 'g').replace('Ğ', 'g')
        .replace('ı', 'i').replace('I', 'i').replace('İ', 'i')
        .replace('ö', 'o').replace('Ö', 'o')
        .replace('ş', 's').replace('Ş', 's')
        .replace('ü', 'u').replace('Ü', 'u')
        .replace('â', 'a').replace('Â', 'a')
        .lowercase(Locale.ROOT)

    fun detectLocation(
        text: String,
        hashtags: List<String>,
        authorName: String,
        screenName: String
    ): Pair<String, String> {
        val normTags = hashtags.map { normalizeTr(it) }.toSet()

        for ((key, value) in TURKISH_DISTRICT_MAP) {
            if (key in normTags) return value
        }
        for (city in TURKISH_PROVINCES) {
            if (normalizeTr(city) in normTags) return city to "Merkez"
        }

        val normText = normalizeTr(text)
        for ((key, value) in TURKISH_DISTRICT_MAP) {
            val pattern = if (key in AMBIGUOUS_DISTRICTS) {
                Regex("""\b${Regex.escape(key)}(?:'(?:da|de|ta|te|ya|ye|a|e|nin|nun|in|un)\b|\s+(?:ilcesi|kaymakamligi|belediyesi)\b)""")
            } else {
                Regex("""\b${Regex.escape(key)}(?:'[a-z]+|\b)""")
            }
            if (pattern.containsMatchIn(normText)) return value
        }
        for (city in TURKISH_PROVINCES) {
            val cityNorm = normalizeTr(city)
            val pattern = if (cityNorm in AMBIGUOUS_PROVINCES) {
                Regex("""\b${Regex.escape(cityNorm)}(?:'(?:da|de|ta|te|dan|den|a|e|nin|nun|in|un)\b|\s+(?:valiligi|belediyesi|emniyet|jandarma|ili|ilinde)\b)""")
            } else {
                Regex("""\b${Regex.escape(cityNorm)}(?:'[a-z]+|\b)""")
            }
            if (pattern.containsMatchIn(normText)) return city to "Merkez"
        }

        val combinedAuthor = normalizeTr("$authorName $screenName").trim()
        if (combinedAuthor.isNotEmpty()) {
            for ((key, value) in TURKISH_DISTRICT_MAP) {
                if (Regex("""\b${Regex.escape(key)}\b""").containsMatchIn(combinedAuthor)) return value
            }
            for (city in TURKISH_PROVINCES) {
                val cityNorm = normalizeTr(city)
                val pattern = if (cityNorm in AMBIGUOUS_PROVINCES) {
                    Regex("""\b${Regex.escape(cityNorm)}(?:valiligi|belediyesi|ajans|haber)\b""")
                } else {
                    Regex("""\b${Regex.escape(cityNorm)}\b""")
                }
                if (pattern.containsMatchIn(combinedAuthor)) return city to "Merkez"
            }
        }
        return "" to ""
    }

    private fun collectEntriesRecursively(node: Any?, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                val kind = node.optString("type").ifBlank { node.optString("__typename") }
                if (kind == "TimelineAddEntries") {
                    val arr = node.optJSONArray("entries")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { out.add(it) }
                        }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectEntriesRecursively(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectEntriesRecursively(node.opt(i), out)
                }
            }
        }
    }

    private fun collectTweetResultsFallback(node: Any?, out: MutableList<JSONObject>, seenIds: MutableSet<String>) {
        when (node) {
            is JSONObject -> {
                val tr = node.optJSONObject("tweet_results")
                val res = tr?.optJSONObject("result")
                if (res != null) {
                    val inner = res.optJSONObject("tweet") ?: res
                    val id = inner.optString("rest_id").ifBlank {
                        inner.optJSONObject("legacy")?.optString("id_str").orEmpty()
                    }
                    val hasText = (inner.optJSONObject("details")?.has("full_text") == true) ||
                        (inner.optJSONObject("legacy")?.has("full_text") == true)
                    if (id.isNotBlank() && hasText && seenIds.add(id)) {
                        val syntheticEntry = JSONObject().put(
                            "content",
                            JSONObject().put("itemContent", JSONObject().put("tweet_results", tr))
                        )
                        out.add(syntheticEntry)
                        return
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k != "quoted_status_result" && k != "quoted_tweet_results") {
                        collectTweetResultsFallback(node.opt(k), out, seenIds)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectTweetResultsFallback(node.opt(i), out, seenIds)
                }
            }
        }
    }

    fun parseTimelineEntries(rawJson: String): Pair<String?, List<JSONObject>> {
        val root = JSONObject(rawJson)
        val dataObj = root.optJSONObject("data") ?: root
        val listObj = dataObj.optJSONObject("list_by_rest_id_v2")
            ?: dataObj.optJSONObject("list")
            ?: dataObj.optJSONObject("list_by_rest_id")
        val listName = listObj?.optString("name")?.takeIf { it.isNotBlank() }

        val entries = mutableListOf<JSONObject>()
        collectEntriesRecursively(dataObj, entries)
        if (entries.isEmpty()) collectEntriesRecursively(root, entries)
        if (entries.isEmpty()) collectTweetResultsFallback(dataObj, entries, mutableSetOf())
        if (entries.isEmpty()) collectTweetResultsFallback(root, entries, mutableSetOf())
        return listName to entries
    }

    private data class ParsedDate(
        val rfc2822: String,
        val isoUtc: String,
        val trFormatted: String,
        val epochSec: Long,
        val epochMs: Long
    )

    private fun resolvePublishDate(details: JSONObject?, legacy: JSONObject?): ParsedDate {
        val rfcFmt = SimpleDateFormat("EEE MMM dd HH:mm:ss Z yyyy", Locale.ENGLISH).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        // 1. Yeni v2 sema: details.created_at_ms (milisaniye epoch)
        val createdMs = details?.optLong("created_at_ms", 0L) ?: 0L
        if (createdMs > 1_000_000_000_000L) {
            val instant = Instant.ofEpochMilli(createdMs)
            return ParsedDate(
                rfc2822 = rfcFmt.format(Date(createdMs)),
                isoUtc = instant.toString(),
                trFormatted = trFormatter.format(instant),
                epochSec = instant.epochSecond,
                epochMs = createdMs
            )
        }

        // 2. Eski legacy.created_at string ("Wed Dec 23 00:04:22 +0000 2026")
        val rawStr = legacy?.optString("created_at").orEmpty().trim()
        if (rawStr.isNotEmpty()) {
            val instant = try {
                rfcFmt.parse(rawStr)?.toInstant()
            } catch (_: Exception) {
                try {
                    OffsetDateTime.parse(rawStr).toInstant()
                } catch (_: Exception) {
                    null
                }
            }
            if (instant != null) {
                return ParsedDate(
                    rfc2822 = rawStr,
                    isoUtc = instant.toString(),
                    trFormatted = trFormatter.format(instant),
                    epochSec = instant.epochSecond,
                    epochMs = instant.toEpochMilli()
                )
            }
        }

        val now = Instant.now()
        return ParsedDate(
            rfc2822 = rfcFmt.format(Date(now.toEpochMilli())),
            isoUtc = now.toString(),
            trFormatted = trFormatter.format(now),
            epochSec = now.epochSecond,
            epochMs = now.toEpochMilli()
        )
    }

    private data class MediaResult(
        val images: MutableList<String>,
        val videos: MutableList<String>,
        val thumbnails: MutableList<String>,
        val richMedia: MutableList<Map<String, Any?>>
    )

    private fun extractMediaFromTweetObject(tweet: JSONObject, legacy: JSONObject): MediaResult {
        val images = linkedSetOf<String>()
        val videos = linkedSetOf<String>()
        val thumbnails = linkedSetOf<String>()
        val rich = mutableListOf<Map<String, Any?>>()

        // Hem yeni v2 media_entities2 hem eski legacy.extended_entities.media / entities.media taranir
        val sources = listOfNotNull(
            tweet.optJSONArray("media_entities2"),
            legacy.optJSONObject("extended_entities")?.optJSONArray("media"),
            legacy.optJSONObject("entities")?.optJSONArray("media")
        )

        val seenMediaKeys = mutableSetOf<String>()
        for (mediaList in sources) {
            for (i in 0 until mediaList.length()) {
                val item = mediaList.optJSONObject(i) ?: continue
                val type = item.optString("type")
                val baseUrl = item.optString("media_url_https")
                if (type.isBlank() || baseUrl.isBlank()) continue

                val dedupKey = item.optString("id_str").ifBlank { baseUrl }
                if (!seenMediaKeys.add(dedupKey)) continue

                val origInfo = item.optJSONObject("original_info")
                val sizes = item.optJSONObject("sizes")
                val sizeObj = sizes?.optJSONObject("large") ?: sizes?.optJSONObject("medium")
                val w = (origInfo?.optInt("width", 0)?.takeIf { it > 0 })
                    ?: (sizeObj?.optInt("w", 0)?.takeIf { it > 0 })
                val h = (origInfo?.optInt("height", 0)?.takeIf { it > 0 })
                    ?: (sizeObj?.optInt("h", 0)?.takeIf { it > 0 })

                if (type == "photo") {
                    images.add(baseUrl)
                    thumbnails.add(baseUrl)
                    val hasQuery = baseUrl.contains("?")
                    val origUrl = if (hasQuery) baseUrl else "$baseUrl?name=orig"
                    val largeUrl = if (hasQuery) baseUrl else "$baseUrl?name=large"
                    val ratio = if (w != null && h != null) round((w.toDouble() / h.toDouble()) * 100.0) / 100.0 else null
                    rich.add(
                        mapOf(
                            "type" to "photo",
                            "url" to baseUrl,
                            "orig_url" to origUrl,
                            "large_url" to largeUrl,
                            "width" to w,
                            "height" to h,
                            "aspect_ratio" to ratio
                        )
                    )
                } else if (type == "video" || type == "animated_gif") {
                    val videoInfo = item.optJSONObject("video_info")
                    val variants = videoInfo?.optJSONArray("variants")
                    var bestUrl: String? = null
                    var bestBitrate = -1L
                    val allVariants = mutableListOf<Map<String, Any?>>()
                    if (variants != null) {
                        for (j in 0 until variants.length()) {
                            val v = variants.optJSONObject(j) ?: continue
                            if (v.optString("content_type") == "video/mp4") {
                                val u = v.optString("url")
                                if (u.isNotBlank()) {
                                    val br = v.optLong("bitrate", 0L)
                                    allVariants.add(mapOf("url" to u, "bitrate" to br))
                                    if (br > bestBitrate) {
                                        bestBitrate = br
                                        bestUrl = u
                                    }
                                }
                            }
                        }
                    }
                    if (bestUrl == null && allVariants.isNotEmpty()) {
                        bestUrl = allVariants[0]["url"] as? String
                    }
                    if (!bestUrl.isNullOrBlank()) {
                        videos.add(bestUrl)
                    }
                    thumbnails.add(baseUrl)

                    val durationMs = videoInfo?.optLong("duration_millis", 0L)?.takeIf { it > 0 }
                    val arArr = videoInfo?.optJSONArray("aspect_ratio")
                    val arStr = when {
                        arArr != null && arArr.length() >= 2 -> "${arArr.optInt(0)}:${arArr.optInt(1)}"
                        w != null && h != null -> "$w:$h"
                        else -> "16:9"
                    }
                    rich.add(
                        mapOf(
                            "type" to type,
                            "url" to bestUrl,
                            "thumbnail_url" to baseUrl,
                            "width" to w,
                            "height" to h,
                            "bitrate" to bestBitrate,
                            "duration_ms" to durationMs,
                            "duration_sec" to durationMs?.let { round((it / 1000.0) * 10.0) / 10.0 },
                            "aspect_ratio" to arStr,
                            "all_variants" to allVariants
                        )
                    )
                }
            }
        }
        return MediaResult(images.toMutableList(), videos.toMutableList(), thumbnails.toMutableList(), rich)
    }

    private fun extractFullTextFromTweet(tweet: JSONObject, legacy: JSONObject): String {
        val noteText = tweet.optJSONObject("note_tweet")
            ?.optJSONObject("note_tweet_results")
            ?.optJSONObject("result")
            ?.optString("text")
            ?.takeIf { it.isNotBlank() }
        if (noteText != null) return noteText

        val detailsText = tweet.optJSONObject("details")
            ?.optString("full_text")
            ?.takeIf { it.isNotBlank() }
        if (detailsText != null) return detailsText

        return legacy.optString("full_text")
            .ifBlank { legacy.optString("text", "") }
    }

    private fun extractAuthor(tweet: JSONObject): Map<String, Any?> {
        val userResult = tweet.optJSONObject("core")?.optJSONObject("user_results")?.optJSONObject("result")
        val legacy = userResult?.optJSONObject("legacy")
        val core = userResult?.optJSONObject("core")
        val name = core?.optString("name")?.takeIf { it.isNotBlank() }
            ?: legacy?.optString("name")?.takeIf { it.isNotBlank() }
            ?: ""
        val screenName = core?.optString("screen_name")?.takeIf { it.isNotBlank() }
            ?: legacy?.optString("screen_name")?.takeIf { it.isNotBlank() }
            ?: userResult?.optString("screen_name").orEmpty()
        val profileImg = userResult?.optJSONObject("avatar")?.optString("image_url")?.takeIf { it.isNotBlank() }
            ?: legacy?.optString("profile_image_url_https").orEmpty()
        val profileImgLarge = if (profileImg.isNotBlank()) profileImg.replace("_normal.", "_400x400.") else ""

        val verObj = userResult?.optJSONObject("verification")
        val verified = (verObj?.optBoolean("is_blue_verified", false) == true) ||
            (!verObj?.optString("verified_type").isNullOrBlank()) ||
            (userResult?.optBoolean("is_blue_verified", false) == true) ||
            (legacy?.optBoolean("verified", false) == true)

        val followers = userResult?.optJSONObject("relationship_counts")?.optLong("followers", -1L)?.takeIf { it >= 0 }
            ?: legacy?.optLong("followers_count", 0L)
            ?: 0L

        return mapOf(
            "name" to name,
            "username" to screenName,
            "screen_name" to screenName,
            "profile_image_url" to profileImg,
            "profile_image_url_large" to profileImgLarge,
            "is_verified" to verified,
            "followers_count" to followers,
            "author_url" to if (screenName.isNotBlank()) "https://x.com/$screenName" else ""
        )
    }

    private fun extractCard(card: JSONObject?): Map<String, Any?>? {
        if (card == null) return null
        val bindingValues = card.optJSONObject("legacy")?.opt("binding_values") ?: return null
        val bv = mutableMapOf<String, String>()
        if (bindingValues is JSONArray) {
            for (i in 0 until bindingValues.length()) {
                val item = bindingValues.optJSONObject(i) ?: continue
                val key = item.optString("key")
                val valObj = item.optJSONObject("value") ?: continue
                val content = valObj.optString("string_value").takeIf { it.isNotBlank() }
                    ?: valObj.optJSONObject("image_value")?.optString("url")?.takeIf { it.isNotBlank() }
                    ?: valObj.optJSONObject("image_large_value")?.optString("url")?.takeIf { it.isNotBlank() }
                if (key.isNotBlank() && content != null) bv[key] = content
            }
        } else if (bindingValues is JSONObject) {
            val keys = bindingValues.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = bindingValues.optJSONObject(k) ?: continue
                val content = v.optString("string_value").takeIf { it.isNotBlank() }
                    ?: v.optJSONObject("image_value")?.optString("url")?.takeIf { it.isNotBlank() }
                if (content != null) bv[k] = content
            }
        }
        if (bv.isEmpty()) return null
        val imageUrl = bv["photo_image_full_size_large"]
            ?: bv["thumbnail_image_large"]
            ?: bv["thumbnail_image_original"]
            ?: bv["summary_photo_image_large"]
            ?: bv["player_image_large"]
            ?: bv["broadcast_thumbnail_large"]
            ?: bv["broadcast_thumbnail"]
        return mapOf(
            "has_card" to true,
            "title" to (bv["title"] ?: bv["summary_title"] ?: bv["broadcast_title"]),
            "description" to bv["description"],
            "domain" to (bv["vanity_url"] ?: bv["domain"]),
            "url" to (bv["card_url"] ?: bv["url"] ?: bv["broadcast_url"]),
            "image_url" to imageUrl
        )
    }

    fun extractFullNewsData(
        entry: JSONObject,
        listConfig: TwitterListConfig,
        retentionDays: Int = 2
    ): Map<String, Any?>? {
        val itemContent = entry.optJSONObject("content")?.optJSONObject("itemContent")
            ?: entry.optJSONObject("item")?.optJSONObject("itemContent")
        val tweetResults = itemContent?.optJSONObject("tweet_results") ?: return null
        val rawResult = tweetResults.optJSONObject("result") ?: return null
        val outerTweet = rawResult.optJSONObject("tweet") ?: rawResult

        // Retweet varsa asil haber icerigi ve medyasi retweeted tweet icindedir
        val rtRaw = outerTweet.optJSONObject("retweeted_tweet_results")?.optJSONObject("result")
            ?: outerTweet.optJSONObject("retweeted_status_result")?.optJSONObject("result")
            ?: outerTweet.optJSONObject("legacy")?.optJSONObject("retweeted_status_result")?.optJSONObject("result")
        val tweet = (rtRaw?.optJSONObject("tweet") ?: rtRaw) ?: outerTweet

        val legacy = tweet.optJSONObject("legacy") ?: JSONObject()
        val details = tweet.optJSONObject("details")

        val tweetId = outerTweet.optString("rest_id")
            .ifBlank { tweetResults.optString("rest_id") }
            .ifBlank { tweet.optString("rest_id") }
            .ifBlank { legacy.optString("id_str") }
            .takeIf { it.isNotBlank() } ?: return null

        val fullText = extractFullTextFromTweet(tweet, legacy)
        if (fullText.isBlank()) return null

        val pubDate = resolvePublishDate(details ?: outerTweet.optJSONObject("details"), legacy)
        val now = Instant.now()

        // Paylasim tarihinden itibaren 2 gunden (retentionDays) eski tweetleri hic iceri alma
        val cutoffEpochSec = now.epochSecond - (retentionDays.toLong() * 86400L)
        if (pubDate.epochSec < cutoffEpochSec) {
            return null
        }

        // Silinme zamani: Paylasim tarihinden tam 2 gun (retentionDays) sonrasi
        val expireInstant = Instant.ofEpochSecond(pubDate.epochSec).plusSeconds(retentionDays.toLong() * 86400L)

        // Tum gorsel ve videolari topla (media_entities2 + legacy)
        val media = extractMediaFromTweetObject(tweet, legacy)
        if (tweet !== outerTweet) {
            val outerMedia = extractMediaFromTweetObject(outerTweet, outerTweet.optJSONObject("legacy") ?: JSONObject())
            outerMedia.images.forEach { if (it !in media.images) media.images.add(it) }
            outerMedia.videos.forEach { if (it !in media.videos) media.videos.add(it) }
            outerMedia.thumbnails.forEach { if (it !in media.thumbnails) media.thumbnails.add(it) }
            media.richMedia.addAll(outerMedia.richMedia)
        }

        // Kart gorseli / unified_card kontrolu
        val card = extractCard(tweet.optJSONObject("card") ?: outerTweet.optJSONObject("card"))
        val cardImg = card?.get("image_url") as? String
        if (media.images.isEmpty() && !cardImg.isNullOrBlank()) {
            media.images.add(cardImg)
            media.thumbnails.add(cardImg)
            media.richMedia.add(
                mapOf(
                    "type" to "card_image",
                    "url" to cardImg,
                    "title" to card["title"],
                    "domain" to card["domain"]
                )
            )
        }

        // Alinti Tweet (quoted_tweet_results + eski quoted_status_result)
        var quotedData: Map<String, Any?>? = null
        val quotedRaw = (tweet.optJSONObject("quoted_tweet_results") ?: tweet.optJSONObject("quoted_status_result"))
            ?.optJSONObject("result")
        if (quotedRaw != null) {
            val qTweet = quotedRaw.optJSONObject("tweet") ?: quotedRaw
            val qLegacy = qTweet.optJSONObject("legacy") ?: JSONObject()
            val qMedia = extractMediaFromTweetObject(qTweet, qLegacy)
            qMedia.images.forEach { if (it !in media.images) media.images.add(it) }
            qMedia.videos.forEach { if (it !in media.videos) media.videos.add(it) }
            qMedia.thumbnails.forEach { if (it !in media.thumbnails) media.thumbnails.add(it) }
            qMedia.richMedia.forEach { media.richMedia.add(it) }

            quotedData = mapOf(
                "tweet_id" to qTweet.optString("rest_id").takeIf { it.isNotBlank() },
                "text" to extractFullTextFromTweet(qTweet, qLegacy),
                "images" to qMedia.images,
                "videos" to qMedia.videos,
                "author" to extractAuthor(qTweet)
            )
        }

        // URL cozumleme (yeni url_entities + note_tweet + eski legacy.entities.urls)
        val externalLinks = linkedSetOf<String>()
        var articleUrl: String? = null
        val urlArrays = listOfNotNull(
            tweet.optJSONArray("url_entities"),
            tweet.optJSONObject("note_tweet")?.optJSONObject("note_tweet_results")?.optJSONObject("result")?.optJSONObject("entity_set")?.optJSONArray("urls"),
            legacy.optJSONObject("entities")?.optJSONArray("urls")
        )
        for (uArr in urlArrays) {
            for (i in 0 until uArr.length()) {
                val exp = uArr.optJSONObject(i)?.optString("expanded_url")?.takeIf { it.isNotBlank() } ?: continue
                externalLinks.add(exp)
                if (articleUrl == null && !exp.contains("twitter.com") && !exp.contains("x.com")) {
                    articleUrl = exp
                }
            }
        }

        // Hashtag cozumleme (yeni details.hashtag_entities + note_tweet + eski legacy.entities.hashtags)
        val hashtagsSet = linkedSetOf<String>()
        val hashArrays = listOfNotNull(
            details?.optJSONArray("hashtag_entities"),
            tweet.optJSONObject("note_tweet")?.optJSONObject("note_tweet_results")?.optJSONObject("result")?.optJSONObject("entity_set")?.optJSONArray("hashtags"),
            legacy.optJSONObject("entities")?.optJSONArray("hashtags")
        )
        for (hArr in hashArrays) {
            for (i in 0 until hArr.length()) {
                hArr.optJSONObject(i)?.optString("text")?.takeIf { it.isNotBlank() }?.let { hashtagsSet.add(it) }
            }
        }
        val hashtags = hashtagsSet.toList()

        val cleanText = fullText
            .replace(Regex("""(?:\s*https://t\.co/\w+)+\s*$"""), "")
            .trim()

        val authorInfo = extractAuthor(outerTweet)
        val authorUsername = authorInfo["username"] as? String ?: ""
        val authorDisplay = (authorInfo["name"] as? String)?.takeIf { it.isNotBlank() }
            ?: authorUsername.takeIf { it.isNotBlank() }
            ?: "X (Twitter)"
        val sourceUrl = if (authorUsername.isNotBlank()) {
            "https://x.com/$authorUsername/status/$tweetId"
        } else {
            "https://x.com/i/web/status/$tweetId"
        }

        val counts = tweet.optJSONObject("counts") ?: legacy
        val viewsRaw = tweet.optJSONObject("views")?.optString("count")?.takeIf { it.isNotBlank() }
        val metrics = mapOf(
            "likes" to counts.optLong("favorite_count", 0L),
            "retweets" to counts.optLong("retweet_count", 0L),
            "replies" to counts.optLong("reply_count", 0L),
            "quotes" to counts.optLong("quote_count", 0L),
            "bookmarks" to counts.optLong("bookmark_count", 0L),
            "views" to viewsRaw
        )

        val effectiveText = cleanText.ifBlank { fullText }
        val primaryImage = media.images.firstOrNull().orEmpty()
        val primaryVideo = media.videos.firstOrNull().orEmpty()
        val primaryThumb = media.thumbnails.firstOrNull().orEmpty()
        val coverImage = primaryImage.ifBlank { primaryThumb }
        val primaryMedia = primaryVideo.ifBlank { coverImage }
        val primaryType = when {
            primaryVideo.isNotBlank() -> "VIDEO"
            primaryImage.isNotBlank() -> "IMAGE"
            else -> "NONE"
        }
        val (city, district) = detectLocation(effectiveText, hashtags, authorDisplay, authorUsername)

        val categorySlug = listConfig.category.ifBlank { "gundem" }
        val categoryName = listConfig.name.ifBlank { "Gündem" }

        return linkedMapOf(
            "tweet_id" to tweetId,
            "text" to fullText,
            "clean_text" to cleanText,
            "images" to media.images,
            "videos" to media.videos,
            "thumbnails" to media.thumbnails,
            "image_count" to media.images.size,
            "video_count" to media.videos.size,
            "has_media" to (media.images.isNotEmpty() || media.videos.isNotEmpty()),
            "media_count" to (media.images.size + media.videos.size),
            "rich_media" to media.richMedia,
            "card" to card,
            "quoted_tweet" to quotedData,
            "external_links" to externalLinks.toList(),
            "article_url" to (articleUrl ?: (card?.get("url") as? String)),
            "hashtags" to hashtags,
            "metrics" to metrics,
            "source_url" to sourceUrl,
            "author" to authorInfo,
            "category" to categorySlug,
            "category_name" to categoryName,
            "list_name" to categoryName,
            "list_id" to listConfig.listId,
            "list_url" to listConfig.url,
            "is_auto_montaged" to false,
            "title" to if (effectiveText.length > 90) effectiveText.take(90) + "..." else effectiveText,
            "description" to effectiveText,
            "mediaUrl" to primaryMedia,
            "imageUrl" to coverImage,
            "thumbnailUrl" to primaryThumb,
            "videoUrl" to primaryVideo,
            "mediaType" to primaryType,
            "sourceName" to authorDisplay,
            "source" to authorDisplay,
            "sourceUrl" to sourceUrl,
            "city" to city,
            "district" to district,
            "il" to city,
            "ilce" to district,
            "created_at" to pubDate.rfc2822,
            "published_at" to pubDate.isoUtc,
            "published_date_tr" to pubDate.trFormatted,
            "published_timestamp" to pubDate.epochSec,
            "published_timestamp_ms" to pubDate.epochMs,
            "ingested_at" to now.toString(),
            "ingested_timestamp" to now.epochSecond,
            "expires_at" to expireInstant.toString(),
            "expires_timestamp" to expireInstant.epochSecond,
            "retention_days" to retentionDays
        )
    }
}
