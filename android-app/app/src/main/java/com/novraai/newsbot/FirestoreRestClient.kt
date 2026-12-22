package com.novraai.newsbot

import android.util.Base64
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.concurrent.TimeUnit

class FirestoreRestClient(serviceAccountJson: String) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val serviceAccount = JSONObject(serviceAccountJson)
    private val projectId: String = serviceAccount.getString("project_id")
    private val clientEmail: String = serviceAccount.getString("client_email")
    private val privateKeyPem: String = serviceAccount.getString("private_key")

    private var cachedToken: String? = null
    private var tokenExpiresAt: Long = 0L

    private fun base64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun loadPrivateKey(): java.security.PrivateKey {
        val cleaned = privateKeyPem
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\n", "")
            .replace("\n", "")
            .replace("\r", "")
            .replace(" ", "")
        val decoded = Base64.decode(cleaned, Base64.DEFAULT)
        val spec = PKCS8EncodedKeySpec(decoded)
        return KeyFactory.getInstance("RSA").generatePrivate(spec)
    }

    @Synchronized
    fun getAccessToken(): String {
        val now = Instant.now().epochSecond
        if (!cachedToken.isNullOrBlank() && now < tokenExpiresAt - 120) {
            return cachedToken!!
        }

        val header = JSONObject().put("alg", "RS256").put("typ", "JWT")
        val claim = JSONObject()
            .put("iss", clientEmail)
            .put("scope", "https://www.googleapis.com/auth/datastore")
            .put("aud", "https://oauth2.googleapis.com/token")
            .put("iat", now)
            .put("exp", now + 3600)

        val signingInput = "${base64Url(header.toString().toByteArray(Charsets.UTF_8))}.${base64Url(claim.toString().toByteArray(Charsets.UTF_8))}"
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(loadPrivateKey())
        signer.update(signingInput.toByteArray(Charsets.UTF_8))
        val signature = base64Url(signer.sign())
        val jwt = "$signingInput.$signature"

        val form = FormBody.Builder()
            .add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer")
            .add("assertion", jwt)
            .build()

        val req = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(form)
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Google OAuth2 hatası (${resp.code}): ${body.take(200)}")
            }
            val obj = JSONObject(body)
            cachedToken = obj.getString("access_token")
            tokenExpiresAt = now + obj.optLong("expires_in", 3600L)
            return cachedToken!!
        }
    }

    private fun docResourceName(collection: String, docId: String): String =
        "projects/$projectId/databases/(default)/documents/$collection/$docId"

    private fun baseDocUrl(collection: String, docId: String): String =
        "https://firestore.googleapis.com/v1/${docResourceName(collection, docId)}"

    private fun toFirestoreValue(value: Any?): JSONObject {
        return when (value) {
            null -> JSONObject().put("nullValue", JSONObject.NULL)
            is Boolean -> JSONObject().put("booleanValue", value)
            is Int -> JSONObject().put("integerValue", value.toString())
            is Long -> JSONObject().put("integerValue", value.toString())
            is Double -> JSONObject().put("doubleValue", if (value.isFinite()) value else 0.0)
            is Float -> {
                val d = value.toDouble()
                JSONObject().put("doubleValue", if (d.isFinite()) d else 0.0)
            }
            is String -> JSONObject().put("stringValue", value)
            is List<*> -> {
                val values = JSONArray()
                value.forEach { values.put(toFirestoreValue(it)) }
                JSONObject().put("arrayValue", JSONObject().put("values", values))
            }
            is Map<*, *> -> {
                val fields = JSONObject()
                value.forEach { (k, v) ->
                    if (k != null) fields.put(k.toString(), toFirestoreValue(v))
                }
                JSONObject().put("mapValue", JSONObject().put("fields", fields))
            }
            else -> JSONObject().put("stringValue", value.toString())
        }
    }

    private fun mapToFields(data: Map<String, Any?>): JSONObject {
        val fields = JSONObject()
        data.forEach { (k, v) -> fields.put(k, toFirestoreValue(v)) }
        return fields
    }

    private fun batchGetExisting(docNames: List<String>, token: String): Map<String, JSONObject> {
        val found = mutableMapOf<String, JSONObject>()
        if (docNames.isEmpty()) return found

        for (chunk in docNames.chunked(90)) {
            val arr = JSONArray()
            chunk.forEach { arr.put(it) }
            val bodyJson = JSONObject().put("documents", arr)
            val req = Request.Builder()
                .url("https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents:batchGet")
                .header("Authorization", "Bearer $token")
                .post(bodyJson.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val txt = resp.body?.string().orEmpty().trim()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Firestore batchGet hatası (${resp.code}): ${txt.take(200)}")
                }
                if (txt.startsWith("[")) {
                    val resArr = JSONArray(txt)
                    for (i in 0 until resArr.length()) {
                        val item = resArr.optJSONObject(i) ?: continue
                        val doc = item.optJSONObject("found") ?: continue
                        val name = doc.optString("name")
                        if (name.isNotBlank()) found[name] = doc
                    }
                }
            }
        }
        return found
    }

    /**
     * Tüm haberleri toplu (batchGet + commit) olarak birkaç saniyede Firestore'a yazar.
     * Döner: Pair(savedNewCount, updatedCount)
     */
    fun saveNewsBatch(
        newsDocs: List<Map<String, Any?>>,
        saveMode: String,
        mainCollection: String
    ): Pair<Int, Int> {
        if (newsDocs.isEmpty()) return 0 to 0

        // Aynı tweet_id birden fazla kez gelirse tekilleştir
        val uniqueDocs = LinkedHashMap<String, Map<String, Any?>>()
        for (doc in newsDocs) {
            val id = doc["tweet_id"] as? String
            if (!id.isNullOrBlank()) uniqueDocs[id] = doc
        }
        if (uniqueDocs.isEmpty()) return 0 to 0

        val token = getAccessToken()
        val nowIso = Instant.now().toString()

        val firstDoc = uniqueDocs.values.first()
        val category = (firstDoc["category"] as? String)?.ifBlank { "gundem" } ?: "gundem"
        val categoryName = (firstDoc["category_name"] as? String)?.ifBlank { category } ?: category

        val targetCollections = mutableListOf<String>()
        if (saveMode == "both" || saveMode == "single") targetCollections.add(mainCollection)
        if (saveMode == "both" || saveMode == "categorized") targetCollections.add("${mainCollection}_$category")

        val allResourceNames = mutableListOf<String>()
        for (coll in targetCollections) {
            for (tweetId in uniqueDocs.keys) {
                allResourceNames.add(docResourceName(coll, tweetId))
            }
        }

        val existingMap = batchGetExisting(allResourceNames, token)

        var savedCount = 0
        var updatedCount = 0
        val writes = mutableListOf<JSONObject>()

        for ((tweetId, newsDoc) in uniqueDocs) {
            var isNewForAnyCollection = false
            for (coll in targetCollections) {
                val resName = docResourceName(coll, tweetId)
                val existing = existingMap[resName]
                val fields = mapToFields(newsDoc)
                val pubIso = (newsDoc["published_at"] as? String)?.takeIf { it.isNotBlank() } ?: nowIso
                val expIso = (newsDoc["expires_at"] as? String)?.takeIf { it.isNotBlank() } ?: nowIso
                fields.put("updated_at", JSONObject().put("timestampValue", nowIso))
                fields.put("publishedAt", JSONObject().put("timestampValue", pubIso))
                fields.put("expiresAt", JSONObject().put("timestampValue", expIso))

                if (existing != null) {
                    val existingFields = existing.optJSONObject("fields")
                    val existingMontaged = existingFields
                        ?.optJSONObject("is_auto_montaged")
                        ?.optBoolean("booleanValue", false) ?: false
                    fields.put("is_auto_montaged", JSONObject().put("booleanValue", existingMontaged))
                    fields.put("createdAt", JSONObject().put("timestampValue", pubIso))
                } else {
                    fields.put("is_auto_montaged", JSONObject().put("booleanValue", false))
                    fields.put("createdAt", JSONObject().put("timestampValue", pubIso))
                    isNewForAnyCollection = true
                }

                val docObj = JSONObject()
                    .put("name", resName)
                    .put("fields", fields)
                writes.add(JSONObject().put("update", docObj))
            }

            if (isNewForAnyCollection) savedCount++ else updatedCount++
        }

        for (writeChunk in writes.chunked(200)) {
            val writesArr = JSONArray()
            writeChunk.forEach { writesArr.put(it) }
            val commitBody = JSONObject().put("writes", writesArr)
            val req = Request.Builder()
                .url("https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents:commit")
                .header("Authorization", "Bearer $token")
                .post(commitBody.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty().take(240)
                    throw IllegalStateException("Firestore commit hatası (HTTP ${resp.code}): $err")
                }
            }
        }

        updateCategoryMeta(category, categoryName, mainCollection, nowIso, token)
        return savedCount to updatedCount
    }

    private fun updateCategoryMeta(
        categorySlug: String,
        categoryName: String,
        mainCollection: String,
        nowIso: String,
        token: String
    ) {
        try {
            val fields = JSONObject()
                .put("slug", JSONObject().put("stringValue", categorySlug))
                .put("name", JSONObject().put("stringValue", categoryName))
                .put("collection_name", JSONObject().put("stringValue", "${mainCollection}_$categorySlug"))
                .put("last_news_at", JSONObject().put("timestampValue", nowIso))
            val url = "${baseDocUrl("kategoriler", categorySlug)}?updateMask.fieldPaths=slug&updateMask.fieldPaths=name&updateMask.fieldPaths=collection_name&updateMask.fieldPaths=last_news_at"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .patch(JSONObject().put("fields", fields).toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().close()
        } catch (_: Exception) {
        }
    }

    fun deleteExpiredNews(mainCollection: String, retentionDays: Int = 2): Int {
        val token = getAccessToken()
        val nowTs = Instant.now().epochSecond
        val cutoffPubTs = nowTs - (retentionDays.toLong() * 86400L)
        val collections = linkedSetOf(mainCollection)

        try {
            val catReq = Request.Builder()
                .url("https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/kategoriler")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(catReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val docs = JSONObject(resp.body?.string().orEmpty()).optJSONArray("documents")
                    if (docs != null) {
                        for (i in 0 until docs.length()) {
                            val cname = docs.optJSONObject(i)
                                ?.optJSONObject("fields")
                                ?.optJSONObject("collection_name")
                                ?.optString("stringValue")
                            if (!cname.isNullOrBlank()) collections.add(cname)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        var deleted = 0
        for (coll in collections) {
            val docNamesToDelete = linkedSetOf<String>()

            // 1) expires_timestamp <= nowTs sorgusu
            runSimpleLteQuery(coll, "expires_timestamp", nowTs, token, docNamesToDelete)
            // 2) published_timestamp <= (now - 2 gun) sorgusu
            runSimpleLteQuery(coll, "published_timestamp", cutoffPubTs, token, docNamesToDelete)
            // 3) Indeks gerektirmeyen yedek tarama (2 gunden eski veya metni bos hatali kayitlari yakalar)
            scanCollectionForExpiredOrEmpty(coll, nowTs, cutoffPubTs, token, docNamesToDelete)

            if (docNamesToDelete.isNotEmpty()) {
                for (chunk in docNamesToDelete.chunked(200)) {
                    try {
                        val delWrites = JSONArray()
                        chunk.forEach { delWrites.put(JSONObject().put("delete", it)) }
                        val delReq = Request.Builder()
                            .url("https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents:commit")
                            .header("Authorization", "Bearer $token")
                            .post(JSONObject().put("writes", delWrites).toString().toRequestBody(jsonMedia))
                            .build()
                        client.newCall(delReq).execute().use { dResp ->
                            if (dResp.isSuccessful) deleted += chunk.size
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
        return deleted
    }

    private fun runSimpleLteQuery(
        coll: String,
        fieldPath: String,
        threshold: Long,
        token: String,
        outNames: MutableSet<String>
    ) {
        try {
            val queryJson = JSONObject().put(
                "structuredQuery",
                JSONObject()
                    .put("from", JSONArray().put(JSONObject().put("collectionId", coll)))
                    .put(
                        "where",
                        JSONObject().put(
                            "fieldFilter",
                            JSONObject()
                                .put("field", JSONObject().put("fieldPath", fieldPath))
                                .put("op", "LESS_THAN_OR_EQUAL")
                                .put("value", JSONObject().put("integerValue", threshold.toString()))
                        )
                    )
                    .put("limit", 250)
            )
            val qReq = Request.Builder()
                .url("https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents:runQuery")
                .header("Authorization", "Bearer $token")
                .post(queryJson.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(qReq).execute().use { resp ->
                val txt = resp.body?.string().orEmpty().trim()
                if (resp.isSuccessful && txt.startsWith("[")) {
                    val arr = JSONArray(txt)
                    for (i in 0 until arr.length()) {
                        val docName = arr.optJSONObject(i)?.optJSONObject("document")?.optString("name")
                        if (!docName.isNullOrBlank()) outNames.add(docName)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun scanCollectionForExpiredOrEmpty(
        coll: String,
        nowTs: Long,
        cutoffPubTs: Long,
        token: String,
        outNames: MutableSet<String>
    ) {
        try {
            val req = Request.Builder()
                .url("https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/$coll?pageSize=200")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return
                val docs = JSONObject(resp.body?.string().orEmpty()).optJSONArray("documents") ?: return
                for (i in 0 until docs.length()) {
                    val doc = docs.optJSONObject(i) ?: continue
                    val name = doc.optString("name")
                    if (name.isBlank()) continue
                    val fields = doc.optJSONObject("fields") ?: continue
                    val textVal = fields.optJSONObject("text")?.optString("stringValue").orEmpty()
                    val expTs = fields.optJSONObject("expires_timestamp")?.optString("integerValue")?.toLongOrNull()
                    val pubTs = fields.optJSONObject("published_timestamp")?.optString("integerValue")?.toLongOrNull()
                    if (textVal.isBlank() ||
                        (expTs != null && expTs <= nowTs) ||
                        (pubTs != null && pubTs <= cutoffPubTs)
                    ) {
                        outNames.add(name)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }
}
