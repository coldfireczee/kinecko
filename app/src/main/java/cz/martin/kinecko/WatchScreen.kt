package cz.martin.kinecko

import android.Manifest
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun WatchScreen(onOpen: (Video) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { WatchStore(ctx) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    var terms by remember { mutableStateOf(store.terms()) }
    var found by remember { mutableStateOf(store.found()) }
    var input by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    // po odchodu z obrazovky označ novinky jako přečtené
    DisposableEffect(Unit) { onDispose { store.markAllRead() } }

    fun refresh() {
        terms = store.terms(); found = store.found()
    }

    fun checkNow() {
        if (checking) return
        checking = true; info = null
        scope.launch {
            val n = runCatching { Hlidacek.check(ctx, notify = false) }.getOrDefault(-1)
            refresh()
            checking = false
            info = when {
                n < 0 -> "Kontrola se nepovedla, zkus to později."
                n == 0 -> "Nic nového. Hlídám dál."
                else -> "Našel jsem $n nových!"
            }
        }
    }

    fun add() {
        val q = input.trim()
        if (q.isEmpty()) return
        store.addTerm(q)
        input = ""; focus.clearFocus()
        refresh()
        Hlidacek.schedule(ctx)
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        checkNow() // první kontrola si zapamatuje, co už existuje
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět") }
            Text("Hlídáček", fontSize = 24.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            if (checking) CircularProgressIndicator(Modifier.size(22.dp).padding(end = 4.dp), strokeWidth = 2.dp)
            else IconButton(onClick = { checkNow() }, enabled = terms.isNotEmpty()) {
                Icon(Icons.Default.Refresh, "Zkontrolovat teď")
            }
        }

        LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp)) {
            item {
                Text(
                    "Napiš název a já ti dám vědět, až ho někdo nahraje. Kontroluju zhruba každé 3 hodiny.",
                    color = TextDim, fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = input, onValueChange = { input = it },
                        placeholder = { Text("Např. Duna část třetí") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = SurfaceHi, unfocusedContainerColor = CardBg,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = { add() },
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Accent),
                    ) { Icon(Icons.Default.Add, "Přidat", tint = Color.White) }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (terms.isEmpty()) item {
                Text("Zatím nic nehlídám. Přidej první název.", color = TextDim)
            } else {
                item { SectionTitle("Hlídám (${terms.size})") }
                items(terms, key = { "t_$it" }) { t ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(12.dp)).background(CardBg)
                            .padding(start = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(t, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            store.removeTerm(t); refresh()
                            if (store.terms().isEmpty()) Hlidacek.cancel(ctx)
                        }) { Icon(Icons.Default.Close, "Přestat hlídat", tint = TextDim) }
                    }
                }
                item {
                    val last = store.lastCheck
                    Text(
                        info ?: if (last > 0) "Naposledy zkontrolováno " +
                            DateUtils.getRelativeTimeSpanString(last).toString().lowercase() else "",
                        color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }

            if (found.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("Nově nalezeno", Modifier.weight(1f))
                    }
                }
                items(found, key = { "f_${it.video.url}_${it.ts}" }) { f -> FoundRow(f) { onOpen(f.video) } }
            } else if (terms.isNotEmpty()) item {
                Text(
                    "Novinky se tu objeví, jakmile někdo nahraje něco nového. Co už na webu je, si jen zapamatuju.",
                    color = TextDim, fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextDim,
        modifier = modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun FoundRow(f: Found, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp)
            .clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(128.dp).height(72.dp).clip(RoundedCornerShape(10.dp)).background(SurfaceHi),
        ) {
            if (f.video.thumb != null) AsyncImage(
                model = f.video.thumb, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
            if (f.isNew) Text(
                "NOVÉ", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.padding(4.dp).clip(RoundedCornerShape(5.dp))
                    .background(Accent).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(f.video.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                listOfNotNull(f.video.duration, f.video.size, "hlídáno: ${f.term}").joinToString(" · "),
                fontSize = 12.sp, color = TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(DateUtils.getRelativeTimeSpanString(f.ts).toString(), fontSize = 11.sp, color = TextDim)
        }
    }
}
