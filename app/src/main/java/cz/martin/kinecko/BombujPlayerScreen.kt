package cz.martin.kinecko

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import cz.martin.kinecko.web.AdBlocker
import cz.martin.kinecko.web.PlayerIsolator

/** Stav WebView, který musí přežít rekompozice. */
private class BombujWebState {
    var webView: WebView? = null
    var fullscreenBox: FrameLayout? = null
    var customView: View? = null
    var customCallback: WebChromeClient.CustomViewCallback? = null
}

/**
 * Přehrávání z bombuje: stránka filmu ve WebView, kde se schová všechno kromě
 * přehrávače (lze přepnout na celou stránku), blokují se reklamy a vyskakovací okna.
 * Captchy hostingů odklikává uživatel sám.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BombujPlayerScreen(url: String, title: String, kind: Kind, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val state = remember { BombujWebState() }
    // U seriálu je potřeba nejdřív vybrat epizodu → začínáme celou stránkou.
    var playerOnly by remember { mutableStateOf(kind != Kind.SERIAL) }
    var progress by remember { mutableIntStateOf(0) }
    var blocked by remember { mutableIntStateOf(0) }
    var fullscreen by remember { mutableStateOf(false) }

    fun exitFullscreen() {
        val v = state.customView ?: return
        state.fullscreenBox?.removeView(v)
        state.fullscreenBox?.visibility = View.GONE
        state.webView?.visibility = View.VISIBLE
        state.customCallback?.onCustomViewHidden()
        state.customView = null
        state.customCallback = null
        fullscreen = false
    }

    // celá obrazovka videa = na šířku, bez systémových lišt
    DisposableEffect(fullscreen) {
        val ctrl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (fullscreen) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ctrl.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {}
    }
    DisposableEffect(Unit) {
        onDispose {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
            CookieManager.getInstance().flush()
        }
    }

    BackHandler {
        val wv = state.webView
        when {
            state.customView != null -> exitFullscreen()
            wv != null && wv.canGoBack() -> wv.goBack()
            else -> onBack()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
            if (!fullscreen) Row(
                Modifier.fillMaxWidth().background(Bg).statusBarsPadding().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět") }
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SourceTag(Source.BOMBUJ)
                        if (blocked > 0) Text("  🛡 zablokováno $blocked", color = TextDim, fontSize = 11.sp)
                    }
                }
                Text(
                    if (playerOnly) "Celá stránka" else "Jen přehrávač",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.focusCard(RoundedCornerShape(8.dp), 1.04f) {
                        playerOnly = !playerOnly
                        state.webView?.reload()
                    }.background(SurfaceHi).padding(horizontal = 10.dp, vertical = 6.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            if (progress in 1..99 && !fullscreen) LinearProgressIndicator(
                progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp), color = Accent,
            )

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    createBombujWeb(
                        c, url, state,
                        playerOnly = { playerOnly },
                        onProgress = { progress = it },
                        onBlocked = { blocked++ },
                        onFullscreen = { fullscreen = it },
                    )
                },
                onRelease = {
                    state.webView?.apply { stopLoading(); destroy() }
                    state.webView = null
                },
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createBombujWeb(
    c: Context,
    url: String,
    state: BombujWebState,
    playerOnly: () -> Boolean,
    onProgress: (Int) -> Unit,
    onBlocked: () -> Unit,
    onFullscreen: (Boolean) -> Unit,
): View {
    val root = FrameLayout(c).apply { layoutParams = ViewGroup.LayoutParams(-1, -1) }
    val box = FrameLayout(c).apply { visibility = View.GONE; setBackgroundColor(android.graphics.Color.BLACK) }
    val wv = WebView(c)

    fun block(): Boolean {
        wv.post { onBlocked() }
        return true
    }

    fun inject(view: WebView) {
        view.evaluateJavascript(AdBlocker.CLEANUP_JS, null)
        if (playerOnly()) view.evaluateJavascript(PlayerIsolator.ISOLATE_JS, null)
    }

    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(wv, true) // přehrávače běží v iframech cizích domén
    }
    wv.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        loadWithOverviewMode = true
        useWideViewPort = true
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(true) // nová okna zahazujeme v onCreateWindow
    }
    wv.keepScreenOn = true

    wv.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val scheme = request.url.scheme?.lowercase()
            if (scheme in setOf("about", "blob", "data", "javascript")) return false
            if (scheme != "http" && scheme != "https") return block() // intent://, market://
            if (request.isForMainFrame && !AdBlocker.isAllowedMainFrame(request.url)) return block()
            return false
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (AdBlocker.isAd(request.url)) {
                block()
                return AdBlocker.emptyResponse()
            }
            return null
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) = onProgress(5)

        override fun onPageFinished(view: WebView, url: String?) {
            onProgress(100)
            inject(view)
        }
    }

    wv.webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            onProgress(newProgress)
            if (newProgress in 60..99) inject(view)
        }

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
            block()
            return false
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (state.customView != null) { callback.onCustomViewHidden(); return }
            state.customView = view
            state.customCallback = callback
            box.addView(view, FrameLayout.LayoutParams(-1, -1))
            box.visibility = View.VISIBLE
            wv.visibility = View.INVISIBLE
            onFullscreen(true)
        }

        override fun onHideCustomView() {
            val v = state.customView ?: return
            box.removeView(v)
            box.visibility = View.GONE
            wv.visibility = View.VISIBLE
            state.customCallback?.onCustomViewHidden()
            state.customView = null
            state.customCallback = null
            onFullscreen(false)
        }
    }

    root.addView(wv, FrameLayout.LayoutParams(-1, -1))
    root.addView(box, FrameLayout.LayoutParams(-1, -1))
    state.webView = wv
    state.fullscreenBox = box
    wv.loadUrl(url)
    return root
}
