package dev.sharknado55.serenitylauncher

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

// Glass

/**
 * Reads whatever is moving the glass on this screen. Glass shows the wallpaper behind it, so it has to be
 * drawn again when it moves; calling this while drawing makes that happen.
 */
val LocalMoves = staticCompositionLocalOf<() -> Unit> { {} }

private fun frostPaint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

@Composable
fun Modifier.glass(radius: Dp, shared: Boolean = false, tint: Color = Color.Transparent): Modifier {
    val moves = LocalMoves.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val paint = remember { frostPaint() }
    val open = LocalClear.current
    return onPlaced { place[0] = it }.drawWithCache {
        val store = calm.store
        val corner = radius.toPx().coerceAtMost(size.minDimension / 2)
        val round = CornerRadius(corner)
        val on = store.glass
        val liquid = calm.wallpaper.liquid
        // Liquid glass is clearer in the middle, and its rim catches light from two sides.
        val white = if (liquid) store.milk / 100f else store.strength / 100f
        val fill = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = if (liquid) white * 1.5f else white + 0.05f), Color.White.copy(alpha = if (liquid) white * 0.5f else (white - 0.04f).coerceAtLeast(0f))),
        )
        val edge = if (liquid) Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.7f), 0.35f to Color.White.copy(alpha = 0.12f), 0.65f to Color.White.copy(alpha = 0.1f), 1f to Color.White.copy(alpha = 0.5f),
        ) else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.09f)))
        val line = 1.dp.toPx()
        fun DrawScope.rim() = drawRoundRect(
            edge, Offset(line / 2, line / 2), Size(size.width - line, size.height - line),
            CornerRadius(corner - line / 2), style = Stroke(line),
        )
        // The lens lights the edge of liquid glass itself.
        fun DrawScope.shine() {
            drawRoundRect(fill, cornerRadius = round)
            if (!liquid) rim()
        }
        val tinted = tint.alpha > 0f
        // Dozens of tiles look the same, so they share one picture of the shine.
        val picture = if (shared && on) shine(listOf(size, corner, white, liquid)) {
            ImageBitmap(size.width.toInt(), size.height.toInt()).also {
                CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(it), size) { shine() }
            }
        } else null
        onDrawBehind {
            if (!on || tinted && !liquid) {
                drawRoundRect(if (tinted) tint else Ink.solid, cornerRadius = round)
                return@onDrawBehind
            }
            moves()
            val frost = calm.wallpaper.frost
            val at = place[0]?.takeIf { it.isAttached }?.positionInRoot()
            var lens = false
            if (frost != null && at != null) drawIntoCanvas {
                // The shader is fixed to the screen, so move the canvas there and draw in screen space.
                val canvas = it.nativeCanvas
                // Pictures of home are drawn without the graphics chip, which only knows the frosted kind.
                paint.shader = if (liquid && android.os.Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated) {
                    lens = true
                    Lens.over((if (open) calm.wallpaper.clear else null) ?: frost, at.x, at.y, size.width, size.height, corner, 1.dp.toPx(), tint.copy(alpha = tint.alpha * STAIN))
                } else frost
                canvas.save()
                canvas.translate(-at.x, -at.y)
                canvas.drawRoundRect(at.x, at.y, at.x + size.width, at.y + size.height, corner, corner, paint)
                canvas.restore()
            }
            if (tinted) { if (!lens) drawRoundRect(tint, cornerRadius = round) }
            else if (picture != null) drawImage(picture) else shine()
            if (liquid && !lens) rim()
        }
    }
}

/** How much of its colour coloured liquid glass keeps. The rest is what lies behind it. */
const val STAIN = 0.76f

/** Where something is on the screen, for glass that is only a part of what a modifier draws. */
class Anchor {
    var at: LayoutCoordinates? = null
    val paint = frostPaint()
}

/** Liquid glass over [area] of what is being drawn. False when it can't be, and then a plain shape has to do. */
fun DrawScope.lens(place: Anchor, area: Rect, tint: Color): Boolean {
    val frost = calm.wallpaper.frost
    val at = place.at?.takeIf { it.isAttached }?.positionInRoot()
    val canvas = drawContext.canvas.nativeCanvas
    if (android.os.Build.VERSION.SDK_INT < 33 || !calm.wallpaper.liquid || frost == null || at == null || !canvas.isHardwareAccelerated) return false
    val corner = area.minDimension / 2
    val on = area.translate(at)
    place.paint.shader = Lens.over(frost, on.left, on.top, on.width, on.height, corner, 1.dp.toPx(), tint)
    canvas.save()
    canvas.translate(-at.x, -at.y)
    canvas.drawRoundRect(on.left, on.top, on.right, on.bottom, corner, corner, place.paint)
    canvas.restore()
    return true
}

