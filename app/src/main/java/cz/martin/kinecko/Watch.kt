package cz.martin.kinecko

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.concurrent.TimeUnit

const val OPEN_WATCH = "kinecko://watch"

data class Found(val term: String, val video: Video, val ts: Long, val isNew: Boolean)

/** Úložiště Hlídáčka: hlídané názvy, už viděná videa a nalezené novinky. */
class WatchStore(context: Context) {
    private val sp = context.getSharedPreferences("hlidacek", Context.MODE_PRIVATE)

    fun terms(): List<String> =
        JSONArray(sp.getString("terms", "[]")).let { a -> List(a.length()) { a.getString(it) } }

    fun addTerm(q: String) {
        val t = q.trim()
        if (t.isEmpty() || terms().any { it.equals(t, true) }) return
        sp.edit().putString("terms", JSONArray(terms() + t).toString()).apply()
    }

    fun removeTerm(q: String) {
        sp.edit()
            .putString("terms", JSONArray(terms().filter { it != q }).toString())
            .remove("seen_$q")
            .putString("found", JSONArray(foundJson().filter { it.getString("term") != q }).toString())
            .apply()
    }

    /** null = ještě nikdy nekontrolováno (první kontrola jen zapíše, co už existuje) */
    fun seen(q: String): Set<String>? =
        sp.getString("seen_$q", null)?.let { s -> JSONArray(s).let { a -> List(a.length()) { a.getString(it) }.toSet() } }

    fun setSeen(q: String, urls: Collection<String>) =
        sp.edit().putString("seen_$q", JSONArray(urls.toList().takeLast(600)).toString()).apply()

    var lastCheck: Long
        get() = sp.getLong("last_check", 0)
        set(v) = sp.edit().putLong("last_check", v).apply()

    private fun foundJson(): List<JSONObject> =
        JSONArray(sp.getString("found", "[]")).let { a -> List(a.length()) { a.getJSONObject(it) } }

    fun found(): List<Found> = foundJson().map {
        Found(
            term = it.getString("term"),
            video = Video(
                title = it.getString("title"),
                url = it.getString("url"),
                thumb = it.optString("thumb").ifBlank { null },
                duration = it.optString("duration").ifBlank { null },
                size = it.optString("size").ifBlank { null },
            ),
            ts = it.getLong("ts"),
            isNew = it.optBoolean("new", true),
        )
    }

    fun addFound(term: String, videos: List<Video>) {
        val now = System.currentTimeMillis()
        val fresh = videos.map { v ->
            JSONObject()
                .put("term", term).put("title", v.title).put("url", v.url)
                .put("thumb", v.thumb ?: "").put("duration", v.duration ?: "").put("size", v.size ?: "")
                .put("ts", now).put("new", true)
        }
        val all = (fresh + foundJson()).take(150)
        sp.edit().putString("found", JSONArray(all).toString()).apply()
    }

    fun markAllRead() {
        val all = foundJson().onEach { it.put("new", false) }
        sp.edit().putString("found", JSONArray(all).toString()).apply()
    }
}

object Hlidacek {

    private const val CHANNEL = "hlidacek"
    private const val WORK = "hlidacek_periodic"

    /** Naplánuje kontrolu zhruba každé 3 hodiny (jen když je internet). */
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<WatchWorker>(3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancel(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(WORK)

    private fun norm(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase()
            .replace(Regex("[._\\-\\[\\]()]+"), " ")

    /** Odpovídá název videa hledanému výrazu? (všechna slova musí být v názvu) */
    fun matches(term: String, title: String): Boolean {
        val t = norm(title)
        return norm(term).split(" ").filter { it.isNotBlank() }.all { t.contains(it) }
    }

    /**
     * Projde všechny hlídané názvy. Vrátí počet nových videí.
     * notify=true → pošle notifikaci (při kontrole na pozadí).
     */
    suspend fun check(ctx: Context, notify: Boolean): Int {
        val store = WatchStore(ctx)
        val client = PrehrajClient(ctx)
        var total = 0
        val newByTerm = mutableListOf<Pair<String, List<Video>>>()

        for (term in store.terms()) {
            val results = runCatching {
                (client.search(term, 1) + client.search(term, 2)).distinctBy { it.url }
            }.getOrNull() ?: continue
            val relevant = results.filter { matches(term, it.title) }
            val seen = store.seen(term)
            if (seen == null) {
                // první kontrola: jen si zapamatuj, co už tam je
                store.setSeen(term, relevant.map { it.url })
                continue
            }
            val fresh = relevant.filter { it.url !in seen }
            if (fresh.isNotEmpty()) {
                store.addFound(term, fresh)
                newByTerm += term to fresh
                total += fresh.size
            }
            store.setSeen(term, seen + relevant.map { it.url })
        }
        store.lastCheck = System.currentTimeMillis()
        if (notify) newByTerm.forEach { (term, vids) -> notifyNew(ctx, term, vids) }
        return total
    }

    private fun notifyNew(ctx: Context, term: String, vids: List<Video>) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Hlídáček", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Nově přidaná videa k hlídaným názvům" },
            )
        }

        val single = vids.singleOrNull()
        val open = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_URL, single?.url ?: OPEN_WATCH)
            .putExtra(EXTRA_TITLE, single?.title ?: "")
        val pi = PendingIntent.getActivity(
            ctx, term.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = single?.title ?: vids.take(5).joinToString("\n") { "• ${it.title}" }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(
                if (single != null) "Nové: $term" else "Nové: $term (${vids.size}×)",
            )
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(term.hashCode(), n)
        } catch (_: SecurityException) {
        }
    }
}

class WatchWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result =
        runCatching { Hlidacek.check(applicationContext, notify = true) }
            .fold({ Result.success() }, { Result.retry() })
}
