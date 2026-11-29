package cz.martin.kinecko

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

data class Stream(
    val url: String,
    val subtitles: List<String>,
    val pageUrl: String,
)

/**
 * Otevře stránku videa ve skryté WebView (s tvými cookies), nechá doběhnout
 * jejich JavaScript a vytáhne z ní přímou adresu streamu.
 * Když nic nenajde, vrátí null a appka spadne do záložního přehrávání ve WebView.
 */
object VideoResolver {

    private const val JS = """
(function(){
  var s=[], t=[], m;
  var v=document.querySelector('video');
  if(v){
    if(v.currentSrc) s.push(v.currentSrc);
    if(v.src) s.push(v.src);
    v.querySelectorAll('source').forEach(function(e){ if(e.src) s.push(e.src); });
    v.querySelectorAll('track').forEach(function(e){ if(e.src) t.push(e.src); });
  }
  var html=document.documentElement.innerHTML.replace(/\\\//g,'/');
  var re=/(?:file|src)\s*:\s*["'](https?:[^"']+?\.(?:mp4|m3u8|mkv|webm)[^"']*)["']/gi;
  while((m=re.exec(html))) s.push(m[1]);
  var re2=/(https?:[^"'\s<>]+?\.(?:vtt|srt)[^"'\s<>]*)/gi;
  while((m=re2.exec(html))) t.push(m[1]);
  s=s.filter(function(x){ return x && x.indexOf('blob:')!==0; });
  return JSON.stringify({s:s, t:t});
})()
"""

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun resolve(context: Context, pageUrl: String): Stream? =
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            val wv = WebView(context)
            var finished = false
            var attempts = 0

            fun done(result: Stream?) {
                if (finished) return
                finished = true
                handler.removeCallbacksAndMessages(null)
                wv.stopLoading()
                wv.destroy()
                if (cont.isActive) cont.resume(result)
            }

            fun poll() {
                if (finished) return
                wv.evaluateJavascript(JS) { raw ->
                    val parsed = runCatching {
                        // evaluateJavascript vrací JSON-escapovaný string
                        val json = JSONObject(JSONArray("[$raw]").getString(0))
                        val s = json.getJSONArray("s").let { a -> List(a.length()) { a.getString(it) } }
                        val t = json.getJSONArray("t").let { a -> List(a.length()) { a.getString(it) } }
                        s.distinct() to t.distinct()
                    }.getOrNull()

                    val sources = parsed?.first.orEmpty()
                    if (sources.isNotEmpty()) {
                        // preferuj mp4/m3u8 s nejvyšší kvalitou v názvu, jinak první
                        val best = sources.maxByOrNull { qualityScore(it) } ?: sources.first()
                        done(Stream(best, parsed!!.second, pageUrl))
                    } else if (++attempts < 15) {
                        handler.postDelayed({ poll() }, 700)
                    } else {
                        done(null)
                    }
                }
            }

            wv.settings.javaScriptEnabled = true
            wv.settings.domStorageEnabled = true
            wv.settings.mediaPlaybackRequiresUserGesture = true // ať to nehraje naslepo
            wv.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    handler.postDelayed({ poll() }, 500)
                }
            }
            handler.postDelayed({ done(null) }, 25_000) // pojistka
            cont.invokeOnCancellation { handler.post { done(null) } }
            wv.loadUrl(pageUrl)
        }

    private fun qualityScore(url: String): Int {
        val q = Regex("(\\d{3,4})p").find(url)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val bonus = if (url.contains(".m3u8")) 1 else 0
        return q * 10 + bonus
    }
}
