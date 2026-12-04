package cz.martin.kinecko

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LibraryScreen(
    repo: Repo,
    onOpen: (Video) -> Unit,
    onWatch: () -> Unit,
    onLogin: (Source) -> Unit,
) {
    var history by remember { mutableStateOf(repo.prefs.history()) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(170.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MenuRow(Icons.Default.Notifications, "Hlídáček", "Dám vědět, až někdo nahraje, co hledáš (prehraj.to)", onWatch)
                AccountRow(Source.BOMBUJ, repo.prefs.bombujLoggedIn) { onLogin(Source.BOMBUJ) }
                AccountRow(Source.PREHRAJ, repo.prefs.loggedIn) { onLogin(Source.PREHRAJ) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Naposledy puštěno", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (history.isNotEmpty()) TextButton(onClick = {
                    history.forEach { repo.prefs.removeHistory(it.url) }
                    history = emptyList()
                }) { Text("Vymazat", color = TextDim) }
            }
        }
        if (history.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Zatím nic. Až si něco pustíš, najdeš to tady.", color = TextDim, fontSize = 13.sp)
        }
        items(history, key = { it.url }) { v ->
            WideCard(v, showPlay = true, subtitle = listOfNotNull(v.source.label, v.year).joinToString(" · ")) { onOpen(v) }
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().focusCard(RoundedCornerShape(14.dp), 1.02f, onClick).background(CardBg).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0x33FF6B3D)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = TextDim, fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextDim)
    }
}

@Composable
private fun AccountRow(source: Source, loggedIn: Boolean, onClick: () -> Unit) {
    val why = when (source) {
        Source.BOMBUJ -> "VIP účet, oblíbené"
        Source.PREHRAJ -> "rychlejší stahování a přehrávání"
    }
    Row(
        Modifier.fillMaxWidth().focusCard(RoundedCornerShape(14.dp), 1.02f, onClick).background(CardBg).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(source.color().copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Icon(if (loggedIn) Icons.Default.Check else Icons.Default.Person, null, tint = source.color())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(source.label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                if (loggedIn) "Přihlášeno · klepni pro nové přihlášení" else "Nepřihlášeno · $why",
                color = TextDim, fontSize = 12.sp,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextDim)
    }
}

/** Jednoduchá horní lišta se šipkou zpět. */
@Composable
fun ScreenTitleBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět") }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Black)
    }
}
