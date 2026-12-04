package cz.martin.kinecko

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun SearchScreen(repo: Repo, onOpen: (Video) -> Unit) {
    val vm: SearchViewModel = viewModel()
    val focus = LocalFocusManager.current
    val grid = rememberLazyGridState()
    var filter by remember { mutableStateOf(repo.prefs.searchSource) }
    var recent by remember { mutableStateOf(repo.prefs.recentSearches()) }

    // Mřížka: plakát = 2 sloupce, soubor 16:9 = 3 sloupce (telefon 6 → 3 plakáty / 2 soubory na řádek)
    val width = LocalConfiguration.current.screenWidthDp
    val cols = when {
        width >= 1100 -> 18
        width >= 600 -> 12
        else -> 6
    }

    val showBombuj = filter == null || filter == Source.BOMBUJ
    val showPrehraj = filter == null || filter == Source.PREHRAJ

    val nearEnd by remember {
        derivedStateOf {
            val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= grid.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, vm.prehraj.size, showPrehraj) {
        if (nearEnd && showPrehraj) vm.loadMorePrehraj(repo)
    }

    fun doSearch(q: String = vm.query) {
        focus.clearFocus()
        vm.search(repo, q)
        recent = repo.prefs.recentSearches()
    }

    Column(Modifier.fillMaxSize()) {
        TextField(
            value = vm.query,
            onValueChange = { vm.query = it },
            placeholder = { Text("Hledej filmy, seriály, soubory…") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (vm.query.isNotEmpty()) IconButton(onClick = { vm.query = "" }) { Icon(Icons.Default.Close, "Smazat") }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SurfaceHi,
                unfocusedContainerColor = CardBg,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { doSearch() }),
            modifier = Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 8.dp),
        )

        // Odkud hledat
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceFilter("Vše", filter == null, Accent) { filter = null; repo.prefs.searchSource = null }
            SourceFilter("Bombuj", filter == Source.BOMBUJ, BombujColor) {
                filter = Source.BOMBUJ; repo.prefs.searchSource = Source.BOMBUJ
            }
            SourceFilter("Prehraj.to", filter == Source.PREHRAJ, PrehrajColor) {
                filter = Source.PREHRAJ; repo.prefs.searchSource = Source.PREHRAJ
            }
        }
        Spacer(Modifier.height(8.dp))

        if (!vm.searched) {
            RecentSearches(
                recent,
                onPick = { q -> vm.query = q; doSearch(q) },
                onClear = { repo.prefs.clearRecent(); recent = emptyList() },
            )
            return@Column
        }

        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Fixed(cols),
            contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (showBombuj) section(
                source = Source.BOMBUJ,
                title = "Filmy a seriály",
                items = vm.bombuj,
                loading = vm.bombujLoading,
                error = vm.bombujError,
                emptyText = "Na bombuji nic. Zkus jiný název.",
                span = 2,
            ) { v -> PosterCard(v) { onOpen(v) } }

            if (showPrehraj) section(
                source = Source.PREHRAJ,
                title = "Soubory",
                items = vm.prehraj,
                loading = vm.prehrajLoading,
                error = vm.prehrajError,
                emptyText = "Na prehraj.to nic. Zkus jiný název nebo rok.",
                span = 3,
            ) { v -> WideCard(v, showSource = false) { onOpen(v) } }
        }
    }
}

private fun LazyGridScope.section(
    source: Source,
    title: String,
    items: List<Video>,
    loading: Boolean,
    error: String?,
    emptyText: String,
    span: Int,
    card: @Composable (Video) -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }, key = "head_${source.name}") {
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            SourceTag(source)
            Spacer(Modifier.width(8.dp))
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (items.isNotEmpty()) Text("  ${items.size}", color = TextDim, fontSize = 13.sp)
        }
    }
    items(items, key = { "${source.name}_${it.url}" }, span = { GridItemSpan(span) }) { v -> card(v) }
    when {
        loading -> item(span = { GridItemSpan(maxLineSpan) }, key = "load_${source.name}") {
            Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
        }
        error != null -> item(span = { GridItemSpan(maxLineSpan) }, key = "err_${source.name}") {
            Text("Chyba: $error", color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(4.dp))
        }
        items.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }, key = "empty_${source.name}") {
            Text(emptyText, color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(4.dp))
        }
    }
}

@Composable
private fun SourceFilter(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontWeight = FontWeight.SemiBold) },
        shape = RoundedCornerShape(10.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = CardBg,
            labelColor = TextDim,
            selectedContainerColor = color,
            selectedLabelColor = Color.White,
        ),
        border = null,
    )
}

@Composable
private fun RecentSearches(recent: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        if (recent.isEmpty()) {
            Spacer(Modifier.height(60.dp))
            Text("Co si dneska pustíme?", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Hledám na bombuji i na prehraj.to najednou. Popcorn si musíš zařídit sám.", color = TextDim)
            return
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Naposledy hledáno", color = TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onClear) { Text("Smazat", color = TextDim, fontSize = 13.sp) }
        }
        recent.forEach { q ->
            Row(
                Modifier.fillMaxWidth().focusCard(RoundedCornerShape(12.dp), 1.02f) { onPick(q) }
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, null, tint = TextDim, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(12.dp))
                Text(q, fontSize = 16.sp)
            }
        }
    }
}

/** Mřížka „Zobrazit vše“ pro filmy / seriály z bombuje. */
@Composable
fun BrowseScreen(repo: Repo, kind: Kind, onOpen: (Video) -> Unit, onBack: () -> Unit) {
    val vm: BrowseViewModel = viewModel()
    LaunchedEffect(kind) { vm.start(repo, kind) }
    val grid = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= grid.layoutInfo.totalItemsCount - 8
        }
    }
    LaunchedEffect(nearEnd, vm.items.size) { if (nearEnd) vm.loadMore(repo) }

    Column(Modifier.fillMaxSize().background(Bg)) {
        ScreenTitleBar(if (kind == Kind.SERIAL) "Seriály" else "Filmy", onBack)
        when {
            vm.items.isEmpty() && vm.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            vm.items.isEmpty() && vm.error != null -> CenterMessage("Nejde to načíst", vm.error!!)
            else -> LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(110.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(vm.items, key = { it.url }) { v -> PosterCard(v) { onOpen(v) } }
                if (vm.loading) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator() }
                }
            }
        }
    }
}
