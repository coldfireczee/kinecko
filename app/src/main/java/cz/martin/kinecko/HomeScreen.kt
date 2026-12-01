package cz.martin.kinecko

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    repo: Repo,
    wide: Boolean,
    onOpen: (Video) -> Unit,
    onPlayBombuj: (Video) -> Unit,
    onBrowse: (Kind) -> Unit,
    onSearch: () -> Unit,
) {
    val vm: HomeViewModel = viewModel()
    LaunchedEffect(Unit) { vm.load(repo) }
    val history = remember { repo.prefs.history() }
    val posterW = if (wide) 150.dp else 112.dp
    val wideW = if (wide) 260.dp else 200.dp

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (!wide) item {
            // falešné vyhledávací pole → přepne na záložku Hledat
            Row(
                Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 12.dp)
                    .focusCard(RoundedCornerShape(14.dp), 1.02f, onSearch)
                    .background(CardBg).padding(14.dp, 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, null, tint = TextDim, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Hledej filmy, seriály, herce…", color = TextDim, fontSize = 14.sp)
            }
        }

        item {
            when {
                vm.movies.isNotEmpty() -> Hero(vm.movies.take(6), wide, onOpen, onPlayBombuj)
                vm.loading -> Box(Modifier.fillMaxWidth().height(if (wide) 340.dp else 220.dp), Alignment.Center) {
                    CircularProgressIndicator()
                }
                vm.error != null -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CenterMessage("Bombuj teď nejde načíst", vm.error!!)
                    TextButton(onClick = { vm.load(repo, force = true) }) {
                        Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Zkusit znovu")
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            item { SectionHeader("Pokračovat ve sledování", Modifier.padding(top = 12.dp)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(history, key = { "h" + it.url }) { v ->
                        WideCard(
                            v, Modifier.width(wideW), showPlay = true,
                            subtitle = listOfNotNull(v.source.label, v.year).joinToString(" · "),
                        ) { onOpen(v) }
                    }
                }
            }
        }

        if (vm.movies.isNotEmpty()) {
            item { SectionHeader("Nejnovější filmy", Modifier.padding(top = 12.dp)) { onBrowse(Kind.FILM) } }
            item { PosterRow(vm.movies, posterW, onOpen) }
        }
        if (vm.series.isNotEmpty()) {
            item { SectionHeader("Nejnovější seriály", Modifier.padding(top = 12.dp)) { onBrowse(Kind.SERIAL) } }
            item { PosterRow(vm.series, posterW, onOpen) }
        }
    }
}

@Composable
private fun PosterRow(items: List<Video>, width: androidx.compose.ui.unit.Dp, onOpen: (Video) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(items, key = { it.url }) { v -> PosterCard(v, Modifier.width(width)) { onOpen(v) } }
    }
}

@Composable
private fun Hero(items: List<Video>, wide: Boolean, onOpen: (Video) -> Unit, onPlay: (Video) -> Unit) {
    val pager = rememberPagerState { items.size }
    // automatické listování
    LaunchedEffect(pager) {
        while (true) {
            delay(7000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % items.size)
        }
    }
    val height = if (wide) 340.dp else 230.dp

    Column {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
        ) { i ->
            val v = items[i]
            val (lang, pct) = splitBadge(v.badge)
            Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(18.dp)).background(CardBg)) {
                AsyncImage(
                    v.thumb, null, contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(0f to Color(0xF20E0F13), 0.55f to Color(0x990E0F13), 1f to Color.Transparent),
                    ),
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0xCC0E0F13))))
                // plakát vpravo, ať je vidět celý
                if (wide) AsyncImage(
                    v.thumb, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(24.dp).fillMaxHeight()
                        .width(height * 0.55f).clip(RoundedCornerShape(12.dp)),
                )
                Column(
                    Modifier.align(Alignment.BottomStart).padding(if (wide) 32.dp else 18.dp).fillMaxWidth(if (wide) 0.55f else 0.85f),
                ) {
                    Pill("NOVINKA", bg = Accent)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        v.title, fontSize = if (wide) 36.sp else 26.sp, fontWeight = FontWeight.Black,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = if (wide) 40.sp else 29.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        v.year?.let { Text(it, color = TextDim, fontSize = 13.sp) }
                        Text("Film", color = TextDim, fontSize = 13.sp)
                        lang?.let { Pill(it) }
                        pct?.let { Pill(it, bg = Color(0x33FF6B3D), fg = Accent) }
                        SourceTag(v.source)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroButton("Přehrát", Icons.Default.PlayArrow, primary = true) { onPlay(v) }
                        HeroButton("Více info", Icons.Default.Info, primary = false) { onOpen(v) }
                    }
                }
            }
        }
        // tečky
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(items.size) { i ->
                val active = i == pager.currentPage
                Box(
                    Modifier.padding(horizontal = 3.dp).height(6.dp).width(if (active) 18.dp else 6.dp)
                        .clip(CircleShape).background(if (active) Accent else Color(0x55FFFFFF)),
                )
            }
        }
    }
}

@Composable
fun HeroButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    primary: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.focusCard(RoundedCornerShape(12.dp), 1.05f, onClick)
            .background(if (primary) Accent else Color(0x33FFFFFF))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}
