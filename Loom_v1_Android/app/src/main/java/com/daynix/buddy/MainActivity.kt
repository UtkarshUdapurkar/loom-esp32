package com.daynix.buddy

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val bgHandler = Handler(Looper.getMainLooper())
    private var bgKeepAliveRunnable: Runnable? = null

    private val stateListener: () -> Unit = {
        runOnUiThread {
            if (::webView.isInitialized) {
                webView.evaluateJavascript("if(window.onNativeStateChange)window.onNativeStateChange();", null)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                getSharedPreferences("loom_crash", MODE_PRIVATE).edit()
                    .putString("last_error", "${e.javaClass.simpleName}: ${e.message}")
                    .apply()
            }
            prevHandler?.uncaughtException(t, e)
        }

        requestRuntimePermissions()

        val createdWebView = runCatching {
            WebView(this).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                isLongClickable = false
                overScrollMode = WebView.OVER_SCROLL_NEVER
                setBackgroundColor(Color.parseColor("#080808"))
                webViewClient = WebViewClient()
                webChromeClient = WebChromeClient()
                addJavascriptInterface(LoomBridge(), "LoomBridge")
                val htmlDoc = runCatching {
                    assets.open("index.html").bufferedReader().use { it.readText() }
                }.getOrNull()
                if (htmlDoc != null) {
                    loadDataWithBaseURL("https://loom-player.local/", htmlDoc, "text/html", "UTF-8", null)
                } else {
                    loadUrl("file:///android_asset/index.html")
                }
            }
        }.getOrNull()

        if (createdWebView != null) {
            webView = createdWebView
            setContentView(webView)
        } else {
            val tv = TextView(this).apply {
                val lastErr = getSharedPreferences("loom_crash", MODE_PRIVATE).getString("last_error", null)
                text = "Loom WebView failed to start.\n${lastErr ?: "Check Android System WebView"}"
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#080808"))
                setPadding(48, 96, 48, 48)
            }
            setContentView(tv)
            return
        }

        LoomPlaybackService.onControlAction = { action ->
            runOnUiThread {
                val js = when (action) {
                    "PREV" -> "if(window.prevTrack)prevTrack();"
                    "NEXT" -> "if(window.nextTrack)nextTrack();"
                    "PLAY_PAUSE" -> "if(window.togglePlay)togglePlay();"
                    else -> ""
                }
                if (js.isNotEmpty() && ::webView.isInitialized) {
                    webView.evaluateJavascript(js, null)
                }
            }
        }

        audioManager = getSystemService(AudioManager::class.java)
        runCatching { requestAudioFocus() }
        startPlaybackService()
        if (hasBlePermissions()) {
            startBleService(LoomBleService.ACTION_SCAN)
        }
        LoomStateStore.addListener(stateListener)
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(true)
                .build()
            audioFocusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    override fun onPause() {
        super.onPause()
        if (::webView.isInitialized) {
            webView.resumeTimers()
            webView.evaluateJavascript("if(window.onBgState)window.onBgState(true);", null)
            startBgKeepAlive()
        }
    }

    private fun startBgKeepAlive() {
        stopBgKeepAlive()
        val r = object : Runnable {
            override fun run() {
                if (::webView.isInitialized && LoomStateStore.isPlaying) {
                    webView.resumeTimers()
                    webView.evaluateJavascript("if(window.loomBgTick)window.loomBgTick();", null)
                    bgHandler.postDelayed(this, 4000L)
                }
            }
        }
        bgKeepAliveRunnable = r
        bgHandler.postDelayed(r, 2000L)
    }

    private fun stopBgKeepAlive() {
        bgKeepAliveRunnable?.let { bgHandler.removeCallbacks(it) }
        bgKeepAliveRunnable = null
    }

    override fun onResume() {
        super.onResume()
        stopBgKeepAlive()
        runCatching { requestAudioFocus() }
        if (::webView.isInitialized) {
            webView.onResume()
            webView.resumeTimers()
            webView.evaluateJavascript("if(window.onBgState)window.onBgState(false);", null)
        }
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1001)
    }

    private fun hasBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && hasBlePermissions()) {
            startBleService(LoomBleService.ACTION_SCAN)
        }
    }

    private fun startPlaybackService() {
        runCatching {
            val i = Intent(this, LoomPlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
        }
    }

    private fun startBleService(action: String) {
        runCatching {
            val i = Intent(this, LoomBleService::class.java).apply { this.action = action }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
        }
    }

    override fun onDestroy() {
        stopBgKeepAlive()
        LoomStateStore.removeListener(stateListener)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        }
        super.onDestroy()
    }

    inner class LoomBridge {
        @JavascriptInterface
        fun getStateJson(): String = LoomStateStore.toJson()

        @JavascriptInterface
        fun sendCommand(cmd: String) {
            runOnUiThread {
                when (cmd) {
                    "SCAN" -> startBleService(LoomBleService.ACTION_SCAN)
                    "DISCONNECT" -> startBleService(LoomBleService.ACTION_DISCONNECT)
                    "PREV" -> if (::webView.isInitialized) webView.evaluateJavascript("if(window.prevTrack)prevTrack();", null)
                    "NEXT" -> if (::webView.isInitialized) webView.evaluateJavascript("if(window.nextTrack)nextTrack();", null)
                    "PLAY_PAUSE" -> if (::webView.isInitialized) webView.evaluateJavascript("if(window.togglePlay)togglePlay();", null)
                    else -> LoomBleService.sendCommand(cmd)
                }
            }
        }

        @JavascriptInterface
        fun pickLocalAudio() {
            runOnUiThread {
                runCatching {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "audio/*"
                    }
                    startActivityForResult(intent, 2002)
                }
            }
        }

        @JavascriptInterface
        fun openExternalUrl(url: String) {
            runOnUiThread {
                runCatching {
                    val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    startActivity(viewIntent)
                }
            }
        }

        @JavascriptInterface
        fun syncTrack(title: String, artist: String, playing: Boolean) {
            runOnUiThread {
                startPlaybackService()
                LoomPlaybackService.syncState(title, artist, playing)
                if (LoomStateStore.bleConnected) {
                    val safeTitle = title.take(40)
                    val safeArtist = artist.take(32)
                    val playFlag = if (playing) 1 else 0
                    LoomBleService.sendCommand("TRACK|$safeTitle|$safeArtist|$playFlag")
                }
            }
        }
    }
}
