package cz.martin.kinecko

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("kinecko", Context.MODE_PRIVATE)

    /** Přihlášení k prehraj.to (kvůli rychlosti stahování). */
    var loggedIn: Boolean
        get() = sp.getBoolean("logged_in", false)
        set(v) = sp.edit().putBoolean("logged_in", v).apply()

    /** Přihlášení k bombuji (VIP). */
    var bombujLoggedIn: Boolean
        get() = sp.getBoolean("bombuj_logged_in", false)
        set(v) = sp.edit().putBoolean("bombuj_logged_in", v).apply()

    /** Poslední zvolený filtr zdroje ve vyhledávání: null = vše. */
    var searchSource: Source?
        get() = sp.getString("search_source", null)?.let { runCatching { Source.valueOf(it) }.getOrNull() }
        set(v) = sp.edit().putString("search_source", v?.name).apply()

    fun recentSearches(): List<String> =
        sp.getString("recent", "").orEmpty().split("\n").filter { it.isNotBlank() }

    fun addRecent(q: String) {
        val list = (listOf(q.trim()) + recentSearches().filter { !it.equals(q.trim(), true) }).take(8)
        sp.edit().putString("recent", list.joinToString("\n")).apply()
    }

    fun clearRecent() = sp.edit().remove("recent").apply()

    fun savePosition(url: String, ms: Long) = sp.edit().putLong("pos_$url", ms).apply()
    fun position(url: String): Long = sp.getLong("pos_$url", 0L)

    // ---------------- Historie („Pokračovat ve sledování“) ----------------

    fun history(): List<Video> =
        JSONArray(sp.getString("history", "[]")).let { a ->
            List(a.length()) { a.getJSONObject(it).toVideo() }
        }

    fun addHistory(v: Video) {
        val list = listOf(v) + history().filter { it.url != v.url }
        sp.edit().putString("history", JSONArray(list.take(30).map { it.toJson() }).toString()).apply()
    }

    fun removeHistory(url: String) {
        sp.edit().putString("history", JSONArray(history().filter { it.url != url }.map { it.toJson() }).toString()).apply()
    }
}

fun Video.toJson(): JSONObject = JSONObject()
    .put("title", title).put("url", url)
    .put("thumb", thumb ?: "").put("duration", duration ?: "").put("size", size ?: "")
    .put("source", source.name).put("kind", kind.name)
    .put("year", year ?: "").put("badge", badge ?: "")

fun JSONObject.toVideo(): Video = Video(
    title = getString("title"),
    url = getString("url"),
    thumb = optString("thumb").ifBlank { null },
    duration = optString("duration").ifBlank { null },
    size = optString("size").ifBlank { null },
    source = runCatching { Source.valueOf(optString("source")) }.getOrDefault(Source.PREHRAJ),
    kind = runCatching { Kind.valueOf(optString("kind")) }.getOrDefault(Kind.FILE),
    year = optString("year").ifBlank { null },
    badge = optString("badge").ifBlank { null },
)