private val shines = object : LinkedHashMap<Any, ImageBitmap>(8, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, ImageBitmap>) = size > 6
}

private fun shine(key: Any, make: () -> ImageBitmap) = shines.getOrPut(key, make)

/** The whole screen frosted. [amount] fades it in. */
@Composable
fun Backdrop(scrim: Float, modifier: Modifier = Modifier, amount: () -> Float) = Backdrop(scrim, modifier, amount, true) { null }

/** With [behind], what is under it still shows through, already blurred. Without [frosted] so does the wallpaper. */
@Composable
fun Backdrop(scrim: Float, modifier: Modifier = Modifier, amount: () -> Float, frosted: Boolean, behind: () -> ImageBitmap?) {
    val paint = remember { frostPaint() }
    Box(
        modifier.fillMaxSize().graphicsLayer {
            alpha = amount().coerceIn(0f, 1f)
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }.drawBehind {
            val frost = calm.wallpaper.frost
            if (!frosted) Unit
            else if (!calm.store.glass || frost == null) drawRect(Ink.scrim)
            else {
                paint.shader = frost
                drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
            }
            behind()?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
            drawRect(Ink.scrim.copy(alpha = scrim))
        },
    )
}

/** The background of the drawer and the search is complete a little before they are. */
const val FROST = 1.15f

/** From 0 to 1 over the last bit of the way, after the background is complete. */
fun frosted(open: Float) = ((open * FROST - 1f) / (FROST - 1f)).coerceIn(0f, 1f)

/** A strip of the same frosted background as [Backdrop], solid at one end and clear at the other. */
@Composable
fun Fade(scrim: Float, modifier: Modifier, top: Boolean = false) {
    val moves = LocalMoves.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(modifier.onPlaced { place[0] = it }.drawWithCache {
        val frost = calm.wallpaper.frost
        val paint = frostPaint()
        val shade = Ink.scrim.toArgb()
        if (frost != null) {
            // The same sum the scrim does, in one pass: background * (1 - scrim) + scrim colour * scrim.
            val keep = ((1 - scrim) * 255).toInt()
            fun part(channel: Int) = (channel * scrim).toInt()
            paint.colorFilter = android.graphics.LightingColorFilter(
                android.graphics.Color.rgb(keep, keep, keep),
                android.graphics.Color.rgb(part(shade shr 16 and 255), part(shade shr 8 and 255), part(shade and 255)),
            )
        }
        val plain = if (top) Brush.verticalGradient(0.5f to Ink.scrim, 1f to Ink.scrim.copy(alpha = 0f))
        else Brush.verticalGradient(0f to Ink.scrim.copy(alpha = 0f), 0.5f to Ink.scrim)
        var shaded = Float.NaN
        onDrawBehind {
            if (!calm.store.glass || frost == null) return@onDrawBehind drawRect(plain)
            moves()
            val at = place[0]?.takeIf { it.isAttached }?.positionInRoot() ?: return@onDrawBehind
            if (shaded != at.y) {
                shaded = at.y
                paint.shader = android.graphics.ComposeShader(
                    frost,
                    android.graphics.LinearGradient(0f, at.y + if (top) size.height else 0f, 0f, at.y + size.height / 2, 0, -0x1000000, android.graphics.Shader.TileMode.CLAMP),
                    android.graphics.PorterDuff.Mode.DST_IN,
                )
            }
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                canvas.save()
                canvas.translate(-at.x, -at.y)
                canvas.drawRect(at.x, at.y, at.x + size.width, at.y + size.height, paint)
                canvas.restore()
            }
        }
    })
}

// Touch

/** A button: shrinks under the finger and springs back. */
@Composable
fun Modifier.tap(enabled: Boolean = true, role: Role = Role.Button, label: String? = null, onTap: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val size = animateFloatAsState(if (pressed) 0.93f else 1f, Motion.pop(), label = "press")
    return graphicsLayer { scaleX = size.value; scaleY = size.value }
        .clickable(source, null, enabled, label, role, onTap)
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
}

/** Stops touches from reaching whatever is underneath, and closes on a tap. */
fun Modifier.blocks(onTap: () -> Unit = {}): Modifier = pointerInput(Unit) { detectTapGestures { onTap() } }

/**
 * Keeps the last value on screen while it animates away. The content gets 0 to 1. It starts to move once it has been
 * built and [ready] says so, or the first part of the way would be over before the first picture of it.
 */
@Composable
fun <T : Any> Presence(value: T?, spec: SpringSpec<Float>, ready: () -> Boolean = { true }, content: @Composable (T, () -> Float) -> Unit) {
    var shown by remember { mutableStateOf(value) }
    if (value != null) shown = value
    val amount = remember { Animatable(0f) }
    LaunchedEffect(value != null) {
        if (value != null && amount.value == 0f) {
            var frames = 0
            do withFrameNanos {} while (++frames < 2 || !ready() && frames < 8)
        }
        amount.animateTo(if (value != null) 1f else 0f, Motion.fine(spec))
        if (value == null) shown = null
    }
    shown?.let { content(it) { amount.value } }
}

