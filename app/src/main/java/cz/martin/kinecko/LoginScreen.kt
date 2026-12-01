package cz.martin.kinecko

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Jednorázové přihlášení. Používá normální web prehraj.to, takže appka
 * nikdy nevidí ani neukládá tvoje heslo – jen cookies, které si web nastaví sám.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(source: Source = Source.PREHRAJ, onDone: () -> Unit) {
    val startUrl = if (source == Source.BOMBUJ) "$BOMBUJ_MOVIES/uvod.php" else BASE_URL
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp, 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Přihlas se na ${source.label}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Pak klepni na Hotovo. Stačí jednou.", fontSize = 13.sp, color = TextDim)
            }
            Button(onClick = {
                CookieManager.getInstance().flush()
                onDone()
            }) { Text("Hotovo") }
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx ->
                CookieManager.getInstance().setAcceptCookie(true)
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = WebViewClient()
                    loadUrl(startUrl)
                }
            },
        )
    }
}
