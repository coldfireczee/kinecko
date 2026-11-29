package cz.martin.kinecko

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

private sealed interface PState {
    data object Loading : PState
    data class Ready(val stream: Stream) : PState
    data object Fallback : PState
}

@Composable
fun PlayerScreen(
    pageUrl: String,
    title: String,
    userAgent: String,
    prefs: Prefs,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var state by remember { mutableStateOf<PState>(PState.Loading) }

    FullscreenLandscape()
    BackHandler { onBack() }

    LaunchedEffect(pageUrl) {
        val s = VideoResolver.resolve(ctx, pageUrl)
        state = if (s != null) PState.Ready(s) else PState.Fallback
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val s = state) {
            PState.Loading -> Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(title, fontSize = 16.sp, textAlign = TextAlign.Center)
                Text("Chystám projekci…", color = TextDim, fontSize = 13.sp)
            }
            is PState.Ready -> ExoPlayerView(s.stream, userAgent, prefs)
            PState.Fallback -> WebFallback(pageUrl)
        }
    }
}

@OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun ExoPlayerView(stream: Stream, userAgent: String, prefs: Prefs) {
    val ctx = LocalContext.current
    val player = remember {
        val cookies = CookieManager.getInstance().getCookie(stream.url)
            ?: CookieManager.getInstance().getCookie(BASE_URL)
        val headers = buildMap {
            put("Referer", stream.pageUrl)
            if (!cookies.isNullOrBlank()) put("Cookie", cookies)
        }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)

        val subs = stream.subtitles.map { url ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setMimeType(if (url.contains(".srt", true)) MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT)
                .setLanguage("cs")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        }
        val item = MediaItem.Builder()
            .setUri(stream.url)
            .setSubtitleConfigurations(subs)
            .apply { if (stream.url.contains(".m3u8")) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .build()

        ExoPlayer.Builder(ctx)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build().apply {
                setMediaItem(item, prefs.position(stream.pageUrl))
                prepare()
                playWhenReady = true
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            // pamatuj si, kde jsi skončil (když jsi nedokoukal)
            val pos = player.currentPosition
            val dur = player.duration
            prefs.savePosition(stream.pageUrl, if (dur > 0 && pos > dur - 60_000) 0 else pos)
            player.release()
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            PlayerView(c).apply {
                this.player = player
                layoutParams = ViewGroup.LayoutParams(-1, -1)
                setShowNextButton(false)
                setShowPreviousButton(false)
                setShowSubtitleButton(true)
                keepScreenOn = true
            }
        },
    )
}

/** Záloha: když se nepodaří vytáhnout stream, pustí se jejich vlastní přehrávač. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebFallback(pageUrl: String) {
    Column(Modifier.fillMaxSize()) {
        Text(
            "Přímý stream se nepodařilo najít – hraju přes web.",
            color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(8.dp),
        )
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webViewClient = WebViewClient()
                    webChromeClient = WebChromeClient()
                    keepScreenOn = true
                    loadUrl(pageUrl)
                }
            },
        )
    }
}

@Composable
private fun FullscreenLandscape() {
    val activity = LocalContext.current as Activity
    DisposableEffect(Unit) {
        val window = activity.window
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        val oldOrientation = activity.requestedOrientation
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            ctrl.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = oldOrientation
        }
    }
}
