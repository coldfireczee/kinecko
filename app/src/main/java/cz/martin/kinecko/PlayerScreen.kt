package cz.martin.kinecko

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
    var fullscreen by remember { mutableStateOf(true) }

    SystemFullscreen(fullscreen)
    // Zpět: z fullscreenu nejdřív do okna, z okna pryč
    BackHandler { if (fullscreen) fullscreen = false else onBack() }

    LaunchedEffect(pageUrl) {
        val s = VideoResolver.resolve(ctx, pageUrl)
        state = if (s != null) PState.Ready(s) else PState.Fallback
    }

    when (val s = state) {
        PState.Loading -> Box(Modifier.fillMaxSize().background(Color.Black)) {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(title, fontSize = 16.sp, textAlign = TextAlign.Center)
                Text("Chystám projekci…", color = TextDim, fontSize = 13.sp)
            }
            IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět")
            }
        }
        is PState.Ready -> ExoPlayback(
            stream = s.stream, title = title, userAgent = userAgent, prefs = prefs,
            fullscreen = fullscreen, onToggleFullscreen = { fullscreen = !fullscreen },
            onClose = onBack,
        )
        PState.Fallback -> WebFallback(pageUrl, title, onClose = onBack)
    }
}

@OptIn(androidx.media3.common.util.UnstableApi::class)
private fun buildPlayer(ctx: Context, stream: Stream, userAgent: String, prefs: Prefs): ExoPlayer {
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

    return ExoPlayer.Builder(ctx)
        .setMediaSourceFactory(DefaultMediaSourceFactory(http))
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build().apply {
            setMediaItem(item, prefs.position(stream.pageUrl))
            prepare()
            playWhenReady = true
        }
}

@OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun ExoPlayback(
    stream: Stream,
    title: String,
    userAgent: String,
    prefs: Prefs,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val player = remember(stream) { buildPlayer(ctx, stream, userAgent, prefs) }
    var controlsVisible by remember { mutableStateOf(true) }

    DisposableEffect(player) {
        onDispose {
            // pamatuj si, kde jsi skončil (když jsi nedokoukal)
            val pos = player.currentPosition
            val dur = player.duration
            prefs.savePosition(stream.pageUrl, if (dur > 0 && pos > dur - 60_000) 0 else pos)
            player.release()
        }
    }

    val castActions = CastActions(
        onMirror = { if (!fullscreen) onToggleFullscreen(); openMirroring(ctx) },
        onExternal = { player.pause(); openInOtherApp(ctx, stream.url, title) },
    )

    @Composable
    fun Video(modifier: Modifier) {
        AndroidView(
            modifier = modifier,
            factory = { c ->
                PlayerView(c).apply {
                    layoutParams = ViewGroup.LayoutParams(-1, -1)
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    setShowSubtitleButton(true)
                    keepScreenOn = true
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { v -> controlsVisible = v == View.VISIBLE },
                    )
                    this.player = player
                }
            },
            onRelease = { it.player = null },
        )
    }

    if (fullscreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Video(Modifier.fillMaxSize())
            // horní lišta se zobrazuje spolu s ovládáním přehrávače
            if (controlsVisible) Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent)))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zavřít") }
                Text(
                    title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                )
                CastButton(castActions)
                IconButton(onClick = onToggleFullscreen) {
                    Icon(painterResource(R.drawable.ic_fullscreen_exit), "Zmenšit")
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zavřít") }
                Text(
                    title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                )
            }
            Video(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black))
            Text(
                title, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp),
            )
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onToggleFullscreen, shape = RoundedCornerShape(12.dp)) {
                    Icon(painterResource(R.drawable.ic_fullscreen), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Celá obrazovka")
                }
                CastButton(castActions, asButton = true)
            }
        }
    }
}

private data class CastActions(val onMirror: () -> Unit, val onExternal: (() -> Unit)?)

/** Tlačítko „Do TV“ s nabídkou: zrcadlení obrazovky / poslat do jiné appky. */
@Composable
private fun CastButton(actions: CastActions, asButton: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Box {
        if (asButton) {
            Button(
                onClick = { open = true }, shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SurfaceHi, contentColor = Color.White),
            ) {
                Icon(painterResource(R.drawable.ic_cast), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Do TV")
            }
        } else {
            IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_cast), "Do TV") }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text("Zrcadlit obrazovku na TV")
                        Text("Smart View / Odeslat obrazovku", fontSize = 12.sp, color = TextDim)
                    }
                },
                onClick = { open = false; actions.onMirror() },
            )
            actions.onExternal?.let { ext ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text("Poslat do jiné aplikace")
                            Text("Web Video Cast, VLC, LocalCast…", fontSize = 12.sp, color = TextDim)
                        }
                    },
                    onClick = { open = false; ext() },
                )
            }
        }
    }
}

private fun openMirroring(ctx: Context) {
    val intents = listOf(
        Intent("android.settings.CAST_SETTINGS"),
        Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
    )
    for (i in intents) {
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }
    Toast.makeText(
        ctx,
        "Stáhni horní lištu a zapni Smart View / Odeslat obrazovku",
        Toast.LENGTH_LONG,
    ).show()
}

private fun openInOtherApp(ctx: Context, url: String, title: String) {
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(url), if (url.contains(".m3u8")) "application/x-mpegURL" else "video/*")
        .putExtra("title", title)
    try {
        ctx.startActivity(Intent.createChooser(view, "Pustit v…"))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(ctx, "Nemáš žádnou appku na video. Zkus Web Video Cast nebo VLC.", Toast.LENGTH_LONG).show()
    }
}

/** Záloha: když se nepodaří vytáhnout stream, pustí se jejich vlastní přehrávač. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebFallback(pageUrl: String, title: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zavřít") }
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                Text("Hraju přes web (přímý stream nenalezen)", color = TextDim, fontSize = 11.sp)
            }
            CastButton(CastActions(onMirror = { openMirroring(ctx) }, onExternal = null))
        }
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
            onRelease = { it.destroy() },
        )
    }
}

/** Fullscreen = na šířku a bez systémových lišt; jinak běžný režim. */
@Composable
private fun SystemFullscreen(enabled: Boolean) {
    val activity = LocalContext.current as Activity
    DisposableEffect(enabled) {
        val window = activity.window
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ctrl.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            ctrl.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}
