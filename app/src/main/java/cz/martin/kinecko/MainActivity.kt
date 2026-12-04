package cz.martin.kinecko

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import cz.martin.kinecko.web.WebSearcher
import org.json.JSONObject

val Accent = Color(0xFFFF6B1A)
val Bg = Color(0xFF0B0C10)
val CardBg = Color(0xFF16181F)
val SurfaceHi = Color(0xFF22252D)
val TextDim = Color(0xFF9AA0AC)

const val EXTRA_URL = "open_url"
const val EXTRA_TITLE = "open_title"

class MainActivity : ComponentActivity() {
    // video, které se má otevřít z notifikace Hlídáčka
    private var pendingOpen by mutableStateOf<Pair<String, String>?>(null)
    private var webSearcher: WebSearcher? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        val repo = Repo(
            prehraj = PrehrajClient(this),
            bombuj = BombujClient(this),
            prefs = prefs,
            searcherProvider = { webSearcher ?: WebSearcher(this).also { webSearcher = it } },
        )
        handleIntent(intent)
        if (WatchStore(this).terms().isNotEmpty()) Hlidacek.schedule(this)
        setContent {
            KineckoTheme {
                App(repo, pendingOpen) { pendingOpen = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onDestroy() {
        webSearcher?.destroy()
        webSearcher = null
        super.onDestroy()
    }

    private fun handleIntent(i: Intent?) {
        val url = i?.getStringExtra(EXTRA_URL) ?: return
        pendingOpen = url to (i.getStringExtra(EXTRA_TITLE) ?: "")
    }
}

@Composable
fun KineckoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            background = Bg,
            onBackground = Color.White,
            surface = CardBg,
            surfaceVariant = SurfaceHi,
            onSurface = Color.White,
            onSurfaceVariant = TextDim,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Bg, contentColor = Color.White) {
            content()
        }
    }
}

// ---------------------------- trasy ----------------------------

fun playerRoute(url: String, title: String) =
    "player?url=${Uri.encode(url)}&title=${Uri.encode(title)}"

private fun bombujPlayerRoute(v: Video) =
    "bplayer?url=${Uri.encode(v.url)}&title=${Uri.encode(v.title)}&kind=${v.kind.name}"

private fun detailRoute(v: Video) = "detail?v=${Uri.encode(v.toJson().toString())}"

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Domů", Icons.Default.Home),
    SEARCH("Hledat", Icons.Default.Search),
    MINE("Moje", Icons.Default.Person),
}

