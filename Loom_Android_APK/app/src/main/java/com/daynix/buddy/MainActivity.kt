package com.daynix.buddy

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var audioManager: AudioManager
    private val ioPool = Executors.newCachedThreadPool()

    private val saavnBases = listOf(
        "https://saavn.dev/api",
        "https://jiosaavn-api-privatecvc2.vercel.app",
        "https://jiosaavn-api.vercel.app",
        "https://saavn.sumit.co/api"
    )

    private val junkWords = listOf(
        "slowed", "reverb", "8d audio", "8d ", " 8d", "remix", "mashup",
        "cover", "karaoke", "instrumental", "ringtone", "whatsapp status",
        " status", "sped up", "speed up", "nightcore", "bass boosted",
        "dj mix", "dj remix", "unplugged", "live performance", "concert",
        "reaction", "teaser", "trailer", "shorts", "fan made", "chipmunk",
        "jukebox", "nonstop", "non-stop", "full album", "podcast", "lofi flip"
    )

    private val upbeatKeywords = listOf(
        "dj", "party", "dance", "beat", "bhangra", "hip hop", "hip-hop", "rap", "swag",
        "fire", "koka", "jatt", "gabru", "gehri", "nach", "munda", "kurta", "top", "vibe",
        "upbeat", "fast", "club", "anthem", "gang", "boss", "295", "pump", "hype", "banger",
        "latke", "jhatke", "desi", "punjabi dance", "bollywood dance", "groove"
    )

    private val chillKeywords = listOf(
        "sad", "dil", "yaad", "ishq", "pyaar", "raat", "chand", "tanhai", "judai", "dard",
        "slow", "acoustic", "soft", "soul", "miss", "alone", "broken", "tear", "rooh", "lofi",
        "sukoon", "barsaat", "kasoor", "aashiqui", "ghazal", "melody", "mellow", "chill"
    )

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        requestBlePermissions()
        startBackgroundKeepAlive()

        webView = WebView(this)
        setContentView(webView)

        val ws: WebSettings = webView.settings
        ws.javaScriptEnabled = true
        ws.domStorageEnabled = true
        ws.mediaPlaybackRequiresUserGesture = false
        ws.allowFileAccess = true
        ws.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

        webView.webViewClient = WebViewClient()
        webView.webChromeClient = WebChromeClient()
        webView.addJavascriptInterface(LoomBridge(), "AndroidBridge")
        webView.loadUrl("file:///android_asset/dashboard.html")
    }

    private fun requestBlePermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 202)
        }
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3200
            readTimeout = 3200
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Loom/6.0")
        }
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    private fun decodeHtml(raw: String): String = raw
        .replace("&quot;", "'")
        .replace("&amp;", "&")
        .replace("&#039;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .trim()

    private fun canonTitle(raw: String): String {
        var s = raw.lowercase().replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
        s = s.replace(Regex("\\b(official|video|audio|lyric|lyrics|song|full|hd|4k|mv|feat|ft|from|original)\\b"), " ")
        s = s.split("|", "-")[0]
        return s.replace(Regex("[^a-z0-9]"), "").trim()
    }

    private fun isOfficial(title: String, artist: String, queryHint: String): Boolean {
        val low = "$title $artist".lowercase()
        val qLow = queryHint.lowercase()
        for (bad in junkWords) {
            if (low.contains(bad) && !qLow.contains(bad.trim())) return false
        }
        return true
    }

    private fun detectVibe(title: String, artist: String): String {
        val txt = "$title $artist".lowercase()
        val up = upbeatKeywords.count { txt.contains(it) }
        val ch = chillKeywords.count { txt.contains(it) }
        return when {
            up > ch -> "UPBEAT"
            ch > up -> "CHILL"
            else -> "BALANCED"
        }
    }

    private fun extractMediaUrl(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return ""
        for (i in arr.length() - 1 downTo 0) {
            val el = arr.opt(i)
            when (el) {
                is JSONObject -> {
                    val u = el.optString("url").trim().ifEmpty { el.optString("link").trim() }
                    if (u.startsWith("http")) return u
                }
                is String -> {
                    if (el.trim().startsWith("http")) return el.trim()
                }
            }
        }
        return ""
    }

    private fun parseSaavnSong(item: JSONObject): JSONObject? {
        val sid = item.optString("id").trim().ifEmpty {
            val fallbackTitle = item.optString("name", item.optString("title", "")).trim()
            if (fallbackTitle.isNotEmpty()) Integer.toHexString(fallbackTitle.hashCode()) else ""
        }
        if (sid.isEmpty()) return null
        val title = decodeHtml(item.optString("name", item.optString("title", "Track")))
        var artist = decodeHtml(item.optString("primaryArtists", item.optString("subtitle", "")))
        if (artist.isEmpty()) {
            val primary = item.optJSONObject("artists")?.optJSONArray("primary")
            val names = mutableListOf<String>()
            if (primary != null) {
                for (i in 0 until minOf(2, primary.length())) {
                    val n = decodeHtml(primary.optJSONObject(i)?.optString("name").orEmpty())
                    if (n.isNotEmpty()) names.add(n)
                }
            }
            artist = names.joinToString(", ")
        }
        if (artist.isEmpty()) artist = "Official Artist"

        val cover = when {
            item.optJSONArray("image") != null -> extractMediaUrl(item.optJSONArray("image"))
            item.optString("image").startsWith("http") -> item.optString("image").trim()
            else -> ""
        }

        val streamUrl = when {
            item.optJSONArray("downloadUrl") != null -> extractMediaUrl(item.optJSONArray("downloadUrl"))
            item.optString("downloadUrl").startsWith("http") -> item.optString("downloadUrl").trim()
            item.optString("media_url").startsWith("http") -> item.optString("media_url").trim()
            item.optString("url").startsWith("http") -> item.optString("url").trim()
            else -> ""
        }
        if (streamUrl.isEmpty()) return null

        val dur = item.optInt("duration", 0)
        if (dur > 0 && (dur < 25 || dur > 1800)) return null

        return JSONObject().apply {
            put("id", "saavn_$sid")
            put("rawId", sid)
            put("title", title)
            put("artist", artist)
            put("cover", cover)
            put("directUrl", streamUrl)
            put("official", true)
        }
    }

    private fun extractResultsArray(raw: String): JSONArray? {
        return try {
            val root = JSONObject(raw)
            root.optJSONObject("data")?.optJSONArray("results")
                ?: root.optJSONArray("data")
                ?: root.optJSONArray("results")
        } catch (_: Exception) {
            null
        }
    }

    private fun runSearchPass(q: String, enc: String, strictOfficial: Boolean): List<JSONObject> {
        val seen = HashSet<String>()
        val out = mutableListOf<JSONObject>()
        val urls = mutableListOf<String>()
        for (base in saavnBases) {
            urls.add("$base/search/songs?limit=24&query=$enc")
            urls.add("$base/search?query=$enc")
        }
        for (u in urls) {
            try {
                val raw = httpGet(u)
                val results = extractResultsArray(raw) ?: continue
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val parsed = parseSaavnSong(item) ?: continue
                    val t = parsed.optString("title")
                    val a = parsed.optString("artist")
                    if (strictOfficial && !isOfficial(t, a, q)) continue
                    val ct = canonTitle(t)
                    if (ct.isNotEmpty() && seen.contains(ct)) continue
                    if (ct.isNotEmpty()) seen.add(ct)
                    out.add(parsed)
                    if (out.size >= 14) return out
                }
                if (out.isNotEmpty()) return out
            } catch (_: Exception) {}
        }
        return out
    }

    private fun searchItunesFallbackSync(query: String, officialOnly: Boolean): List<JSONObject> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return try {
            val enc = URLEncoder.encode(q, "UTF-8")
            val raw = httpGet("https://itunes.apple.com/search?media=music&entity=song&limit=16&term=$enc")
            val results = JSONObject(raw).optJSONArray("results") ?: return emptyList()
            val seen = HashSet<String>()
            val out = mutableListOf<JSONObject>()
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val preview = item.optString("previewUrl").trim()
                if (!preview.startsWith("http")) continue
                val title = decodeHtml(item.optString("trackName", "Track"))
                val artist = decodeHtml(item.optString("artistName", "Official Artist"))
                if (officialOnly && !isOfficial(title, artist, q)) continue
                val ct = canonTitle(title)
                if (ct.isNotEmpty() && seen.contains(ct)) continue
                if (ct.isNotEmpty()) seen.add(ct)
                val cover = item.optString("artworkUrl100").trim().replace("100x100bb", "400x400bb")
                val tid = item.optLong("trackId", i.toLong())
                out.add(JSONObject().apply {
                    put("id", "it_$tid")
                    put("rawId", tid.toString())
                    put("title", title)
                    put("artist", artist)
                    put("cover", cover)
                    put("directUrl", preview)
                    put("official", true)
                })
                if (out.size >= 12) break
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun searchTracksSync(query: String, officialOnly: Boolean): List<JSONObject> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val enc = URLEncoder.encode(q, "UTF-8")
        val primary = runSearchPass(q, enc, officialOnly)
        if (primary.isNotEmpty()) return primary
        val relaxed = if (officialOnly) runSearchPass(q, enc, false) else emptyList()
        if (relaxed.isNotEmpty()) return relaxed
        val itStrict = searchItunesFallbackSync(q, officialOnly)
        if (itStrict.isNotEmpty()) return itStrict
        return if (officialOnly) searchItunesFallbackSync(q, false) else emptyList()
    }

    private fun suggestSpotifyStyleSync(
        seedId: String,
        title: String,
        artist: String,
        officialOnly: Boolean,
        favArtistsCsv: String,
        favVibesJson: String,
        skipTitlesPipe: String,
        skipArtistsCsv: String,
        playedTitlesPipe: String = ""
    ): String {
        var rawId = if (seedId.startsWith("saavn_")) seedId.removePrefix("saavn_") else ""
        if (rawId.isEmpty() && title.isNotEmpty()) {
            val found = searchTracksSync("$title $artist".trim(), true)
            if (found.isNotEmpty()) rawId = found[0].optString("rawId")
        }

        val seen = HashSet<String>()
        val sc = canonTitle(title)
        if (sc.isNotEmpty()) seen.add(sc)

        val pool = mutableListOf<Pair<JSONObject, Boolean>>()
        if (rawId.isNotEmpty()) {
            for (base in saavnBases) {
                try {
                    val raw = httpGet("$base/songs/$rawId/suggestions?limit=24")
                    val arr = JSONObject(raw).optJSONArray("data") ?: continue
                    for (i in 0 until arr.length()) {
                        val parsed = parseSaavnSong(arr.optJSONObject(i) ?: continue) ?: continue
                        val t = parsed.optString("title")
                        val a = parsed.optString("artist")
                        if (officialOnly && !isOfficial(t, a, "")) continue
                        val ct = canonTitle(t)
                        if (ct.isNotEmpty() && seen.contains(ct)) continue
                        if (ct.isNotEmpty()) seen.add(ct)
                        pool.add(parsed to true)
                    }
                    if (pool.isNotEmpty()) break
                } catch (_: Exception) {}
            }
        }

        val seedVibe = detectVibe(title, artist)
        val primaryArtist = artist.split(",", "&")[0].trim()
        val extraQueries = mutableListOf<String>()
        if (primaryArtist.isNotEmpty()) extraQueries.add(primaryArtist)
        if (seedVibe == "UPBEAT") extraQueries.add("upbeat party dance hits official")
        else if (seedVibe == "CHILL") extraQueries.add("chill acoustic soul official")
        else extraQueries.add("top hits official")

        for (q in extraQueries) {
            for (tr in searchTracksSync(q, officialOnly)) {
                val ct = canonTitle(tr.optString("title"))
                if (ct.isNotEmpty() && !seen.contains(ct)) {
                    seen.add(ct)
                    pool.add(tr to false)
                }
            }
        }

        val favArtists = favArtistsCsv.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val skipTitles = skipTitlesPipe.split("|").map { canonTitle(it) }.filter { it.isNotEmpty() }.toSet()
        val skipArtists = skipArtistsCsv.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val playedTitles = playedTitlesPipe.split("|").map { canonTitle(it) }.filter { it.isNotEmpty() }.toSet()
        val favVibes = try { JSONObject(favVibesJson) } catch (_: Exception) { JSONObject() }
        val seedLowArtist = primaryArtist.lowercase()

        val ranked = pool.map { (cand, fromRelated) ->
            val ct = canonTitle(cand.optString("title"))
            val cArtistLow = cand.optString("artist").lowercase()
            val cVibe = detectVibe(cand.optString("title"), cand.optString("artist"))
            var score = 10.0
            if (fromRelated) score += 7.0
            if (seedLowArtist.isNotEmpty() && cArtistLow.contains(seedLowArtist)) score += 5.5
            if (favArtists.any { cArtistLow.contains(it) }) score += 5.0
            if (cVibe == seedVibe) score += 6.0
            else if (seedVibe == "UPBEAT" && cVibe == "CHILL") score -= 5.5
            else if (seedVibe == "CHILL" && cVibe == "UPBEAT") score -= 4.5
            score += favVibes.optDouble(cVibe, 0.0).coerceIn(-4.0, 6.0) * 1.5
            if (ct.isNotEmpty() && playedTitles.contains(ct)) score -= 18.0
            if (ct.isNotEmpty() && skipTitles.contains(ct)) score -= 30.0
            if (skipArtists.any { cArtistLow.contains(it) }) score -= 8.0
            score to cand
        }.sortedByDescending { it.first }

        val outArr = JSONArray()
        val artistCounts = HashMap<String, Int>()
        val overflow = mutableListOf<JSONObject>()
        for ((_, tr) in ranked) {
            val aKey = tr.optString("artist").split(",")[0].trim().lowercase()
            val cnt = artistCounts[aKey] ?: 0
            if (cnt < 2) {
                artistCounts[aKey] = cnt + 1
                outArr.put(tr)
            } else {
                overflow.add(tr)
            }
            if (outArr.length() >= 12) break
        }
        for (tr in overflow) {
            if (outArr.length() >= 12) break
            outArr.put(tr)
        }
        return outArr.toString()
    }


    private fun startBackgroundKeepAlive() {
        try {
            val pbIntent = Intent(this, LoomPlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this, pbIntent)
            } else {
                startService(pbIntent)
            }
            val bleIntent = Intent(this, LoomBleService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this, bleIntent)
            } else {
                startService(bleIntent)
            }
            LoomPlaybackService.commandListener = { act ->
                runOnUiThread {
                    if (::webView.isInitialized) {
                        val safeAct = act.replace("'", "")
                        webView.evaluateJavascript("if (typeof window.onNativeMediaCommand === 'function') window.onNativeMediaCommand('$safeAct');", null)
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun syncNotificationAndWidget(cmd: String) {
        if (cmd.startsWith("TRACK|")) {
            val parts = cmd.split("|")
            val t = parts.getOrNull(1).orEmpty()
            val a = parts.getOrNull(2).orEmpty()
            val p = (parts.getOrNull(3) ?: "0") == "1"
            val i = Intent(this, LoomPlaybackService::class.java).apply {
                action = LoomPlaybackService.ACTION_SYNC
                putExtra("title", t)
                putExtra("artist", a)
                putExtra("playing", p)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this, i)
            } else {
                startService(i)
            }
            LoomWidgetProvider.refreshAllWidgets(this)
        }
    }

    override fun onDestroy() {
        try {
            ioPool.shutdownNow()
            webView.destroy()
        } catch (_: Exception) {}
        super.onDestroy()
    }

    inner class LoomBridge {
        @JavascriptInterface
        fun getStateJson(): String {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            LoomStateStore.volumePct = (cur * 100) / max
            return LoomStateStore.toJsonString()
        }

        @JavascriptInterface
        fun setSystemVolume(pct: Int) {
            val clamped = pct.coerceIn(0, 100)
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = (clamped * max + 50) / 100
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            LoomStateStore.volumePct = clamped
            LoomBleService.sendCommand("VOL|$clamped")
        }

        @JavascriptInterface
        fun sendCommand(cmd: String) {
            if (cmd == "SCAN_BLE") {
                val i = Intent(this@MainActivity, LoomBleService::class.java).apply { action = "SCAN" }
                ContextCompat.startForegroundService(this@MainActivity, i)
            } else {
                LoomBleService.sendCommand(cmd)
                syncNotificationAndWidget(cmd)
            }
        }

        @JavascriptInterface
        fun openNotificationAccess() {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        private fun searchWithYtApiKeySync(query: String, apiKey: String, officialOnly: Boolean): List<JSONObject> {
            val key = apiKey.trim()
            val q = query.trim()
            if (key.isEmpty() || q.isEmpty()) return emptyList()
            return try {
                val enc = URLEncoder.encode(q, "UTF-8")
                val encKey = URLEncoder.encode(key, "UTF-8")
                val raw = httpGet("https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&videoCategoryId=10&maxResults=14&q=$enc&key=$encKey")
                val items = JSONObject(raw).optJSONArray("items") ?: return emptyList()
                val out = mutableListOf<JSONObject>()
                for (i in 0 until items.length()) {
                    val obj = items.optJSONObject(i) ?: continue
                    val vid = obj.optJSONObject("id")?.optString("videoId").orEmpty().trim()
                    val sn = obj.optJSONObject("snippet") ?: continue
                    val rawTitle = decodeHtml(sn.optString("title", "Track"))
                    val chTitle = decodeHtml(sn.optString("channelTitle", "Official Artist"))
                    if (officialOnly && !isOfficial(rawTitle, chTitle, q)) continue
                    val thumbs = sn.optJSONObject("thumbnails")
                    val cover = thumbs?.optJSONObject("high")?.optString("url").orEmpty()
                        .ifEmpty { thumbs?.optJSONObject("medium")?.optString("url").orEmpty() }
                        .ifEmpty { thumbs?.optJSONObject("default")?.optString("url").orEmpty() }
                    out.add(JSONObject().apply {
                        put("id", if (vid.isNotEmpty()) "yt_$vid" else "yt_$i")
                        put("rawId", vid)
                        put("title", rawTitle)
                        put("artist", chTitle)
                        put("cover", cover)
                        put("directUrl", "")
                        put("ytVideoId", vid)
                        put("official", true)
                    })
                }
                out
            } catch (_: Exception) {
                emptyList()
            }
        }

        @JavascriptInterface
        fun searchKeylessAsync(reqId: String, query: String, officialOnly: Boolean) {
            searchKeylessAsyncWithKey(reqId, query, officialOnly, "")
        }

        @JavascriptInterface
        fun searchKeylessAsyncWithKey(reqId: String, query: String, officialOnly: Boolean, ytApiKey: String) {
            ioPool.execute {
                val arr = JSONArray()
                try {
                    val saavnList = searchTracksSync(query, officialOnly)
                    val list = if (saavnList.isNotEmpty()) {
                        saavnList
                    } else if (ytApiKey.isNotBlank()) {
                        searchWithYtApiKeySync(query, ytApiKey, officialOnly)
                    } else {
                        emptyList()
                    }
                    list.forEach { arr.put(it) }
                } catch (_: Exception) {}
                val payload = JSONObject.quote(arr.toString())
                runOnUiThread {
                    try {
                        if (::webView.isInitialized) {
                            webView.evaluateJavascript("window.__onNativeResult('$reqId', $payload)", null)
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        @JavascriptInterface
        fun suggestSpotifyAsync(
            reqId: String,
            seedId: String,
            title: String,
            artist: String,
            officialOnly: Boolean,
            favArtistsCsv: String,
            favVibesJson: String,
            skipTitlesPipe: String,
            skipArtistsCsv: String,
            playedTitlesPipe: String = ""
        ) {
            ioPool.execute {
                val resJson = suggestSpotifyStyleSync(
                    seedId, title, artist, officialOnly,
                    favArtistsCsv, favVibesJson, skipTitlesPipe, skipArtistsCsv, playedTitlesPipe
                )
                val payload = JSONObject.quote(resJson)
                runOnUiThread {
                    webView.evaluateJavascript("window.__onNativeResult('$reqId', $payload)", null)
                }
            }
        }
    }
}
