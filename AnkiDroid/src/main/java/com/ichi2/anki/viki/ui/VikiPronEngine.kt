// SPDX-License-Identifier: GPL-3.0-or-later
// Viki Words：离线跟读评分桥——一个 Activity 共用一个隐藏 WebView，加载 Pronunciada WASM 与模型。
package com.ichi2.anki.viki.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import com.ichi2.anki.viki.PronPhone
import com.ichi2.anki.viki.PronScorePayload
import com.ichi2.anki.viki.PronWordScore
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.lang.ref.WeakReference

object VikiPronEngine {
    private const val HOST = "viki.pron.local"
    private const val TAG = "VikiPron"

    interface Listener {
        fun onState(state: String, message: String) {}

        fun onResult(payload: PronScorePayload) {}

        fun onNoSpeech(
            durationMs: Int,
            noiseFloor: Double,
            threshold: Double,
        ) {}

        fun onError(message: String) {}
    }

    private val main = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var activityRef: WeakReference<Activity>? = null
    private var ready = false
    private var loading = false
    private var pendingStart: String? = null
    private var listener: Listener? = null
    private var lastState: String = "idle"

    // 2026-12-23 跟读收音治理：蓝牙耳机麦克风要走 SCO 通话路由，WebView 的 getUserMedia 自己不会切。
    private var audioManager: AudioManager? = null
    private var prevAudioMode: Int = AudioManager.MODE_NORMAL
    private var commDeviceSet: Boolean = false
    private var scoStarted: Boolean = false
    private var routeDelayMs: Long = 0

