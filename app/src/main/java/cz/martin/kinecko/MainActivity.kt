package cz.martin.kinecko

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

val Accent = Color(0xFFFF6B3D)
val Bg = Color(0xFF0E0F13)
val Surface = Color(0xFF181A20)
val SurfaceHi = Color(0xFF22252D)
val TextDim = Color(0xFF9AA0AC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        val client = PrehrajClient(this)
        setContent { KineckoTheme { App(prefs, client) } }
    }
}

@Composable
fun KineckoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            background = Bg,
            surface = Surface,
            surfaceVariant = SurfaceHi,
            onSurface = Color.White,
            onSurfaceVariant = TextDim,
        ),
        content = content,
    )
}

@Composable
fun App(prefs: Prefs, client: PrehrajClient) {
    val nav = rememberNavController()
    val start = if (prefs.loggedIn) "search" else "login"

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
                onOpen = { v ->
                    nav.navigate("player?url=${Uri.encode(v.url)}&title=${Uri.encode(v.title)}")
                },
                onRelogin = {
                    prefs.loggedIn = false
                    nav.navigate("login") { popUpTo("search") { inclusive = true } }
                },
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
