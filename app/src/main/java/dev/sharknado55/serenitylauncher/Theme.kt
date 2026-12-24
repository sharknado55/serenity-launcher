package dev.sharknado55.serenitylauncher

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.io.File

/** The tokens from DESIGN.md. Screens use these and nothing else. */

/** The fonts that come with the app. [note] says what one is good for. */
enum class Lettering(val title: String, val file: Int, val note: String = "") {
    Flex("Google Sans Flex", R.font.google_sans_flex, "The default"),
    Google("Google Sans", R.font.google_sans),
    Inter("Inter", R.font.inter),
    Manrope("Manrope", R.font.manrope),
    Outfit("Outfit", R.font.outfit),
    DmSans("DM Sans", R.font.dm_sans),
    Nunito("Nunito", R.font.nunito, "Cozy"),
    Quicksand("Quicksand", R.font.quicksand, "Cozy"),
    Lexend("Lexend", R.font.lexend, "Made for easier reading, also with dyslexia");

    companion object {
        /** Stands for the user's own file in the settings. */
        const val OWN = "own"
    }
}

/** Font families by name. Android reads a font file only once something is written in it. */
object Families {
    private val made = HashMap<String, FontFamily>()
    private val weights = (1..9).map { it * 100 }

    /** [own] is the name of the user's file, which changes with every new file. */
    fun of(name: String, own: String): FontFamily = made.getOrPut(if (name == Lettering.OWN) "own:$own" else name) {
        val file = if (name == Lettering.OWN) File(calm.fonts, own).takeIf { own.isNotEmpty() && it.exists() } else null
        if (file != null) read(file) else shipped(Lettering.entries.firstOrNull { it.name == name } ?: Lettering.Flex)
    }

    @OptIn(ExperimentalTextApi::class)
    private fun shipped(font: Lettering) = FontFamily(weights.map {
        val weight = FontVariation.weight(it)
        Font(
            font.file, FontWeight(it),
            variationSettings = if (font == Lettering.Flex) FontVariation.Settings(weight, FontVariation.Setting("ROND", 100f)) else FontVariation.Settings(weight),
        )
    })

    @OptIn(ExperimentalTextApi::class)
    private fun read(file: File) =
        // A file with one weight is given once, so Android thickens it for headings.
        if (!variable(file)) FontFamily(Font(file, FontWeight.Normal))
        else FontFamily(weights.map { Font(file, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })

    /** Fonts with adjustable weight carry an "fvar" table. */
    private fun variable(file: File) = runCatching {
        file.inputStream().use { input ->
            val head = ByteArray(1024).let { it.copyOf(input.read(it).coerceAtLeast(0)) }
            String(head, Charsets.ISO_8859_1).contains("fvar")
        }
    }.getOrDefault(false)
}

/** Every text style in the fonts, weight and size the user chose. */
class Letters(private val family: FontFamily, private val numbers: FontFamily, private val weight: Int, private val scale: Float) {
    private fun type(size: Int, weight: Int, tracking: Double = 0.0, line: Double = 1.3, clock: Boolean = false) = TextStyle(
        color = Color.White,
        fontFamily = if (clock) numbers else family,
        fontSize = (if (clock) size.toFloat() else size * scale).sp,
        fontWeight = FontWeight((weight + this.weight).coerceIn(100, 900)),
        letterSpacing = tracking.em,
        lineHeight = line.em,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

    val clock = type(128, 700, -0.045, 0.86, clock = true)
    val clockTall = type(158, 600, -0.045, 0.84, clock = true)
    val title = type(68, 700, -0.045, 0.95)
    val now = type(47, 700, -0.03, 1.02)
    val head = type(43, 700, -0.03, 1.02)
    val name = type(31, 700, -0.03, 1.0)
    val section = type(24, 700, -0.02, 1.1)
    val large = type(21, 500)
    val body = type(18, 500)
    val small = type(14, 400)
    val label = type(14, 500, 0.0, 1.2)
}

object Type {
    private val made by derivedStateOf {
        val store = calm.store
        Letters(
            Families.of(store.font, store.ownFont), Families.of(store.clockFont.ifEmpty { store.font }, store.ownFont),
            store.weight, store.textSize / 100f,
        )
    }
    val clock get() = made.clock
    val clockTall get() = made.clockTall
    val title get() = made.title
    val now get() = made.now
    val head get() = made.head
    val name get() = made.name
    val section get() = made.section
    val large get() = made.large
    val body get() = made.body
    val small get() = made.small
    val label get() = made.label
}

object Ink {
    val soft = Color.White.copy(alpha = 0.78f)
    val line = Color.White.copy(alpha = 0.14f)
    val well = Color.Black.copy(alpha = 0.28f)
    val scrim = Color(0xFF0A0E14)
    val solid = Color(0xFF1C2430)
    val night = Color(0xFF0B1220)

