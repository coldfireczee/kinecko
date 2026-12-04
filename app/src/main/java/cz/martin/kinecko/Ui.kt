package cz.martin.kinecko

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

val BombujColor = Color(0xFFE53935)
val PrehrajColor = Color(0xFF3D8BFF)

fun Source.color(): Color = when (this) {
    Source.BOMBUJ -> BombujColor
    Source.PREHRAJ -> PrehrajColor
}

/** Běží appka na televizi (Android TV / Google TV)? */
fun Context.isTv(): Boolean {
    val ui = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    return ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

/** Široké rozložení = TV nebo tablet na šířku → horní lišta místo spodní. */
@Composable
fun rememberWideLayout(): Boolean {
    val ctx = LocalContext.current
    val conf = LocalConfiguration.current
    return remember(conf.screenWidthDp) { ctx.isTv() || conf.screenWidthDp >= 840 }
}

/**
 * Klikatelná plocha, která na TV při zaměření ovladačem zvýrazní okraj
 * a lehce se zvětší. Na telefonu se chová jako běžný clickable.
 */
fun Modifier.focusCard(shape: Shape, scaleOnFocus: Float = 1.06f, onClick: () -> Unit): Modifier =
    composed {
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        val scale by animateFloatAsState(if (focused) scaleOnFocus else 1f, label = "focusScale")
        Modifier
            .scale(scale)
            .clip(shape)
            .border(BorderStroke(if (focused) 3.dp else 0.dp, if (focused) Accent else Color.Transparent), shape)
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), onClick = onClick)
    }

@Composable
fun KineckoLogo(size: Dp = 30.dp) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(size * 0.75f))
        }
        Spacer(Modifier.width(8.dp))
        Text("Kine", fontSize = (size.value * 0.75f).sp, fontWeight = FontWeight.Black)
        Text("čko", fontSize = (size.value * 0.75f).sp, fontWeight = FontWeight.Black, color = Accent)
    }
}

@Composable
fun Pill(text: String, bg: Color = Color(0xB3000000), fg: Color = Color.White, modifier: Modifier = Modifier) {
    Text(
        text, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(5.dp)).background(bg).padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

@Composable
fun SourceTag(source: Source, modifier: Modifier = Modifier) =
    Pill(source.label, bg = source.color().copy(alpha = 0.9f), modifier = modifier)

/** „CZ 65%“ → („CZ“, „65%“) */
fun splitBadge(badge: String?): Pair<String?, String?> {
    if (badge == null) return null to null
    val pct = Regex("""\d{1,3}\s*%""").find(badge)?.value?.replace(" ", "")
    val lang = badge.replace(Regex("""\d{1,3}\s*%"""), "").trim().ifBlank { null }
    return lang to pct
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (onMore != null) Row(
            Modifier.focusCard(RoundedCornerShape(8.dp), 1.03f, onMore).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Zobrazit vše", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Accent, modifier = Modifier.size(18.dp))
        }
    }
}

/** Plakát (bombuj): poměr 2:3, jazyk a hodnocení v rozích, název pod ním. */
@Composable
fun PosterCard(v: Video, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val (lang, pct) = splitBadge(v.badge)
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .focusCard(RoundedCornerShape(12.dp), onClick = onClick)
                .background(SurfaceHi),
        ) {
            AsyncImage(v.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                lang?.let { Pill(it) }
                if (v.kind == Kind.SERIAL) Pill("Seriál", bg = Color(0xCC7C4DFF))
            }
            pct?.let { Pill(it, bg = Accent, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) }
        }
        Text(
            v.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
        Text(
            listOfNotNull(v.year, if (v.kind == Kind.SERIAL) "Seriál" else "Film").joinToString(" · "),
            fontSize = 11.sp, color = TextDim, modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** Široká karta 16:9 (soubor z prehraj.to, historie). */
@Composable
fun WideCard(
    v: Video,
    modifier: Modifier = Modifier,
    showSource: Boolean = true,
    showPlay: Boolean = false,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .focusCard(RoundedCornerShape(12.dp), onClick = onClick)
                .background(SurfaceHi),
        ) {
            if (v.thumb != null) AsyncImage(v.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Default.PlayArrow, null, tint = TextDim, modifier = Modifier.size(40.dp).align(Alignment.Center))
            Box(
                Modifier.fillMaxWidth().height(44.dp).align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))),
            )
            if (showSource) SourceTag(v.source, Modifier.align(Alignment.TopStart).padding(6.dp))
            if (showPlay) Box(
                Modifier.align(Alignment.Center).size(38.dp).clip(CircleShape).background(Color(0xAA000000)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.PlayArrow, null, tint = Color.White) }
            Row(
                Modifier.align(Alignment.BottomEnd).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                v.size?.let { Pill(it) }
                v.duration?.let { Pill(it, bg = Accent) }
            }
        }
        Text(
            v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, lineHeight = 17.sp,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
        subtitle?.let { Text(it, fontSize = 11.sp, color = TextDim, modifier = Modifier.padding(horizontal = 2.dp)) }
    }
}

@Composable
fun CenterMessage(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(body, color = TextDim, fontSize = 14.sp)
    }
}
