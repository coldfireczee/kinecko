package cz.martin.kinecko

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import coil.compose.rememberAsyncImagePainter

/**
 * Detail titulu z bombuje s výběrem, odkud pustit:
 *  - film: přímo z bombuje, nebo soubor se stejným názvem z prehraj.to
 *  - seriál: série → epizody; po klepnutí na díl nabídka Bombuj / prehraj.to (hledá „Název S05E07“)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    repo: Repo,
    video: Video,
    wide: Boolean,
    onPlayBombuj: (Video) -> Unit,
    onPlayPrehraj: (Video) -> Unit,
    onBack: () -> Unit,
) {
    val vm: DetailViewModel = viewModel(key = video.url)
    LaunchedEffect(video.url) { vm.load(repo, video) }
    val d = vm.detail
    val isSerial = video.kind == Kind.SERIAL
    val title = d?.title ?: video.title
    var expanded by remember { mutableStateOf(false) }
    var sheetEpisode by remember { mutableStateOf<Episode?>(null) }

    fun pickEpisode(season: Int, number: Int, ep: Episode?) {
        val code = "S%02dE%02d".format(season, number)
        vm.searchAlternatives(repo, "$title $code", fallback = "${video.title} ${season}x" + "%02d".format(number))
        sheetEpisode = ep ?: Episode(season, number, "", null)
    }

    LazyColumn(Modifier.fillMaxSize().background(Bg), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { Header(video, d, wide, onBack) }

        // ---- akce + popis ----
        item {
            Column(Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!isSerial) HeroButton("Přehrát na Bombuji", Icons.Default.PlayArrow, primary = true) { onPlayBombuj(video) }
                    else HeroButton("Otevřít na Bombuji", Icons.AutoMirrored.Filled.List, primary = vm.episodes.isEmpty()) {
                        onPlayBombuj(video)
                    }
                }
                d?.description?.let { desc ->
                    Spacer(Modifier.height(14.dp))
                    Text(
                        desc, color = Color(0xFFCFD3DA), fontSize = 14.sp, lineHeight = 20.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.focusCard(RoundedCornerShape(8.dp), 1f) { expanded = !expanded },
                    )
                }
            }
        }

        // ---- seriál: epizody ----
        if (isSerial) {
            item { SectionHeader("Epizody", Modifier.padding(top = 10.dp)) }
            when {
                vm.episodesLoading -> item {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Načítám epizody z bombuje…", color = TextDim, fontSize = 13.sp)
                    }
                }
                vm.episodes.isNotEmpty() -> {
                    val seasons = vm.episodes.map { it.season }.distinct()
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(seasons) { s ->
                                val sel = s == vm.season
                                Text(
                                    "$s. série", fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                                    color = if (sel) Color.White else TextDim,
                                    modifier = Modifier.focusCard(RoundedCornerShape(10.dp), 1.05f) { vm.season = s }
                                        .background(if (sel) Accent else CardBg)
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    items(vm.episodes.filter { it.season == vm.season }, key = { it.url }) { ep ->
                        EpisodeRow(ep, video.thumb) { pickEpisode(ep.season, ep.number, ep) }
                    }
                }
                else -> item { ManualEpisodePicker { s, e -> pickEpisode(s, e, null) } }
            }
        }

        // ---- jiný zdroj ----
        item {
            Row(Modifier.padding(16.dp, 18.dp, 16.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (isSerial) "Na prehraj.to" else "Pustit z jiného zdroje", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                SourceTag(Source.PREHRAJ)
            }
            Text(
                if (vm.altQuery.isNotEmpty()) "Hledám „${vm.altQuery}“ · hraje v našem přehrávači, bez reklam"
                else "Soubory se stejným názvem – hrají v našem přehrávači, bez reklam a s pamětí pozice.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(16.dp, 2.dp, 16.dp, 8.dp),
            )
        }
        item { AlternativesRow(vm, wide, onPlayPrehraj) }
    }

    // ---- výběr zdroje pro epizodu ----
    sheetEpisode?.let { ep ->
        ModalBottomSheet(
            onDismissRequest = { sheetEpisode = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = CardBg,
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "$title · ${ep.code}", fontSize = 20.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Text("Odkud to pustíme?", color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(20.dp, 2.dp, 20.dp, 12.dp))

                if (ep.url.isNotEmpty()) SourceOption(
                    Source.BOMBUJ,
                    "Přehrát z bombuje",
                    listOfNotNull(ep.lang, "webový přehrávač, reklamy blokujeme").joinToString(" · "),
                ) {
                    sheetEpisode = null
                    onPlayBombuj(
                        Video(
                            title = "$title ${ep.code}", url = ep.url, thumb = video.thumb,
                            duration = null, size = null, source = Source.BOMBUJ, kind = Kind.FILM,
                            year = video.year, badge = ep.lang,
                        ),
                    )
                }

                Row(Modifier.padding(20.dp, 14.dp, 20.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    SourceTag(Source.PREHRAJ)
                    Spacer(Modifier.width(8.dp))
                    Text("Soubory na prehraj.to", fontWeight = FontWeight.Bold)
                }
                when {
                    vm.altLoading -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator() }
                    vm.alternatives.isEmpty() -> Text(
                        "Na prehraj.to jsem díl ${ep.code} nenašel.", color = TextDim, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    else -> vm.alternatives.take(15).forEach { v ->
                        FileRow(v) { sheetEpisode = null; onPlayPrehraj(v) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(video: Video, d: BombujDetail?, wide: Boolean, onBack: () -> Unit) {
    val (lang, pct) = splitBadge(video.badge)
    val fallback = rememberAsyncImagePainter(video.thumb)
    Box(Modifier.fillMaxWidth().height(if (wide) 360.dp else 280.dp)) {
        AsyncImage(
            d?.image ?: video.thumb, null, contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter, error = fallback, modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x990B0C10), 0.35f to Color(0x330B0C10), 1f to Bg)))
        IconButton(
            onClick = onBack,
            modifier = Modifier.statusBarsPadding().padding(8.dp).clip(CircleShape).background(Color(0x88000000)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět") }

        Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp), verticalAlignment = Alignment.Bottom) {
            AsyncImage(
                video.thumb, null, contentScale = ContentScale.Crop,
                modifier = Modifier.width(if (wide) 140.dp else 96.dp).aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(12.dp)).background(SurfaceHi),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    d?.title ?: video.title, fontSize = if (wide) 32.sp else 24.sp,
                    fontWeight = FontWeight.Black, lineHeight = if (wide) 36.sp else 28.sp,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(d?.year ?: video.year, if (video.kind == Kind.SERIAL) "Seriál" else "Film", d?.genres)
                        .joinToString(" · "),
                    color = TextDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    lang?.let { Pill(it) }
                    pct?.let { Pill(it, bg = Accent) }
                    SourceTag(video.source)
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(ep: Episode, thumb: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .focusCard(RoundedCornerShape(12.dp), 1.02f, onClick).background(CardBg).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(92.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(SurfaceHi)) {
            AsyncImage(thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = 0.55f)
            Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${ep.number}. epizoda", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(ep.code, color = TextDim, fontSize = 12.sp)
        }
        ep.lang?.let { Pill(it) }
    }
}

/** Když se epizody z bombuje nepodaří načíst: ruční výběr série a dílu pro prehraj.to. */
@Composable
private fun ManualEpisodePicker(onSearch: (Int, Int) -> Unit) {
    var s by remember { mutableIntStateOf(1) }
    var e by remember { mutableIntStateOf(1) }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            "Seznam epizod se nepodařilo načíst. Vyber díl ručně, nebo ho najdi na stránce bombuje.",
            color = TextDim, fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Stepper("Série", s) { s = it.coerceIn(1, 99) }
            Stepper("Díl", e) { e = it.coerceIn(1, 99) }
        }
        Spacer(Modifier.height(10.dp))
        HeroButton("Hledat S%02dE%02d".format(s, e), Icons.Default.Search, primary = true) { onSearch(s, e) }
    }
}

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(CardBg).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "−", fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.focusCard(CircleShape, 1.1f) { onChange(value - 1) }.padding(horizontal = 12.dp, vertical = 2.dp),
        )
        Text("$label $value", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Icon(
            Icons.Default.Add, "Další",
            modifier = Modifier.focusCard(CircleShape, 1.1f) { onChange(value + 1) }.padding(8.dp).size(18.dp),
        )
    }
}

@Composable
private fun AlternativesRow(vm: DetailViewModel, wide: Boolean, onPlay: (Video) -> Unit) {
    when {
        vm.altLoading -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator() }
        vm.alternatives.isEmpty() && vm.altSearched -> Text(
            "Na prehraj.to jsem to nenašel.", color = TextDim, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        else -> LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(vm.alternatives, key = { it.url }) { v ->
                WideCard(v, Modifier.width(if (wide) 260.dp else 210.dp), showSource = false) { onPlay(v) }
            }
        }
    }
}

@Composable
private fun SourceOption(source: Source, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .focusCard(RoundedCornerShape(14.dp), 1.02f, onClick).background(SurfaceHi).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(source.color()), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.PlayArrow, null, tint = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextDim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun FileRow(v: Video, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .focusCard(RoundedCornerShape(12.dp), 1.02f, onClick).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            v.thumb, null, contentScale = ContentScale.Crop,
            modifier = Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(SurfaceHi),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                v.size?.let { Pill(it) }
                v.duration?.let { Pill(it, bg = Accent) }
            }
        }
    }
}