/** A whole screen coming up from below, and sinking back. */
fun Modifier.rises(amount: () -> Float) = graphicsLayer {
    val v = amount()
    translationY = (1f - v) * size.height * 0.24f
    scaleX = 0.9f + 0.1f * v
    scaleY = scaleX
    alpha = (v * 2f).coerceIn(0f, 1f)
}

// Pieces

@Composable
fun Words(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    align: TextAlign = TextAlign.Start,
    lines: Int = Int.MAX_VALUE,
) = BasicText(text, modifier, style.copy(color = color, textAlign = align), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, strong: Boolean = false, plain: Boolean = false, onTap: () -> Unit) {
    val accent = calm.wallpaper.accent
    val look = if (strong) Modifier.glass(28.dp, tint = accent) else if (plain) Modifier.background(Ink.well, RoundedCornerShape(28.dp)) else Modifier.glass(28.dp)
    Box(modifier.tap(onTap = onTap).then(look).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 12.dp), Alignment.Center) {
        Words(text, Type.body, color = if (strong) Ink.on(accent) else Color.White, align = TextAlign.Center, lines = 2)
    }
}

@Composable
fun Field(
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    action: ImeAction = ImeAction.Done,
    look: Modifier = Modifier.glass(32.dp),
    onDone: () -> Unit = {},
    onChange: (String) -> Unit,
) = BasicTextField(
    value,
    onChange,
    modifier.fillMaxWidth().then(look).heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 16.dp),
    textStyle = Type.large,
    singleLine = true,
    cursorBrush = SolidColor(calm.wallpaper.accent),
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = action),
    keyboardActions = KeyboardActions { onDone() },
) { field ->
    Box(contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) Words(hint, Type.large, color = Ink.soft, lines = 1)
        field()
    }
}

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

