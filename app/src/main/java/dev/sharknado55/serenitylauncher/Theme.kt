package dev.sharknado55.serenitylauncher

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import dev.sharknado55.serenitykit.*
import java.io.File

/** What Serenity adds to the look of the kit: its fonts, the words on home, and the colours of icons. */

/** The fonts that come with the app. [note] says what one is good for. */
enum class Lettering(val title: String, val file: Int, val note: String = "") {
    Flex("Google Sans Flex", dev.sharknado55.serenitykit.R.font.google_sans_flex, "The default"),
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

    /** [own] is the name of the user's file, which changes with every new file. */
    fun of(name: String, own: String): FontFamily = made.getOrPut(if (name == Lettering.OWN) "own:$own" else name) {
        val file = if (name == Lettering.OWN) File(calm.fonts, own).takeIf { own.isNotEmpty() && it.exists() } else null
        val font = Lettering.entries.firstOrNull { it.name == name } ?: Lettering.Flex
        if (file != null) FontFiles.read(file) else if (font == Lettering.Flex) FontFiles.flex else FontFiles.shipped(font.file)
    }
}

/** The choices in the settings, as the kit asks for them. */
class Chosen(private val store: Store, private val wallpaper: Wallpaper) : Look {
    override val glass get() = store.glass
    override val liquid get() = store.liquid
    override val frost get() = wallpaper.frost
    override val clear get() = wallpaper.clear
    override val accent get() = wallpaper.accent
    override val strength get() = store.strength
    override val bend get() = store.bend
    override val rim get() = store.rim
    override val vivid get() = store.vivid
    override val split get() = store.split
    override val shine get() = store.shine
    override val milk get() = store.milk
    override val font get() = Families.of(store.font, store.ownFont)
    override val weight get() = store.weight
    override val textSize get() = store.textSize
    override val speed get() = store.speed
}

/** The text styles only home has. */
private class HomeType(letters: Letters, numbers: Letters) {
    val clock = numbers.type(128, 700, -0.045, 0.86)
    val clockTall = numbers.type(158, 600, -0.045, 0.84)
    val now = letters.type(47, 700, -0.03, 1.02)
}

private val homeType by derivedStateOf {
    val store = calm.store
    HomeType(
        Letters(Families.of(store.font, store.ownFont), store.weight, store.textSize / 100f),
        // The size setting is for reading, so clocks leave it out.
        Letters(Families.of(store.clockFont.ifEmpty { store.font }, store.ownFont), store.weight, 1f),
    )
}

val Type.clock get() = homeType.clock
val Type.clockTall get() = homeType.clockTall
val Type.now get() = homeType.now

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
