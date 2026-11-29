package cz.martin.kinecko

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

val Accent = Color(0xFFFF6B3D)
val Bg = Color(0xFF0E0F13)
val CardBg = Color(0xFF181A20)
val SurfaceHi = Color(0xFF22252D)
val TextDim = Color(0xFF9AA0AC)

const val EXTRA_URL = "open_url"
const val EXTRA_TITLE = "open_title"

class MainActivity : ComponentActivity() {
    // video, které se má otevřít z notifikace Hlídáčka
    private var pendingOpen by mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        val client = PrehrajClient(this)
        handleIntent(intent)
        if (WatchStore(this).terms().isNotEmpty()) Hlidacek.schedule(this)
        setContent {
            KineckoTheme {
                App(prefs, client, pendingOpen) { pendingOpen = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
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
        // Surface nastaví světlou barvu textu pro celou appku
        Surface(modifier = Modifier.fillMaxSize(), color = Bg, contentColor = Color.White) {
            content()
        }
    }
}

fun playerRoute(url: String, title: String) =
    "player?url=${Uri.encode(url)}&title=${Uri.encode(title)}"

@Composable
fun App(
    prefs: Prefs,
    client: PrehrajClient,
    pendingOpen: Pair<String, String>?,
    onPendingHandled: () -> Unit,
) {
    val nav = rememberNavController()
    val start = if (prefs.loggedIn) "search" else "login"

    LaunchedEffect(pendingOpen) {
        val p = pendingOpen ?: return@LaunchedEffect
        if (prefs.loggedIn) {
            if (p.first == OPEN_WATCH) nav.navigate("watch")
            else nav.navigate(playerRoute(p.first, p.second))
        }
        onPendingHandled()
    }

    NavHost(nav, startDestination = start) {
        composable("login") {
            LoginScreen(onDone = {
                prefs.loggedIn = true
                nav.navigate("search") { popUpTo("login") { inclusive = true } }
            })
        }
        composable("search") {
            SearchScreen(
                client = client,
                prefs = prefs,
                onOpen = { v -> nav.navigate(playerRoute(v.url, v.title)) },
                onWatch = { nav.navigate("watch") },
                onRelogin = {
                    prefs.loggedIn = false
                    nav.navigate("login") { popUpTo("search") { inclusive = true } }
                },
            )
        }
        composable("watch") {
            WatchScreen(
                onOpen = { v -> nav.navigate(playerRoute(v.url, v.title)) },
                onBack = { nav.popBackStack() },
            )
        }
        composable(
            "player?url={url}&title={title}",
            arguments = listOf(
                navArgument("url") { type = NavType.StringType },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            PlayerScreen(
                pageUrl = entry.arguments?.getString("url").orEmpty(),
                title = entry.arguments?.getString("title").orEmpty(),
                userAgent = client.userAgent,
                prefs = prefs,
                onBack = { nav.popBackStack() },
            )
        }
    }
}
