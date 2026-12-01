package cz.martin.kinecko

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

const val BASE_URL = "https://prehraj.to"

/** Odkud položka pochází. */
enum class Source(val label: String) {
    PREHRAJ("Prehraj.to"),
    BOMBUJ("Bombuj"),
}

/** Druh položky: soubor (prehraj.to), film nebo seriál (bombuj). */
enum class Kind { FILE, FILM, SERIAL }

data class Video(
    val title: String,
    val url: String,
    val thumb: String?,
    val duration: String?,
    val size: String?,
    val source: Source = Source.PREHRAJ,
    val kind: Kind = Kind.FILE,
    val year: String? = null,
    /** např. „CZ 65%“ u bombuje */
    val badge: String? = null,
)

/** Sdílí cookies s WebView → přihlášení z WebView platí i pro OkHttp. */
class WebViewCookieJar : CookieJar {
    private val cm get() = CookieManager.getInstance()
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { cm.setCookie(url.toString(), it.toString()) }
    }
    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        cm.getCookie(url.toString())
            ?.split(";")
            ?.mapNotNull { Cookie.parse(url, it.trim()) }
            ?: emptyList()
}

class PrehrajClient(context: Context) {

    val userAgent: String = WebSettings.getDefaultUserAgent(context)

    private val http = OkHttpClient.Builder()
        .cookieJar(WebViewCookieJar())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /**
     * Vyhledávání. Parser záměrně nespoléhá na CSS třídy (ty se mění),
     * ale na tvar URL videa: /nazev-videa/hexadecimalni-id
     */
    suspend fun search(query: String, page: Int = 1): List<Video> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        val url = "$BASE_URL/hledej/$q" + if (page > 1) "?vp-page=$page" else ""
        val html = get(url)
        parseResults(html)
    }

    private fun get(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept-Language", "cs-CZ,cs;q=0.9")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Server vrátil ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    private val videoPath = Regex("^/[^/?#]+/[0-9a-f]{8,}$")
    private val durationRe = Regex("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b")
    private val sizeRe = Regex("\\b\\d+(?:[.,]\\d+)?\\s?(?:GB|MB|KB)\\b", RegexOption.IGNORE_CASE)

    private fun parseResults(html: String): List<Video> {
        val doc = Jsoup.parse(html, BASE_URL)
        return doc.select("a[href]").mapNotNull { a ->
            val abs = a.absUrl("href").substringBefore("?").substringBefore("#")
            val path = runCatching { URI(abs).path }.getOrNull() ?: return@mapNotNull null
            if (!abs.startsWith(BASE_URL) || !videoPath.matches(path)) return@mapNotNull null

            val img = a.selectFirst("img")
            val thumb = img?.let { i ->
                listOf("data-src", "data-original", "data-lazy-src", "src")
                    .map { i.absUrl(it) }
                    .firstOrNull { it.isNotBlank() && !it.startsWith("data:") }
            }
            val text = a.text()
            val title = listOf(
                a.attr("title"),
                a.selectFirst("h1,h2,h3,h4,[class*=title],[class*=name]")?.text().orEmpty(),
                img?.attr("alt").orEmpty(),
                text.replace(durationRe, "").replace(sizeRe, ""),
            ).map { it.trim() }.firstOrNull { it.isNotBlank() } ?: return@mapNotNull null

            Video(
                title = title,
                url = abs,
                thumb = thumb,
                duration = durationRe.find(text)?.value,
                size = sizeRe.find(text)?.value,
            )
        }
            // stejné video bývá na stránce víckrát (obrázek + titulek) → slít
            .groupBy { it.url }
            .map { (_, list) ->
                list.reduce { acc, v ->
                    acc.copy(
                        title = if (acc.title.length >= v.title.length) acc.title else v.title,
                        thumb = acc.thumb ?: v.thumb,
                        duration = acc.duration ?: v.duration,
                        size = acc.size ?: v.size,
                    )
                }
            }
    }
}
