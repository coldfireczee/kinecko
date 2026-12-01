package cz.martin.kinecko

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import cz.martin.kinecko.web.AdBlocker

/**
 * Přihlášení přes web daného zdroje, zabalené do vzhledu appky.
 * Appka nikdy nevidí heslo – web si sám uloží cookies, které pak používá i OkHttp a přehrávač.
 * Přihlášení se pozná samo (na stránce se objeví „Odhlásit“), tlačítko Hotovo je pojistka.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(
    source: Source = Source.PREHRAJ,
    reason: String? = null,
    onBack: (() -> Unit)? = null,
    onDone: () -> Unit,
) {
    val startUrl = if (source == Source.BOMBUJ) "$BOMBUJ_MOVIES/prihlasit.php" else BASE_URL
    var loading by remember { mutableStateOf(true) }
    var detected by remember { mutableStateOf(false) }

    fun finish() {
        if (detected) return
        detected = true
        CookieManager.getInstance().flush()
        onDone()
    }

    Column(Modifier.fillMaxSize().background(Bg)) {
        // hlavička
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 16.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět") }
            else Spacer(Modifier.width(12.dp))
            KineckoLogo(26.dp)
        }

        // vysvětlení
        Row(
            Modifier.fillMaxWidth().padding(16.dp, 12.dp).clip(RoundedCornerShape(16.dp)).background(CardBg).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(source.color()), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Lock, null, tint = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Přihlášení · ${source.label}", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    reason ?: "Přihlas se svým účtem. Stačí jednou, appka si to pamatuje.",
                    color = TextDim, fontSize = 12.sp,
                )
                Text("Heslo appka nevidí, ukládají se jen cookies webu.", color = TextDim, fontSize = 11.sp)
            }
        }

        // web v zaobleném okně
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(16.dp)).background(Color.White),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    CookieManager.getInstance().setAcceptCookie(true)
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                if (AdBlocker.isAd(request.url)) AdBlocker.emptyResponse() else null

                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                loading = true
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                loading = false
                                // Přihlášený uživatel má na stránce odkaz na odhlášení
                                view.evaluateJavascript(LOGGED_IN_JS) { r -> if (r == "true") view.post { finish() } }
                            }
                        }
                        loadUrl(startUrl)
                    }
                },
                onRelease = { it.destroy() },
            )
            if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
        }

        // Hotovo
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 12.dp)
                .focusCard(RoundedCornerShape(14.dp), 1.02f) { finish() }
                .background(Accent).padding(vertical = 14.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Check, null, tint = Color.White)
            Spacer(Modifier.width(8.dp))
            Text("Jsem přihlášený, pokračovat", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(2.dp))
    }
}

private const val LOGGED_IN_JS = """
(function(){
  var els = document.querySelectorAll('a, button');
  for (var i = 0; i < els.length; i++) {
    var h = (els[i].getAttribute('href') || '').toLowerCase();
    var t = (els[i].textContent || '').trim().toLowerCase();
    if (h.indexOf('odhlas') >= 0 || h.indexOf('logout') >= 0 || h.indexOf('signout') >= 0 ||
        t === 'odhlásit' || t === 'odhlásit se' || t === 'odhlásiť' || t === 'odhlásiť sa') return true;
  }
  return false;
})()
"""