    /** The accent for thin lines and small signs, which get lost on the dark glass in a deep colour. */
    fun bright(accent: Color) = androidx.compose.ui.graphics.lerp(accent, Color.White, ((0.45f - accent.luminance()) * 1.3f).coerceIn(0f, 0.5f))
    fun on(accent: Color) = if (accent.luminance() > 0.4f) night else Color.White
}

/** The two colours of Material icons, both made from the accent. A gray accent gives gray icons. */
class Tones(val plate: Color, val glyph: Color) {
    /** For a glyph, which is white. */
    val ink = ColorFilter.tint(glyph)
    /** For an icon that is a whole picture: its dark parts get one colour, its bright parts the other. */
    val picture: ColorFilter = run {
        val (low, high) = if (plate.luminance() > glyph.luminance()) glyph to plate else plate to glyph
        fun row(from: Float, to: Float) = floatArrayOf(0.2126f * (to - from), 0.7152f * (to - from), 0.0722f * (to - from), 0f, from * 255f)
        ColorFilter.colorMatrix(ColorMatrix(row(low.red, high.red) + row(low.green, high.green) + row(low.blue, high.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
    }

    companion object {
        /** Null while icons are glass. */
        val now: Tones? by derivedStateOf {
            val hsl = FloatArray(3).also { ColorUtils.colorToHSL(calm.wallpaper.accent.toArgb(), it) }
            fun tone(strength: Float, light: Float) = Color(ColorUtils.HSLToColor(floatArrayOf(hsl[0], hsl[1] * strength, light)))
            when (calm.store.tiles) {
                1 -> Tones(tone(0.8f, 0.86f), tone(0.75f, 0.24f))
                2 -> Tones(tone(0.5f, 0.19f), tone(0.85f, 0.83f))
                else -> null
            }
        }
    }
}

object Motion {
    private fun <T> make(damping: Float, stiffness: Float): SpringSpec<T> {
        val speed = calm.store.speed / 100f
        return spring(damping, stiffness * speed * speed)
    }

    fun <T> follow(): SpringSpec<T> = make(0.82f, 380f)
    fun <T> pop(): SpringSpec<T> = make(0.62f, 520f)
    fun <T> calm(): SpringSpec<T> = make(0.9f, 200f)
    /** Pages and tabs. It comes to rest exactly where it is going and never swings past. */
    fun <T> glide(): SpringSpec<T> = make(1f, 400f)
    /** The drawer and the search. */
    fun <T> swift(): SpringSpec<T> = make(1f, 640f)
    /** The search coming down. It gives a hair at the end instead of stopping dead. */
    fun <T> land(): SpringSpec<T> = make(0.84f, 420f)
    /** Whole screens and cards. */
    fun <T> rise(): SpringSpec<T> = make(0.84f, 340f)
    /** A menu or folder pulled out of its icon. Slow enough at first to see it let go. */
    fun <T> drip(): SpringSpec<T> = make(0.7f, 330f)
    /** The two ends of a drop, see [Flow]. */
    fun <T> front(): SpringSpec<T> = make(0.72f, 900f)
    fun <T> back(): SpringSpec<T> = make(0.78f, 260f)
    /** Home shrinking for editing. */
    fun <T> ease(): SpringSpec<T> = make(1f, 260f)

    /** Compose stops a spring 1 % short and jumps the rest. On something as wide as the screen that jump can be seen. */
    fun fine(spec: SpringSpec<Float>): SpringSpec<Float> = spring(spec.dampingRatio, spec.stiffness, 0.0004f)
}
