package com.novraai.newsbot

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger

sealed class FetchResult {
    data class Success(val rawJson: String) : FetchResult()
    data class Error(val reason: String) : FetchResult()
}

object ActiveWindowRegistry {
    @Volatile
    var hostViewGroup: WeakReference<ViewGroup>? = null
}

class XTimelineFetcher(private val context: Context) {

    private class HeadlessWebView(ctx: Context) : WebView(ctx) {
        override fun getWindowVisibility(): Int = View.VISIBLE
        override fun isShown(): Boolean = true
        override fun onWindowVisibilityChanged(visibility: Int) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        }
    }

    class JsBridge(
        private val onCaptured: (String, String) -> Unit,
        private val onDebug: (String, String) -> Unit
    ) {
        private val seenOps = AtomicInteger(0)

        @JavascriptInterface
        fun onTimelineJson(opName: String, json: String): Boolean {
            return try {
                val (_, entries) = NewsExtractor.parseTimelineEntries(json)
                val dummyCfg = TwitterListConfig("0", "", "Test", "gundem")
                val validTweets = entries.count { NewsExtractor.extractFullNewsData(it, dummyCfg, 30) != null }
                if (validTweets > 0) {
                    onCaptured("$opName • $validTweets tweet", json)
                    true
                } else {
                    val idx = json.indexOf("TimelineAddEntries")
                    val snippet = if (idx >= 0) {
                        json.substring((idx - 50).coerceAtLeast(0), (idx + 170).coerceAtMost(json.length))
                    } else {
                        json.take(180)
                    }
                    onDebug("INFO", "Aday JSON ($opName) tweet=0 (giriş=${entries.size}, len=${json.length}): $snippet")
                    false
                }
            } catch (e: Exception) {
                onDebug("WARN", "JSON ayrıştırma uyarısı ($opName): ${e.message}")
                false
            }
        }

        @JavascriptInterface
        fun onGraphqlSeen(opName: String, status: Int) {
            // Sadece hata durumundaki liste isteklerini kaydet; normal 200 trafigiyle log ekranini kirletme
            if (status >= 400 && opName.contains("list", ignoreCase = true) && seenOps.getAndIncrement() < 10) {
                onDebug("WARN", "GQL [$status]: $opName")
            }
        }

        @JavascriptInterface
        fun onApiEvent(level: String, message: String) {
            onDebug(level, message)
        }
    }

    private fun injectCookies(cookiesJson: String): Int {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        var injected = 0
        val trimmed = cookiesJson.trim()

        val setForBothDomains: (String, String, String, Boolean, Boolean) -> Unit =
            { name, value, path, secure, httpOnly ->
                val cleanVal = value
                val base = buildString {
                    append("$name=$cleanVal; Domain=.x.com; Path=$path")
                    if (secure) append("; Secure")
                    if (httpOnly) append("; HttpOnly")
                    append("; SameSite=None")
                }
                cm.setCookie("https://x.com", base)
                cm.setCookie("https://api.x.com", base)
            }

        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val name = c.optString("name")
                val value = c.optString("value")
                if (name.isBlank() || value.isBlank()) continue
                val rawDomain = c.optString("domain", ".x.com")
                if (!rawDomain.contains("x.com") && !rawDomain.contains("twitter.com")) continue
                val path = c.optString("path", "/").ifBlank { "/" }
                val secure = c.optBoolean("secure", true)
                val httpOnly = c.optBoolean("httpOnly", false)
                setForBothDomains(name, value, path, secure, httpOnly)
                injected++
            }
        } else if (trimmed.startsWith("{")) {
            val obj = JSONObject(trimmed)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val value = obj.optString(name)
                if (name.isNotBlank() && value.isNotBlank()) {
                    setForBothDomains(name, value, "/", true, false)
                    injected++
                }
            }
        }
        cm.flush()
        return injected
    }

    private val documentStartHookScript = """
        (function() {
            if (window.__novraDocStartHooked) return;
            window.__novraDocStartHooked = true;

            try {
                Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
            } catch (e) {}

            // Service Worker'ları devre dışı bırak ki tüm GraphQL istekleri sayfa fetch/XHR üzerinden geçsin
            try {
                if (navigator.serviceWorker) {
                    if (navigator.serviceWorker.getRegistrations) {
                        navigator.serviceWorker.getRegistrations().then(function(regs) {
                            for (var i = 0; i < regs.length; i++) { regs[i].unregister(); }
                        });
                    }
                    navigator.serviceWorker.register = function() {
                        return Promise.reject(new Error('SW disabled by Novra'));
                    };
                }
            } catch (e) {}

            function extractOpName(url) {
                if (!url) return '';
                var s = String(url);
                var idx = s.indexOf('/graphql/');
                if (idx === -1) return '';
                var rest = s.substring(idx + 9).split('?')[0];
                var parts = rest.split('/');
                return parts.length > 1 ? parts[1] : parts[0];
            }

            function isTimelineOp(opName, bodyText) {
                var op = (opName || '').toLowerCase();
                if (op.indexOf('listlatesttweetstimeline') !== -1 ||
                    op.indexOf('listtimeline') !== -1 ||
                    op.indexOf('listtweetstimeline') !== -1 ||
                    op.indexOf('listtweets') !== -1) {
                    return true;
                }
                if (bodyText && bodyText.indexOf('"TimelineAddEntries"') !== -1 &&
                    (bodyText.indexOf('"tweets_timeline"') !== -1 || bodyText.indexOf('"tweet_results"') !== -1)) {
                    return true;
                }
                return false;
            }

            function getBridge() {
                try {
                    if (window.NovraBridge) return window.NovraBridge;
                    if (window.top && window.top.NovraBridge) return window.top.NovraBridge;
                } catch (e) {}
                return null;
            }

            var alreadySentTimeline = false;
            function sendTimelineOnce(source, rawText, parsedObj) {
                if (alreadySentTimeline || !rawText) return;
                if (rawText.indexOf('"TimelineAddEntries"') !== -1 &&
                    rawText.indexOf('"full_text"') !== -1 &&
                    (rawText.indexOf('"tweet_results"') !== -1 || rawText.indexOf('"tweets_timeline"') !== -1)) {
                    var b = getBridge();
                    if (b) {
                        var accepted = b.onTimelineJson(source, rawText);
                        if (accepted) {
                            alreadySentTimeline = true;
                        }
                    }
                }
            }

            // 1) Evrensel JSON.parse kancasi (iframe fetch, stream, obfuscated URL veya XHR fark etmeksizin yakalar)
            try {
                var origJsonParse = JSON.parse;
                JSON.parse = function(text) {
                    var parsed = origJsonParse.apply(this, arguments);
                    try {
                        if (!alreadySentTimeline && typeof text === 'string' && text.length > 1000) {
                            sendTimelineOnce('JSON.parse', text, parsed);
                        }
                    } catch (e) {}
                    return parsed;
                };
            } catch (e) {}

            // 2) Evrensel Response.prototype.json & text kancasi
            try {
                if (window.Response && Response.prototype) {
                    if (Response.prototype.json) {
                        var origRespJson = Response.prototype.json;
                        Response.prototype.json = function() {
                            return origRespJson.apply(this, arguments).then(function(obj) {
                                try {
                                    if (!alreadySentTimeline && obj && obj.data) {
                                        var serialized = JSON.stringify(obj);
                                        sendTimelineOnce('Response.json', serialized, obj);
                                    }
                                } catch (e) {}
                                return obj;
                            });
                        };
                    }
                    if (Response.prototype.text) {
                        var origRespText = Response.prototype.text;
                        Response.prototype.text = function() {
                            return origRespText.apply(this, arguments).then(function(txt) {
                                try {
                                    if (!alreadySentTimeline && typeof txt === 'string' && txt.length > 1000) {
                                        sendTimelineOnce('Response.text', txt, null);
                                    }
                                } catch (e) {}
                                return txt;
                            });
                        };
                    }
                }
            } catch (e) {}

            function inspectPayload(url, status, bodyText) {
                try {
                    var op = extractOpName(url);
                    if (op && window.NovraBridge) {
                        window.NovraBridge.onGraphqlSeen(op, status || 0);
                    }
                    if (status === 200 && bodyText && isTimelineOp(op, bodyText)) {
                        sendTimelineOnce(op || 'fetch/xhr', bodyText, null);
                    } else if (status !== 200 && op && op.toLowerCase().indexOf('list') !== -1) {
                        if (window.NovraBridge) {
                            window.NovraBridge.onApiEvent('WARN', 'Liste API HTTP ' + status + ' (' + op + '): ' + String(bodyText || '').slice(0, 140));
                        }
                    }
                } catch (e) {}
            }

            var origFetch = window.fetch;
            if (origFetch) {
                window.fetch = function(input, init) {
                    var reqUrl = '';
                    try {
                        if (typeof input === 'string') reqUrl = input;
                        else if (input && typeof input.url === 'string') reqUrl = input.url;
                        else if (input) reqUrl = String(input);
                    } catch (e) {}
                    return origFetch.apply(this, arguments).then(function(resp) {
                        try {
                            if (reqUrl.indexOf('/graphql/') !== -1 || reqUrl.indexOf('/i/api/') !== -1) {
                                var st = resp.status;
                                resp.clone().text().then(function(txt) {
                                    inspectPayload(reqUrl, st, txt);
                                }).catch(function() {});
                            }
                        } catch (e) {}
                        return resp;
                    });
                };
            }

            var origOpen = XMLHttpRequest.prototype.open;
            var origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(method, url) {
                try { this.__novraUrl = String(url || ''); } catch (e) { this.__novraUrl = ''; }
                return origOpen.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function() {
                var xhr = this;
                xhr.addEventListener('load', function() {
                    try {
                        var u = xhr.__novraUrl || '';
                        if (u.indexOf('/graphql/') !== -1 || u.indexOf('/i/api/') !== -1) {
                            var txt = '';
                            if (!xhr.responseType || xhr.responseType === 'text') {
                                txt = xhr.responseText || '';
                            } else if (xhr.responseType === 'json' && xhr.response) {
                                txt = JSON.stringify(xhr.response);
                            }
                            inspectPayload(u, xhr.status, txt);
                        }
                    } catch (e) {}
                });
                return origSend.apply(this, arguments);
            };
        })();
    """.trimIndent()

    private fun disableServiceWorkers() {
        try {
            val swc = ServiceWorkerController.getInstance()
            swc.serviceWorkerWebSettings.allowContentAccess = false
            swc.setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                    val u = request.url?.toString().orEmpty()
                    if (u.contains("sw.js")) {
                        return WebResourceResponse(
                            "application/javascript",
                            "UTF-8",
                            ByteArrayInputStream("self.registration && self.registration.unregister();".toByteArray())
                        )
                    }
                    return null
                }
            })
        } catch (_: Exception) {
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
    suspend fun fetchListTimeline(
        listUrl: String,
        cookiesJson: String,
        onLog: (String, String) -> Unit
    ): FetchResult {
        val deferred = CompletableDeferred<FetchResult>()
        val mainHandler = Handler(Looper.getMainLooper())
        var webViewRef: HeadlessWebView? = null
        var wrapperContainer: FrameLayout? = null
        var attachedParent: ViewGroup? = null
        var scriptHandler: ScriptHandler? = null

        val cookieCount = try {
            injectCookies(cookiesJson)
        } catch (e: Exception) {
            return FetchResult.Error("Çerez JSON çözümlenemedi: ${e.message}")
        }
        if (cookieCount == 0) {
            return FetchResult.Error("Geçerli X çerezi bulunamadı. Ayarlar'dan cookies.json ekleyin.")
        }
        disableServiceWorkers()
        onLog("INFO", "$cookieCount adet X çerezi yüklendi.")

        mainHandler.post {
            try {
                val hostGroup = ActiveWindowRegistry.hostViewGroup?.get()
                val wvContext = hostGroup?.context ?: context.applicationContext
                val wv = HeadlessWebView(wvContext)
                webViewRef = wv

                CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
                wv.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = false
                    blockNetworkImage = true
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    mediaPlaybackRequiresUserGesture = true
                    userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                }

                wv.addJavascriptInterface(
                    JsBridge(
                        onCaptured = { opName, json ->
                            if (!deferred.isCompleted) {
                                onLog("SUCCESS", "X Liste verisi yakalandı ($opName).")
                                deferred.complete(FetchResult.Success(json))
                            }
                        },
                        onDebug = { level, msg -> onLog(level, msg) }
                    ),
                    "NovraBridge"
                )

                // Document-Start JS enjeksiyonu (tum frame ve about:blank alt iframe'ler dahil)
                if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    scriptHandler = WebViewCompat.addDocumentStartJavaScript(
                        wv,
                        documentStartHookScript,
                        setOf("*")
                    )
                } else {
                    onLog("WARN", "DOCUMENT_START_SCRIPT desteklenmiyor, yedek enjeksiyon kullanılıyor.")
                }

                // Eğer aktif pencere varsa 1x1 görünmez kapsayıcıya bağla ki IntersectionObserver ve RAF tam hızda çalışsın
                if (hostGroup != null && hostGroup.isAttachedToWindow) {
                    val holder = FrameLayout(wvContext).apply {
                        alpha = 0.01f
                        isClickable = false
                        isFocusable = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        clipChildren = true
                    }
                    holder.addView(wv, FrameLayout.LayoutParams(1280, 900))
                    hostGroup.addView(holder, ViewGroup.LayoutParams(1, 1))
                    wrapperContainer = holder
                    attachedParent = hostGroup
                }

                val widthSpec = View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY)
                val heightSpec = View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY)
                wv.measure(widthSpec, heightSpec)
                wv.layout(0, 0, 1280, 900)
                wv.onResume()
                wv.resumeTimers()

                wv.webChromeClient = WebChromeClient()
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val u = request?.url?.toString().orEmpty()
                        if (u.contains("/sw.js")) {
                            return WebResourceResponse(
                                "application/javascript",
                                "UTF-8",
                                ByteArrayInputStream("".toByteArray())
                            )
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        view?.evaluateJavascript(documentStartHookScript, null)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        val currentUrl = url.orEmpty()
                        view?.evaluateJavascript(documentStartHookScript, null)
                        if (currentUrl.contains("/login") || currentUrl.contains("/i/flow/login")) {
                            if (!deferred.isCompleted) {
                                deferred.complete(FetchResult.Error("X oturum açma sayfasına yönlendirdi. Çerezleri güncelleyin."))
                            }
                            return
                        }
                        if (currentUrl.contains("/account/access")) {
                            if (!deferred.isCompleted) {
                                deferred.complete(FetchResult.Error("X hesap doğrulama (/account/access) istedi."))
                            }
                            return
                        }

                        // Zaman çizelgesini tetiklemek için kaydırma ve varsa "Yeniden dene" tıklaması
                        val nudgeScript = """
                            (function() {
                                window.scrollBy(0, 500);
                                var btns = document.querySelectorAll('button, [role="button"]');
                                for (var i = 0; i < btns.length; i++) {
                                    var t = (btns[i].innerText || '').toLowerCase();
                                    if (t === 'yeniden dene' || t === 'tekrar dene' || t === 'retry') {
                                        btns[i].click();
                                    }
                                }
                            })();
                        """.trimIndent()

                        mainHandler.postDelayed({
                            if (!deferred.isCompleted) view?.evaluateJavascript(nudgeScript, null)
                        }, 2500)
                        mainHandler.postDelayed({
                            if (!deferred.isCompleted) view?.evaluateJavascript(nudgeScript, null)
                        }, 6000)
                        mainHandler.postDelayed({
                            if (!deferred.isCompleted) view?.evaluateJavascript("window.scrollTo(0, 1400);", null)
                        }, 10000)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true && !deferred.isCompleted) {
                            deferred.complete(
                                FetchResult.Error("Sayfa yüklenemedi: ${error?.description ?: "Bilinmeyen ağ hatası"}")
                            )
                        }
                    }
                }

                onLog("INFO", "Liste açılıyor: $listUrl")
                wv.loadUrl(listUrl)
            } catch (e: Exception) {
                if (!deferred.isCompleted) {
                    deferred.complete(FetchResult.Error("WebView başlatılamadı: ${e.message}"))
                }
            }
        }

        val result = withTimeoutOrNull(35_000L) {
            deferred.await()
        } ?: run {
            val diag = CompletableDeferred<String>()
            mainHandler.post {
                try {
                    val u = webViewRef?.url.orEmpty()
                    val t = webViewRef?.title.orEmpty()
                    val js = """
                        (function() {
                            var main = document.querySelector('main');
                            var tweets = document.querySelectorAll('[data-testid="tweet"]').length;
                            var txt = main ? main.innerText : (document.body ? document.body.innerText : '');
                            return 'tweets=' + tweets + ' | main=' + String(txt || '').replace(/\s+/g, ' ').slice(0, 220);
                        })()
                    """.trimIndent()
                    webViewRef?.evaluateJavascript(js) { res ->
                        diag.complete("URL=$u | Başlık=$t | $res")
                    }
                } catch (e: Exception) {
                    diag.complete("Tanı alınamadı: ${e.message}")
                }
            }
            val info = withTimeoutOrNull(2500L) { diag.await() }.orEmpty()
            if (info.isNotBlank()) onLog("WARN", "Tanı: $info")
            FetchResult.Error("Zaman aşımı (35 sn): X Liste API yanıtı yakalanamadı.")
        }

        mainHandler.post {
            try {
                scriptHandler?.remove()
            } catch (_: Exception) {
            }
            try {
                wrapperContainer?.let { holder ->
                    attachedParent?.removeView(holder)
                    holder.removeAllViews()
                }
            } catch (_: Exception) {
            }
            try {
                webViewRef?.stopLoading()
                webViewRef?.removeJavascriptInterface("NovraBridge")
                webViewRef?.destroy()
            } catch (_: Exception) {
            }
        }

        return result
    }
}