    private fun beginMicRoute(ctx: Context) {
        if (audioManager != null) return
        val am = ctx.applicationContext.getSystemService(AudioManager::class.java) ?: return
        audioManager = am
        prevAudioMode = am.mode
        routeDelayMs = 0
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val sco =
                    am.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                if (sco != null) {
                    am.mode = AudioManager.MODE_IN_COMMUNICATION
                    commDeviceSet = am.setCommunicationDevice(sco)
                    routeDelayMs = if (commDeviceSet) 350 else 0
                    Log.i(TAG, "mic route -> ${sco.type} set=$commDeviceSet mode=${am.mode}")
                }
            } else {
                @Suppress("DEPRECATION")
                val hasBt =
                    am.getDevices(AudioManager.GET_DEVICES_INPUTS).any {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    }
                if (hasBt) {
                    am.mode = AudioManager.MODE_IN_COMMUNICATION
                    @Suppress("DEPRECATION")
                    am.startBluetoothSco()
                    @Suppress("DEPRECATION")
                    am.isBluetoothScoOn = true
                    scoStarted = true
                    routeDelayMs = 350
                    Log.i(TAG, "mic route -> legacy SCO")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "beginMicRoute failed: ${e.message}")
        }
    }

    private fun endMicRoute() {
        val am = audioManager ?: return
        audioManager = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && commDeviceSet) {
                am.clearCommunicationDevice()
            }
            if (scoStarted) {
                @Suppress("DEPRECATION")
                am.stopBluetoothSco()
                @Suppress("DEPRECATION")
                am.isBluetoothScoOn = false
            }
            if (commDeviceSet || scoStarted) am.mode = prevAudioMode
        } catch (e: Exception) {
            Log.w(TAG, "endMicRoute failed: ${e.message}")
        }
        commDeviceSet = false
        scoStarted = false
        routeDelayMs = 0
    }

    fun isReady(): Boolean = ready

    fun attach(activity: Activity) {
        activityRef = WeakReference(activity)
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun ensure(ctx: Context) {
        if (webView != null) return
        val activity =
            ctx.findActivity() ?: activityRef?.get() ?: run {
                listener?.onError("无法初始化跟读引擎")
                return
            }
        activityRef = WeakReference(activity)
        val wv =
            WebView(activity).apply {
                setBackgroundColor(Color.TRANSPARENT)
                alpha = 0f
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                webViewClient =
                    object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest,
                        ): WebResourceResponse? {
                            val uri = request.url ?: return blocked()
                            if (uri.scheme != "https" || uri.host != HOST) return blocked()
                            val path = uri.path?.takeIf { it.isNotEmpty() && it != "/" } ?: "/engine.html"
                            if (path.contains("..")) return notFound()
                            return try {
                                val stream = activity.assets.open("viki-www$path")
                                val mime =
                                    when {
                                        path.endsWith(".html") -> "text/html"
                                        path.endsWith(".js") -> "application/javascript"
                                        path.endsWith(".json") -> "application/json"
                                        path.endsWith(".wasm") -> "application/wasm"
                                        path.endsWith(".css") -> "text/css"
                                        else -> "application/octet-stream"
                                    }
                                WebResourceResponse(
                                    mime,
                                    if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")) "utf-8" else null,
                                    200,
                                    "OK",
                                    mapOf("Cache-Control" to "no-store", "Access-Control-Allow-Origin" to "*"),
                                    stream,
                                )
                            } catch (e: IOException) {
                                notFound()
                            }
                        }
                    }
                webChromeClient =
                    object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest) {
                            main.post {
                                val granted =
                                    ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) ==
                                        PackageManager.PERMISSION_GRANTED
                                if (granted && request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                                    request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                                } else {
                                    request.deny()
                                }
                            }
                        }
                    }
                addJavascriptInterface(Bridge(), "VikiPronBridge")
            }
        webView = wv
        loading = true
        ready = false
        lastState = "loading"
        runCatching {
            val parent = activity.findViewById<ViewGroup>(android.R.id.content)
            parent.addView(wv, ViewGroup.LayoutParams(1, 1))
        }.onFailure {
            listener?.onError("无法挂载跟读引擎")
            loading = false
            return
        }
        wv.loadUrl("https://$HOST/engine.html")
    }

    fun start(
        ctx: Context,
        text: String,
        activeListener: Listener,
    ) {
        listener = activeListener
        beginMicRoute(ctx)
        if (ready) {
            dispatchStart(text)
            return
        }
        pendingStart = text
        activeListener.onState("loading", "正在加载离线模型…")
        ensure(ctx)
    }

    private fun dispatchStart(text: String) {
        val delay = routeDelayMs
        main.postDelayed(
            { eval("window.VikiPron && VikiPron.start(${JSONObject.quote(text)})") },
            delay,
        )
    }

    fun stop() {
        if (ready) eval("window.VikiPron && VikiPron.stop()")
    }

    fun cancel() {
        pendingStart = null
        if (ready) eval("window.VikiPron && VikiPron.cancel()")
        endMicRoute()
    }

    fun clearListener(activeListener: Listener) {
        if (listener === activeListener) {
            cancel()
            listener = null
        }
    }

    fun destroy() {
        pendingStart = null
        listener = null
        endMicRoute()
        ready = false
        loading = false
        lastState = "idle"
        val wv = webView
        webView = null
        runCatching {
            wv?.removeJavascriptInterface("VikiPronBridge")
            (wv?.parent as? ViewGroup)?.removeView(wv)
            wv?.destroy()
        }
    }

    private fun eval(js: String) {
        val wv = webView ?: return
        main.post { runCatching { wv.evaluateJavascript(js, null) } }
    }

    private fun blocked(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf()))

    private fun notFound(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(byteArrayOf()))

    private class Bridge {
        @JavascriptInterface
        fun onState(
            state: String,
            message: String,
        ) {
            main.post {
                lastState = state
                Log.d(TAG, "state=$state msg=$message")
                if (state == "loading") loading = true
                if (state == "ready") {
                    ready = true
                    loading = false
                    val pending = pendingStart
                    pendingStart = null
                    if (pending != null) dispatchStart(pending)
                }
                if (state == "ready" || state == "idle") endMicRoute()
                listener?.onState(state, message)
            }
        }

        @JavascriptInterface
        fun onResult(json: String) {
            val payload = parsePayload(json)
            main.post {
                endMicRoute()
                if (payload != null) {
                    Log.i(
                        TAG,
                        "result text=${payload.text} score=${payload.rawScore} audioMs=${payload.audioMs} " +
                            "end=${payload.endReason} noise=${payload.vadNoiseFloor} thr=${payload.vadThreshold}",
                    )
                    listener?.onResult(payload)
                } else {
                    listener?.onError("评分结果解析失败")
                }
            }
        }

        @JavascriptInterface
        fun onNoSpeech(
            durationMs: Int,
            noiseFloor: Double,
            threshold: Double,
        ) {
            main.post {
                endMicRoute()
                Log.i(TAG, "noSpeech durationMs=$durationMs noise=$noiseFloor thr=$threshold")
                listener?.onNoSpeech(durationMs, noiseFloor, threshold)
            }
        }

        @JavascriptInterface
        fun onError(message: String) {
            main.post {
                endMicRoute()
                Log.w(TAG, "error=$message")
                listener?.onError(message)
            }
        }
    }

    private fun parsePayload(json: String): PronScorePayload? =
        runCatching {
            val o = JSONObject(json)
            val arr = o.optJSONArray("words") ?: return@runCatching null
            val words =
                (0 until arr.length()).map { i ->
                    val wo = arr.getJSONObject(i)
                    val phones =
                        wo.optJSONArray("phones")?.let { pa ->
                            (0 until pa.length()).map { j ->
                                val po = pa.getJSONObject(j)
                                PronPhone(po.optString("ipa", po.optString("p")), po.optDouble("prob", 0.0))
                            }
                        } ?: emptyList()
                    PronWordScore(
                        word = wo.optString("text"),
                        score = wo.optInt("score", 0),
                        rawProb = wo.optDouble("rawProb", 0.0),
                        phones = phones,
                    )
                }
            val vad = o.optJSONObject("vad")
            PronScorePayload(
                text = o.optString("text"),
                words = words,
                rawScore = o.optInt("rawScore", 0),
                audioMs = o.optInt("audioMs", 0),
                durationMs = o.optInt("durationMs", 0),
                inferMs = o.optInt("inferMs", 0),
                endReason = o.optString("endReason", ""),
                vadNoiseFloor = vad?.optDouble("noiseFloor", 0.0) ?: 0.0,
                vadThreshold = vad?.optDouble("threshold", 0.0) ?: 0.0,
            )
        }.getOrNull()

    private fun Context.findActivity(): Activity? {
        var c = this
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }
}