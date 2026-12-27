package dev.sharknado55.serenitylauncher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.sharknado55.serenitykit.*

/** What an icon sits on: glass, or its colour when icons are Material. */
@Composable
fun Modifier.plate(radius: Dp): Modifier = Tones.now?.let { background(it.plate, RoundedCornerShape(radius)) } ?: glass(radius, shared = true)

/** A folder on home: the first four apps in it, small, on one tile. */
@Composable
fun FolderTile(apps: List<String>, size: Dp, modifier: Modifier = Modifier, radius: Dp = calm.store.radius.dp) {
    val glyphs = apps.take(4).mapNotNull { calm.glyphs[it] }
    val tones = Tones.now
    Canvas(modifier.size(size).plate(radius)) {
        val side = this.size.width
        val small = side * 0.3f
        val gap = side * 0.08f
        val start = (side - 2 * small - gap) / 2
        val top = if (glyphs.size > 2) start else (side - small) / 2
        glyphs.forEachIndexed { index, glyph ->
            val x = if (glyphs.size == 1) top else start + index % 2 * (small + gap)
            val y = top + index / 2 * (small + gap)
            drawImage(
                glyph.image, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(small.toInt(), small.toInt()),
                colorFilter = if (glyph.bare) tones?.picture else tones?.ink, filterQuality = FilterQuality.Medium,
            )
        }
    }
}

/** An app's icon on its tile. */
@Composable
fun Tile(app: App, size: Dp, modifier: Modifier = Modifier, radius: Dp = calm.store.radius.dp) {
    val glyph = calm.glyphs[app.key]
    val tones = Tones.now
    if (glyph?.bare == true) {
        Canvas(modifier.size(size).clip(RoundedCornerShape(radius))) {
            drawImage(glyph.image, dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt()), colorFilter = tones?.picture, filterQuality = FilterQuality.Medium)
        }
        return
    }
    Box(modifier.size(size).plate(radius)) {
        if (glyph != null) Canvas(Modifier.fillMaxSize()) {
            val side = (this.size.width * calm.store.symbol / 100f).toInt()
            val edge = ((this.size.width - side) / 2).toInt()
            drawImage(glyph.image, dstOffset = IntOffset(edge, edge), dstSize = IntSize(side, side), colorFilter = tones?.ink, filterQuality = FilterQuality.Medium)
        }
    }
}

/** The sign of a part of the drawer. */
fun Sign.Companion.category(name: String) = when (name) {
    "Chat" -> Chat
    "Social" -> Social
    "Games" -> Games
    "Media" -> Media
    "Daily" -> Sign("M5 8h14l-1 12H6zM9 8V7a3 3 0 0 1 6 0v1")
    "Work" -> Sign("M5 8h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2zM9 8V6.500A1.500 1.500 0 0 1 10.500 5h3A1.500 1.500 0 0 1 15 6.500V8M3 13h18")
    else -> Tools
}
