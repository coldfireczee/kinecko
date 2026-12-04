package cz.martin.kinecko

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.martin.kinecko.web.WebSearcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Všechny zdroje pohromadě. */
class Repo(
    val prehraj: PrehrajClient,
    val bombuj: BombujClient,
    val prefs: Prefs,
    private val searcherProvider: () -> WebSearcher,
) {
    fun searcher(): WebSearcher = searcherProvider()

    /**
     * Hledání na bombuji přes jeho vlastní vyhledávací pole (skryté WebView).
     * Nejdřív filmy na www, pak seriály na serialy.bombuj.si. Volat z hlavního vlákna.
     */
    suspend fun searchBombuj(query: String): List<Video> {
        val searcher = searcherProvider()
        val out = LinkedHashMap<String, Video>()
        var lastError: Exception? = null
        for (kind in listOf(Kind.FILM, Kind.SERIAL)) {
            val page = bombuj.searchPage(kind)
            try {
                val html = searcher.search(page, query)
                bombuj.parseSearchHtml(html, page).forEach { out.putIfAbsent(it.url, it) }
            } catch (e: TimeoutCancellationException) {
                lastError = Exception("Bombuj neodpověděl včas")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Repo", "Hledání na bombuji ($page) selhalo", e)
                lastError = e
            }
        }
        if (out.isEmpty() && lastError != null) throw lastError
        return out.values.toList()
    }
}

/** Epizody seriálu – stránka je dotahuje JavaScriptem, proto přes skryté WebView. */
suspend fun Repo.loadEpisodes(seriesUrl: String): List<Episode> {
    val links = searcher().collectLinks(seriesUrl.substringBefore('#'), BombujClient.EPISODE_JS_PATTERN)
    return bombuj.parseEpisodes(links, seriesUrl)
}

// ============================ DOMŮ ============================

class HomeViewModel : ViewModel() {
    val movies = mutableStateListOf<Video>()
    val series = mutableStateListOf<Video>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private var loaded = false

    fun load(repo: Repo, force: Boolean = false) {
        if ((loaded && !force) || loading) return
        loading = true; error = null
        viewModelScope.launch {
            try {
                coroutineScope {
                    val m = async { repo.bombuj.movies(1) }
                    val s = async { repo.bombuj.series(1) }
                    val mm = m.await(); val ss = s.await()
                    movies.clear(); movies.addAll(mm)
                    series.clear(); series.addAll(ss)
                }
                loaded = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Nepodařilo se načíst bombuj"
            } finally {
                loading = false
            }
        }
    }
}

// ============================ PROCHÁZENÍ ============================

class BrowseViewModel : ViewModel() {
    val items = mutableStateListOf<Video>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private var page = 0
    private var end = false
    private var kind: Kind? = null

    fun start(repo: Repo, k: Kind) {
        if (kind == k) return
        kind = k; items.clear(); page = 0; end = false; error = null
        loadMore(repo)
    }

    fun loadMore(repo: Repo) {
        val k = kind ?: return
        if (loading || end) return
        loading = true
        viewModelScope.launch {
            try {
                val next = page + 1
                val new = if (k == Kind.SERIAL) repo.bombuj.series(next) else repo.bombuj.movies(next)
                val fresh = new.filter { n -> items.none { it.url == n.url } }
                if (fresh.isEmpty()) end = true
                items.addAll(fresh); page = next
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (items.isEmpty()) error = e.message
                end = true
            } finally {
                loading = false
            }
        }
    }
}

// ============================ HLEDÁNÍ ============================

class SearchViewModel : ViewModel() {
    var query by mutableStateOf("")
    var searched by mutableStateOf(false)

    val bombuj = mutableStateListOf<Video>()
    var bombujLoading by mutableStateOf(false)
    var bombujError by mutableStateOf<String?>(null)

    val prehraj = mutableStateListOf<Video>()
    var prehrajLoading by mutableStateOf(false)
    var prehrajError by mutableStateOf<String?>(null)
    private var prehrajPage = 1
    private var prehrajEnd = false

