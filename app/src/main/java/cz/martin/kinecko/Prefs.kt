package cz.martin.kinecko

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("kinecko", Context.MODE_PRIVATE)

    var loggedIn: Boolean
        get() = sp.getBoolean("logged_in", false)
        set(v) = sp.edit().putBoolean("logged_in", v).apply()

    fun recentSearches(): List<String> =
        sp.getString("recent", "").orEmpty().split("\n").filter { it.isNotBlank() }

    fun addRecent(q: String) {
        val list = (listOf(q.trim()) + recentSearches().filter { !it.equals(q.trim(), true) }).take(8)
        sp.edit().putString("recent", list.joinToString("\n")).apply()
    }

    fun savePosition(url: String, ms: Long) = sp.edit().putLong("pos_$url", ms).apply()
    fun position(url: String): Long = sp.getLong("pos_$url", 0L)
}
