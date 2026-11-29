package cz.martin.kinecko

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class SearchViewModel : ViewModel() {
    var query by mutableStateOf("")
    val results = mutableStateListOf<Video>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var searched by mutableStateOf(false)
    private var page = 1
    private var endReached = false
    private var job: Job? = null

    fun search(client: PrehrajClient, prefs: Prefs) {
        val q = query.trim()
        if (q.isEmpty()) return
        prefs.addRecent(q)
        job?.cancel()
        results.clear(); page = 1; endReached = false; error = null; searched = true
        load(client, q)
    }

    fun loadMore(client: PrehrajClient) {
        if (loading || endReached || results.isEmpty()) return
        page++
        load(client, query.trim())
    }

    private fun load(client: PrehrajClient, q: String) {
        loading = true
        job = viewModelScope.launch {
            try {
                val new = client.search(q, page)
                val fresh = new.filter { n -> results.none { it.url == n.url } }
                if (fresh.isEmpty()) endReached = true
                results.addAll(fresh)
            } catch (e: Exception) {
                if (results.isEmpty()) error = e.message ?: "Něco se pokazilo"
                endReached = true
            } finally {
                loading = false
            }
        }
    }
}

@Composable
fun SearchScreen(
    client: PrehrajClient,
    prefs: Prefs,
    onOpen: (Video) -> Unit,
    onWatch: () -> Unit,
    onRelogin: () -> Unit,
) {
    val vm: SearchViewModel = viewModel()
    val focus = LocalFocusManager.current
    val grid = rememberLazyGridState()
    var menu by remember { mutableStateOf(false) }

    val nearEnd by remember {
        derivedStateOf {
            val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= grid.layoutInfo.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, vm.results.size) { if (nearEnd) vm.loadMore(client) }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        // Hlavička
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Kinečko", fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            IconButton(onClick = onWatch) { Icon(Icons.Default.Notifications, "Hlídáček") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Znovu se přihlásit") }, onClick = { menu = false; onRelogin() })
                }
            }
        }

        // Vyhledávací pole
        TextField(
            value = vm.query,
            onValueChange = { vm.query = it },
            placeholder = { Text("Hledej film nebo seriál…") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (vm.query.isNotEmpty()) IconButton(onClick = { vm.query = "" }) { Icon(Icons.Default.Close, null) }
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
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.search(client, prefs) }),
            modifier = Modifier.fillMaxWidth().padding(16.dp, 12.dp),
        )

        when {
            vm.error != null -> Message("Tohle nevyšlo", vm.error!!)
            !vm.searched -> RecentSearches(prefs.recentSearches()) { q ->
                vm.query = q; focus.clearFocus(); vm.search(client, prefs)
            }
            vm.results.isEmpty() && vm.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }
            vm.results.isEmpty() -> Message("Nic", "Na tohle nic nemají. Zkus jiný název nebo rok.")
            else -> LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(170.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(vm.results, key = { it.url }) { v -> VideoCard(v) { onOpen(v) } }
                if (vm.loading) item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator() }
                }
            }
        }
    }
}

@Composable
private fun VideoCard(v: Video, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(SurfaceHi),
        ) {
            if (v.thumb != null) AsyncImage(
                model = v.thumb, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            ) else Icon(
                Icons.Default.PlayArrow, null, tint = TextDim,
                modifier = Modifier.size(40.dp).align(Alignment.Center),
            )
            // jemný přechod dole, ať jsou štítky čitelné
            Box(
                Modifier.fillMaxWidth().height(40.dp).align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))),
            )
            Row(
                Modifier.align(Alignment.BottomEnd).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                v.size?.let { Badge(it) }
                v.duration?.let { Badge(it, highlight = true) }
            }
        }
        Text(
            v.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
            fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun Badge(text: String, highlight: Boolean = false) {
    Text(
        text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(6.dp))
            .background(if (highlight) Accent else Color(0x99000000))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun RecentSearches(recent: List<String>, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        if (recent.isEmpty()) {
            Spacer(Modifier.height(80.dp))
            Text("Co si dneska pustíme?", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("Napiš název nahoru. Popcorn si musíš zařídit sám.", color = TextDim)
            return
        }
        Text("Naposledy hledáno", color = TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        recent.forEach { q ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(q) }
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

@Composable
private fun Message(title: String, body: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(body, color = TextDim)
    }
}
