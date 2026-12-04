package cz.martin.kinecko

import android.content.Context
import android.webkit.WebSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.util.concurrent.TimeUnit

const val BOMBUJ_MOVIES = "https://www.bombuj.si"
const val BOMBUJ_SERIES = "https://serialy.bombuj.si"

/** Detail filmu/seriálu z bombuje (z meta tagů – ty se mění nejméně). */
data class BombujDetail(
    val title: String,
    val description: String?,
    val image: String?,
    val year: String?,
    val genres: String?,
)

/** Epizoda seriálu z bombuje. */
data class Episode(
    val season: Int,
    val number: Int,
    val url: String,
    /** jazyk z textu odkazu, např. „CZ“ nebo „EN + tit“ */
    val lang: String?,
) {
    val code: String get() = "S%02dE%02d".format(season, number)
}

/**
 * Bombuj nemá API, čteme web. Parser stojí na tvaru URL, ne na CSS třídách:
 *  - film:   /online-film-{slug}       obálka /images/covers/all/{slug}.jpg
 *  - seriál: serialy…/serial-{slug}    obálka /images/covers/{slug}.jpg
 */
class BombujClient(context: Context) {

    val userAgent: String = WebSettings.getDefaultUserAgent(context)

    private val http = OkHttpClient.Builder()
        .cookieJar(WebViewCookieJar()) // přihlášení z WebView platí i tady
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Úvodní stránka pro hledání přes WebSearcher. */
    fun searchPage(kind: Kind): String =
        if (kind == Kind.SERIAL) "$BOMBUJ_SERIES/" else "$BOMBUJ_MOVIES/uvod.php"

    suspend fun movies(page: Int): List<Video> = withContext(Dispatchers.IO) {
        parseItems(getDoc("$BOMBUJ_MOVIES/zanre/obr/all.php?page=$page&sort=id&title=1&zaner=all"), Kind.FILM)
    }

    suspend fun series(page: Int): List<Video> = withContext(Dispatchers.IO) {
        parseItems(getDoc("$BOMBUJ_SERIES/zoznam-serialov/podla-zanru/index.php?page=$page&zaner=all&sort=id&nazov=1&dab="), Kind.SERIAL)
    }

    suspend fun detail(url: String): BombujDetail = withContext(Dispatchers.IO) {
        val doc = getDoc(url)
        fun meta(p: String) = doc.selectFirst("meta[property=$p], meta[name=$p]")?.attr("content")?.trim()?.ifBlank { null }

        val rawTitle = meta("og:title") ?: doc.title()
        val (title, yearFromTitle, _) = cleanTitle(rawTitle.substringBefore(" - ").substringBefore(" | "))
        val year = yearFromTitle ?: YEAR_IN_SLUG.find(url.substringAfterLast('-').let { "-$it" })?.groupValues?.get(1)
        // Žánry bývají v textu stránky jako „Akční / Komedie / Fantasy“
        val genres = doc.select("div, span, p, td").asSequence()
            .map { it.ownText().trim() }
            .firstOrNull { it.length in 5..80 && GENRES.containsMatchIn(it) && it.contains(" / ") }
        val image = meta("og:image")?.let { if (it.startsWith("/")) BOMBUJ_MOVIES + it else it }

        BombujDetail(
            title = title,
            description = meta("og:description") ?: meta("description"),
            image = image,
            year = year,
            genres = genres,
        )
    }

    /** Rozparsuje HTML našeptávače (z [cz.martin.kinecko.web.WebSearcher]). */
    fun parseSearchHtml(html: String, baseUrl: String): List<Video> =
        parseItems(Jsoup.parse(html, baseUrl), null)

    /**
     * Z odkazů nasbíraných na stránce seriálu vybere epizody tohoto seriálu.
     * Na stránce jsou i „nejnovější epizody“ jiných seriálů, proto se odkazy seskupí
     * podle názvu a vybere se skupina nejpodobnější seriálu (a s nejvíc epizodami).
     */
    fun parseEpisodes(links: List<Pair<String, String>>, seriesUrl: String): List<Episode> {
        val seriesSlug = SERIAL_PATH.find(seriesUrl)?.groupValues?.get(1)?.lowercase().orEmpty()
        val seriesBase = seriesSlug.replace(YEAR_IN_SLUG, "")

        val groups = links.mapNotNull { (href, text) ->
            val m = EPISODE_PATH.find(href) ?: return@mapNotNull null
            val base = m.groupValues[1].lowercase()
            val lang = Regex("""\d+x\d+\s*(.*)$""").find(text)?.groupValues?.get(1)?.trim()?.ifBlank { null }
            base to Episode(m.groupValues[2].toInt(), m.groupValues[3].toInt(), href.substringBefore('#'), lang)
        }.groupBy({ it.first }, { it.second })

        fun similarity(base: String): Int {
            val b = base.replace(YEAR_IN_SLUG, "")
            return when {
                base == seriesSlug -> 1000
                b == seriesBase -> 900
                base.startsWith(seriesBase) || seriesSlug.startsWith(b) -> 500
                else -> base.commonPrefixWith(seriesSlug).length * 10
            }
        }

        val best = groups.entries.maxByOrNull { (base, eps) -> similarity(base) + eps.size } ?: return emptyList()
        // jedna cizí „nejnovější epizoda“ s nepodobným názvem není náš seriál
        if (similarity(best.key) < 40 && best.value.size < 3) return emptyList()

        return best.value
            .distinctBy { it.season to it.number }
            .sortedWith(compareBy({ it.season }, { it.number }))
    }