    private var jobs = listOf<Job>()

    fun search(repo: Repo, q: String = query) {
        val text = q.trim()
        if (text.isEmpty()) return
        query = text
        repo.prefs.addRecent(text)
        jobs.forEach { it.cancel() }
        searched = true
        bombuj.clear(); prehraj.clear()
        bombujError = null; prehrajError = null
        prehrajPage = 1; prehrajEnd = false

        val b = viewModelScope.launch {
            bombujLoading = true
            try {
                bombuj.addAll(repo.searchBombuj(text))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                bombujError = e.message ?: "Hledání na bombuji selhalo"
            } finally {
                bombujLoading = false
            }
        }
        val p = loadPrehraj(repo, text)
        jobs = listOf(b, p)
    }

    fun loadMorePrehraj(repo: Repo) {
        if (prehrajLoading || prehrajEnd || prehraj.isEmpty()) return
        prehrajPage++
        jobs = jobs + loadPrehraj(repo, query)
    }

    private fun loadPrehraj(repo: Repo, q: String) = viewModelScope.launch {
        prehrajLoading = true
        try {
            val new = repo.prehraj.search(q, prehrajPage).map { it.copy(source = Source.PREHRAJ) }
            val fresh = new.filter { n -> prehraj.none { it.url == n.url } }
            if (fresh.isEmpty()) prehrajEnd = true
            prehraj.addAll(fresh)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (prehraj.isEmpty()) prehrajError = e.message ?: "Hledání na prehraj.to selhalo"
            prehrajEnd = true
        } finally {
            prehrajLoading = false
        }
    }
}

// ============================ DETAIL ============================

class DetailViewModel : ViewModel() {
    var detail by mutableStateOf<BombujDetail?>(null)
    var detailError by mutableStateOf<String?>(null)

    /** Stejný titul (u seriálu konkrétní epizoda) na prehraj.to – alternativní zdroj. */
    val alternatives = mutableStateListOf<Video>()
    var altLoading by mutableStateOf(false)
    var altSearched by mutableStateOf(false)
    var altQuery by mutableStateOf("")

    // seriály
    val episodes = mutableStateListOf<Episode>()
    var episodesLoading by mutableStateOf(false)
    var episodesTried by mutableStateOf(false)
    var season by mutableStateOf(1)

    private var url: String? = null
    private var altJob: Job? = null

    fun load(repo: Repo, video: Video) {
        if (url == video.url) return
        url = video.url
        viewModelScope.launch {
            try {
                detail = repo.bombuj.detail(video.url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                detailError = e.message
            }
        }
        if (video.kind == Kind.SERIAL) {
            loadEpisodes(repo, video)
            // u seriálu zatím hledáme celý název, konkrétní díl až po výběru epizody
            searchAlternatives(repo, video.title)
        } else {
            searchAlternatives(repo, listOfNotNull(video.title, video.year).joinToString(" "), fallback = video.title)
        }
    }

    private fun loadEpisodes(repo: Repo, video: Video) {
        episodesLoading = true
        viewModelScope.launch {
            try {
                val eps = repo.loadEpisodes(video.url)
                episodes.clear(); episodes.addAll(eps)
                eps.firstOrNull()?.let { season = it.season }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            } catch (e: Exception) {
                Log.w("DetailVM", "Epizody se nepodařilo načíst", e)
            } finally {
                episodesLoading = false; episodesTried = true
            }
        }
    }

    /** Hledání na prehraj.to; [fallback] se zkusí, když první dotaz nic nenajde. */
    fun searchAlternatives(repo: Repo, query: String, fallback: String? = null) {
        altJob?.cancel()
        altQuery = query
        altLoading = true
        alternatives.clear()
        altJob = viewModelScope.launch {
            try {
                var res = repo.prehraj.search(query)
                if (res.isEmpty() && fallback != null && fallback != query) res = repo.prehraj.search(fallback)
                alternatives.clear()
                alternatives.addAll(res.take(30))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                altLoading = false; altSearched = true
            }
        }
    }
}