@Composable
fun App(repo: Repo, pendingOpen: Pair<String, String>?, onPendingHandled: () -> Unit) {
    val nav = rememberNavController()
    val prefs = repo.prefs

    // Prehraj.to bez přihlášení nic nepustí → nejdřív přihlášení, pak rovnou přehrávač
    val playPrehraj: (String, String) -> Unit = { url, title ->
        val route = playerRoute(url, title)
        if (prefs.loggedIn) nav.navigate(route)
        else nav.navigate("login/${Source.PREHRAJ.name}?next=${Uri.encode(route)}")
    }

    LaunchedEffect(pendingOpen) {
        val p = pendingOpen ?: return@LaunchedEffect
        if (p.first == OPEN_WATCH) nav.navigate("watch")
        else playPrehraj(p.first, p.second)
        onPendingHandled()
    }

    // Kliknutí na položku: bombuj → detail (výběr zdroje), prehraj.to → rovnou přehrávač
    val open: (Video) -> Unit = { v ->
        if (v.source == Source.BOMBUJ) nav.navigate(detailRoute(v))
        else {
            prefs.addHistory(v) // celá položka i s náhledem
            playPrehraj(v.url, v.title)
        }
    }
    val playBombuj: (Video) -> Unit = { v ->
        prefs.addHistory(v)
        nav.navigate(bombujPlayerRoute(v))
    }

    NavHost(nav, startDestination = "main") {
        composable("main") {
            MainShell(repo, nav, open, playBombuj)
        }
        composable("browse/{kind}") { e ->
            val kind = runCatching { Kind.valueOf(e.arguments?.getString("kind").orEmpty()) }.getOrDefault(Kind.FILM)
            BrowseScreen(repo, kind, onOpen = open, onBack = { nav.popBackStack() })
        }
        composable(
            "detail?v={v}",
            arguments = listOf(navArgument("v") { type = NavType.StringType }),
        ) { e ->
            val v = JSONObject(e.arguments?.getString("v").orEmpty()).toVideo()
            DetailScreen(
                repo, v, wide = rememberWideLayout(),
                onPlayBombuj = playBombuj,
                onPlayPrehraj = open,
                onBack = { nav.popBackStack() },
            )
        }
        composable(
            "bplayer?url={url}&title={title}&kind={kind}",
            arguments = listOf(
                navArgument("url") { type = NavType.StringType },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
                navArgument("kind") { type = NavType.StringType; defaultValue = Kind.FILM.name },
            ),
        ) { e ->
            val url = e.arguments?.getString("url").orEmpty()
            val title = e.arguments?.getString("title").orEmpty()
            val kind = runCatching { Kind.valueOf(e.arguments?.getString("kind").orEmpty()) }.getOrDefault(Kind.FILM)
            LaunchedEffect(url) {
                // do historie (s obálkou, pokud ji známe z předchozích seznamů)
                val known = prefs.history().firstOrNull { it.url == url }
                prefs.addHistory(known ?: Video(title, url, null, null, null, Source.BOMBUJ, kind))
            }
            BombujPlayerScreen(url, title, kind, onBack = { nav.popBackStack() })
        }
        composable(
            "player?url={url}&title={title}",
            arguments = listOf(
                navArgument("url") { type = NavType.StringType },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { e ->
            val url = e.arguments?.getString("url").orEmpty()
            val title = e.arguments?.getString("title").orEmpty()
            LaunchedEffect(url) {
                val known = prefs.history().firstOrNull { it.url == url }
                prefs.addHistory(known ?: Video(title, url, null, null, null, Source.PREHRAJ))
            }
            PlayerScreen(
                pageUrl = url,
                title = title,
                userAgent = repo.prehraj.userAgent,
                prefs = prefs,
                onBack = { nav.popBackStack() },
            )
        }
        composable(
            "login/{site}?next={next}",
            arguments = listOf(
                navArgument("site") { type = NavType.StringType },
                navArgument("next") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { e ->
            val src = runCatching { Source.valueOf(e.arguments?.getString("site").orEmpty()) }.getOrDefault(Source.PREHRAJ)
            val next = e.arguments?.getString("next").orEmpty()
            LoginScreen(
                source = src,
                reason = if (next.isNotEmpty()) "Prehraj.to pouští videa jen přihlášeným. Přihlas se a hned to spustím." else null,
                onBack = { nav.popBackStack() },
            ) {
                if (src == Source.BOMBUJ) prefs.bombujLoggedIn = true else prefs.loggedIn = true
                nav.popBackStack()
                if (next.isNotEmpty()) nav.navigate(next)
            }
        }
        composable("watch") {
            WatchScreen(
                onOpen = { v -> playPrehraj(v.url, v.title) },
                onBack = { nav.popBackStack() },
            )
        }
    }
}

/** Hlavní obrazovka se záložkami: telefon = spodní lišta, TV/tablet = horní lišta. */
@Composable
private fun MainShell(
    repo: Repo,
    nav: NavHostController,
    open: (Video) -> Unit,
    playBombuj: (Video) -> Unit,
) {
    val wide = rememberWideLayout()
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }

    val content: @Composable (Modifier) -> Unit = { mod ->
        Box(mod) {
            when (tab) {
                Tab.HOME -> HomeScreen(
                    repo, wide,
                    onOpen = open,
                    onPlayBombuj = playBombuj,
                    onBrowse = { k -> nav.navigate("browse/${k.name}") },
                    onSearch = { tab = Tab.SEARCH },
                )
                Tab.SEARCH -> SearchScreen(repo, onOpen = open)
                Tab.MINE -> LibraryScreen(
                    repo,
                    onOpen = open,
                    onWatch = { nav.navigate("watch") },
                    onLogin = { s -> nav.navigate("login/${s.name}") },
                )
            }
        }
    }

    if (wide) {
        Column(Modifier.fillMaxSize().background(Bg)) {
            TopNav(tab, onTab = { tab = it }, onWatch = { nav.navigate("watch") })
            content(Modifier.weight(1f).fillMaxWidth())
        }
    } else {
        Column(Modifier.fillMaxSize().background(Bg)) {
            PhoneHeader(
                title = if (tab == Tab.HOME) null else tab.label,
                onWatch = { nav.navigate("watch") },
                onProfile = { tab = Tab.MINE },
            )
            content(Modifier.weight(1f).fillMaxWidth())
            NavigationBar(containerColor = CardBg, tonalElevation = 0.dp) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Accent,
                            selectedTextColor = Accent,
                            indicatorColor = Color(0x22FF6B1A),
                            unselectedIconColor = TextDim,
                            unselectedTextColor = TextDim,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneHeader(title: String?, onWatch: () -> Unit, onProfile: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (title == null) KineckoLogo(28.dp)
        else Text(title, fontSize = 24.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onWatch) { Icon(Icons.Default.Notifications, "Hlídáček") }
        IconButton(onClick = onProfile) { Icon(Icons.Default.Person, "Moje") }
    }
}

@Composable
private fun TopNav(tab: Tab, onTab: (Tab) -> Unit, onWatch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 28.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KineckoLogo(34.dp)
        Spacer(Modifier.width(36.dp))
        Tab.entries.forEach { t ->
            val selected = t == tab
            Row(
                Modifier.padding(end = 10.dp)
                    .focusCard(RoundedCornerShape(12.dp), 1.06f) { onTab(t) }
                    .background(if (selected) Accent else Color.Transparent)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(t.icon, null, tint = if (selected) Color.White else TextDim, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    t.label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                    color = if (selected) Color.White else TextDim,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onWatch) { Icon(Icons.Default.Notifications, "Hlídáček") }
        Spacer(Modifier.height(1.dp))
    }
}