    // ---------------------------------------------------------------------

    private fun getDoc(url: String): Document {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept-Language", "cs-CZ,cs;q=0.9,sk;q=0.8")
            .header("Referer", "$BOMBUJ_MOVIES/")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Bombuj vrátil ${resp.code}")
            return Jsoup.parse(resp.body?.string().orEmpty(), url)
        }
    }

    private class Builder(val url: String, val slug: String, val kind: Kind) {
        var title: String? = null
        var year: String? = null
        var badge: String? = null
        var thumb: String? = null
    }

    private fun parseItems(doc: Document, onlyKind: Kind?): List<Video> {
        val items = LinkedHashMap<String, Builder>()
        for (a in doc.select("a[href]")) {
            val href = a.absUrl("href").ifEmpty { a.attr("href") }.substringBefore('#')
            val (kind, slug) = classify(href) ?: continue
            if (onlyKind != null && kind != onlyKind) continue
            val b = items.getOrPut("$kind:$slug") { Builder(href, slug, kind) }

            val img = a.selectFirst("img")
            if (b.thumb == null && img != null) b.thumb = imageSrc(img)

            val raw = (a.selectFirst("h1, h2, h3, h4, h5, b, strong, [class*=title], [class*=nazov]")?.text()
                ?: a.text()).trim()
                .ifEmpty { img?.attr("alt")?.trim().orEmpty() }
                .ifEmpty { a.attr("title").trim() }
            if (raw.isNotEmpty()) {
                val (title, year, badge) = cleanTitle(raw)
                if (title.isNotEmpty() && (b.title == null || title.length < b.title!!.length)) b.title = title
                if (b.year == null) b.year = year
                if (b.badge == null) b.badge = badge
            }
        }
        return items.values.map { b ->
            Video(
                title = b.title ?: humanize(b.slug),
                url = b.url,
                thumb = b.thumb ?: coverFromSlug(b.slug, b.kind),
                duration = null,
                size = null,
                source = Source.BOMBUJ,
                kind = b.kind,
                year = b.year ?: YEAR_IN_SLUG.find(b.slug)?.groupValues?.get(1),
                badge = b.badge,
            )
        }
    }

    private fun classify(url: String): Pair<Kind, String>? {
        if (!url.contains("bombuj.", ignoreCase = true)) return null
        FILM_PATH.find(url)?.let { return Kind.FILM to it.groupValues[1].lowercase() }
        SERIAL_PATH.find(url)?.let { return Kind.SERIAL to it.groupValues[1].lowercase() }
        return null
    }

    private fun imageSrc(img: Element): String? {
        for (attr in listOf("data-src", "data-original", "data-lazy", "src")) {
            val v = img.absUrl(attr).ifEmpty { img.attr(attr) }
            if (v.startsWith("http") && !v.contains("ajax-loader")) return v
        }
        return null
    }

    private fun coverFromSlug(slug: String, kind: Kind) =
        if (kind == Kind.SERIAL) "$BOMBUJ_SERIES/images/covers/$slug.jpg"
        else "$BOMBUJ_MOVIES/images/covers/all/$slug.jpg"

    private fun humanize(slug: String) =
        slug.replace(YEAR_IN_SLUG, "").replace('-', ' ').replaceFirstChar { it.uppercase() }

    companion object {
        private val FILM_PATH = Regex("""/online-film-([a-z0-9][a-z0-9-]*)""", RegexOption.IGNORE_CASE)
        private val SERIAL_PATH = Regex("""/serial-([a-z0-9][a-z0-9-]*)""", RegexOption.IGNORE_CASE)
        /** /serial/{nazev}-{serie}x{epizoda} */
        const val EPISODE_JS_PATTERN = "/serial/[^/?#]+-\\d+x\\d+"
        private val EPISODE_PATH = Regex("""/serial/([a-z0-9][a-z0-9-]*?)-(\d+)x(\d+)""", RegexOption.IGNORE_CASE)
        private val YEAR_IN_SLUG = Regex("""-((?:19|20)\d{2})$""")
        private val TITLE_WITH_YEAR = Regex("""^(.+?)\s*\(((?:19|20)\d{2})\)""")
        private val TRAILING_BADGES = Regex("""\s+((?:CZ|SK|EN|TIT|DAB)\b.*?)?\s*(\d{1,3}\s*%)?\s*$""")
        private val GENRES = Regex("Akčn|Komedi|Drama|Horor|Thriller|Krimi|Fantasy|Sci-Fi|Animovan|Dobrodruž|Romantick|Rodinn|Životopis|Dokument|Válečn|Mysteri", RegexOption.IGNORE_CASE)

        /** "Street Fighter CZ 65%" → (Street Fighter, null, CZ 65%); "Peníze (2023) …" → (Peníze, 2023, null) */
        fun cleanTitle(raw: String): Triple<String, String?, String?> {
            val text = raw.replace(Regex("""\s+"""), " ").trim()
            TITLE_WITH_YEAR.find(text)?.let { return Triple(it.groupValues[1].trim(), it.groupValues[2], null) }
            val m = TRAILING_BADGES.find(text)
            val badge = m?.value?.trim()?.takeIf { it.isNotEmpty() }
            val title = if (badge != null) text.substring(0, m.range.first).trim() else text
            return Triple(title.ifEmpty { text }, null, badge)
        }
    }
}
