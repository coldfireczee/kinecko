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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

/**
 * Detail titulu z bombuje + „Odkud pustit“: přímo z bombuje (jeho přehrávač),
 * nebo některý soubor se stejným názvem z prehraj.to (náš ExoPlayer).
 */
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
    val (lang, pct) = splitBadge(video.badge)
    val isSerial = video.kind == Kind.SERIAL
    var expanded by remember { mutableStateOf(false) }
    val backdropH = if (wide) 360.dp else 260.dp

    LazyColumn(Modifier.fillMaxSize().background(Bg), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Box(Modifier.fillMaxWidth().height(backdropH)) {
                AsyncImage(
                    d?.image ?: video.thumb, null, contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x660E0F13), 0.5f to Color.Transparent, 1f to Bg)))
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.statusBarsPadding().padding(8.dp).clip(CircleShape).background(Color(0x88000000)),
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zpět") }
            }
        }

        item {
            Row(Modifier.padding(horizontal = 16.dp).offset(y = (-48).dp)) {
                AsyncImage(
                    video.thumb, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.width(if (wide) 150.dp else 104.dp).aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp)).background(SurfaceHi),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).padding(top = 52.dp)) {
                    Text(
                        d?.title ?: video.title, fontSize = if (wide) 32.sp else 24.sp,
                        fontWeight = FontWeight.Black, lineHeight = if (wide) 36.sp else 28.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listOfNotNull(d?.year ?: video.year, if (isSerial) "Seriál" else "Film", d?.genres).joinToString(" · "),
                        color = TextDim, fontSize = 13.sp,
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

        item {
            Column(Modifier.padding(horizontal = 16.dp).offset(y = (-32).dp)) {
                HeroButton(
                    if (isSerial) "Otevřít epizody" else "Přehrát na Bombuji",
                    if (isSerial) Icons.AutoMirrored.Filled.List else Icons.Default.PlayArrow,
                    primary = true,
                ) { onPlayBombuj(video) }

                d?.description?.let { desc ->
                    Spacer(Modifier.height(14.dp))
                    Text(
                        desc, color = Color(0xFFCFD3DA), fontSize = 14.sp, lineHeight = 20.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.focusCard(RoundedCornerShape(8.dp), 1f) { expanded = !expanded },
                    )
                }
                if (d == null && vm.detailError == null) {
                    Spacer(Modifier.height(14.dp))
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            }
        }

        item {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Pustit z jiného zdroje", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                SourceTag(Source.PREHRAJ)
            }
            Text(
                "Soubory se stejným názvem na prehraj.to – hrají v našem přehrávači, bez reklam a s pamětí pozice.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(16.dp, 2.dp, 16.dp, 8.dp),
            )
        }

        item {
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
                        WideCard(v, Modifier.width(if (wide) 260.dp else 210.dp), showSource = false) { onPlayPrehraj(v) }
                    }
                }
            }
        }
    }
}