/** Line icons for the launcher's own controls, on a 24 by 24 grid. */
enum class Sign(private val data: String) {
    Chat("M21 12a8 8 0 0 1-8.5 8c-1.5 0-2.9-.3-4-1L4 20l1.200-3.800A8 8 0 1 1 21 12zM9 12h.01M12.500 12h.01M16 12h.01"),
    Social("M9 11a3.500 3.500 0 1 0 0-7 3.500 3.500 0 0 0 0 7zM2.500 20c.4-4 3-6 6.500-6s6.100 2 6.500 6M16 4.500a3.500 3.500 0 0 1 0 6M18.500 14.500c1.800.9 2.800 2.700 3 5.500"),
    Games("M7 7h10a5 5 0 0 1 4.900 4.200l.6 4a2.700 2.700 0 0 1-4.700 2.100L16 15H8l-1.800 2.300a2.700 2.700 0 0 1-4.700-2.100l.6-4A5 5 0 0 1 7 7zM8 9.500v3M6.500 11h3M16 11h.01"),
    Media("M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM10 9v6l5-3z"),
    Tools("M12 3l4 6H8zM4 14h6v6H4zM17 20a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"),
    Search("M10.500 17a6.500 6.500 0 1 0 0-13 6.500 6.500 0 0 0 0 13zM15.500 15.500L20 20"),
    Close("M5 5l14 14M19 5L5 19"),
    Back("M15 4l-8 8 8 8"),
    Next("M9 4l8 8-8 8"),
    Check("M4 13l5 5L20 6"),
    Plus("M12 4v16M4 12h16"),
    Look("M12 3a9 9 0 1 0 0 18c1.700 0 2-1.200 1.400-2.200-.8-1.400.1-2.800 1.700-2.800H18a3 3 0 0 0 3-3c0-5.500-4-10-9-10zM7.500 12h.01M10 7.500h.01M15 7.500h.01"),
    Pause("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM10 9v6M14 9v6"),
    Hand("M8 12V6a1.500 1.500 0 0 1 3 0v5V4.500a1.500 1.500 0 0 1 3 0V11V6a1.500 1.500 0 0 1 3 0v8c0 4-2 7-6 7s-5-2-7-6c-.8-1.600 1-2.600 2-1.500z"),
    Home("M4 11l8-7 8 7v9H4z"),
    Info("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 11v5M12 8h.01"),
    Move("M12 3v18M3 12h18M9 6l3-3 3 3M9 18l3 3 3-3M6 9l-3 3 3 3M18 9l3 3-3 3"),
    Remove("M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13"),
    Bolt("M13 3L5 13h6l-1 8 8-10h-6z"),
    Wall("M4 4h16v16H4zM4 16l5-5 4 4 3-3 4 4"),
    Folder("M4 5h5l2 2.500h9V19H4z"),
    Battery("M3 8h15a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1zM22 11v2"),
    Note("M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9zM14 3v6h6M8 13h8M8 17h5"),
    Alarm("M12 21a7.500 7.500 0 1 0 0-15 7.500 7.500 0 0 0 0 15zM12 9.500v4l2.500 1.500M3 6l3-3M21 6l-3-3"),
    Calendar("M5 5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM4 10h16M8 3v4M16 3v4"),
    Clock("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3 2"),
    Target("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"),
    Swipe("M12 21V8M7 12l5-5 5 5M6 3h12"),
    Pages("M4 5h6v14H4zM14 5h6v14h-6z"),
    Glass("M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM7 13l6-6M8 17l9-9"),
    Widget("M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z"),
    Grip("M4 9h16M4 15h16"),
    Forward("M8 7l4-4 4 4M12 10l8 4.500-8 4.500-8-4.500z"),
    Backward("M12 5l8 4.500-8 4.500-8-4.500zM8 17l4 4 4-4"),
    Drop("M12 3c4 4.500 6.500 7.700 6.500 11a6.500 6.500 0 0 1-13 0C5.500 10.700 8 7.500 12 3z"),
    Timer("M12 21a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM12 13l3-3M9.500 2h5"),
    Routine("M17 2l3.500 3.500L17 9M20 5.500H8a4.500 4.500 0 0 0-4.500 4.500v1M7 22l-3.500-3.500L7 15M4 18.500h12a4.500 4.500 0 0 0 4.500-4.500v-1"),
    List("M11 6h9M11 12h9M11 18h9M3.500 6l1.200 1.200L7 5M3.500 12l1.200 1.200L7 11M3.500 18l1.200 1.200L7 17"),
    Flag("M5 21V4M5 4h13l-3 4 3 4H5"),
    Thought("M9 18h6M10 21h4M8.500 15c-1.700-1.200-3-3-3-5.500a6.500 6.500 0 0 1 13 0c0 2.500-1.300 4.300-3 5.500z"),
    Photo("M5 4h14a1.500 1.500 0 0 1 1.500 1.500v13a1.500 1.500 0 0 1-1.500 1.500H5a1.500 1.500 0 0 1-1.500-1.500v-13A1.500 1.500 0 0 1 5 4zM4 17l5-5 4.500 4.500 2.500-2.500 4 4M15.500 9h.01"),
    Compass("M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM15.500 8.500l-2 5-5 2 2-5z"),
    Export("M12 15V4M8 8l4-4 4 4M5 14v4.500a1.500 1.500 0 0 0 1.500 1.500h11a1.500 1.500 0 0 0 1.500-1.500V14"),
    Drawer("M5 5h4v4H5zM15 5h4v4h-4zM5 15h4v4H5zM15 15h4v4h-4z"),
    Settings("M4 7h7M19 7h1M4 17h1M13 17h7M15 10a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM9 20a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"),
    /** In front of what the keyboard's button opens. */
    Enter("M5 4v6.500a4.500 4.500 0 0 0 4.500 4.500H20M15 10l5 5-5 5"),
    Weather("M7.500 19a4 4 0 0 1-.4-8 5.500 5.500 0 0 1 10.600 1.200A3.500 3.500 0 0 1 17.500 19zM15.500 5.500a3.500 3.500 0 0 1 5 4.500M17 2.500V2M22 7h.5"),
    Pin("M12 21c-4-4.500-6.500-7.700-6.500-11a6.500 6.500 0 0 1 13 0c0 3.300-2.500 6.500-6.500 11zM12 12a2 2 0 1 0 0-4 2 2 0 0 0 0 4z"),
    Bell("M6 16V11a6 6 0 0 1 12 0v5l1.500 2h-15zM10 21h4"),
    Letters("M3 19l5.500-14L14 19M5 14h7M21 12v7M21 15.500a3 3.500 0 1 1-6 0 3 3.500 0 0 1 6 0z");

    val path by lazy { PathParser().parsePathString(data).toPath() }

    companion object {
        fun category(name: String) = when (name) {
            "Chat" -> Chat
            "Social" -> Social
            "Games" -> Games
            "Media" -> Media
            else -> Tools
        }
    }
}

@Composable
fun SignIcon(sign: Sign, size: Dp, modifier: Modifier = Modifier, color: Color = Color.White) =
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, Offset.Zero) {
            drawPath(sign.path, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

@Composable
fun RoundButton(sign: Sign, label: String, size: Dp, modifier: Modifier = Modifier, onTap: () -> Unit) =
    Box(modifier.tap(label = label, onTap = onTap).size(size).glass(size / 2), Alignment.Center) {
        SignIcon(sign, size * 0.42f)
    }
