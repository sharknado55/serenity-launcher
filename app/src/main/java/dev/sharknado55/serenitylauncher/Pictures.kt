package dev.sharknado55.serenitylauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

// A picture on home

/** Copies of the chosen pictures, so they stay when the original is moved or deleted. */
object Photos {
    private fun folder(context: Context) = File(context.filesDir, "photos")
    fun file(context: Context, name: String) = File(folder(context), name)

    /** Keeps a copy as big as the screen needs. Returns its name, or null when it can't be read. */
    fun keep(context: Context, from: Uri): String? = runCatching {
        val most = context.resources.displayMetrics.widthPixels
        val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, from)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = most / minOf(info.size.width, info.size.height).toFloat()
            if (scale < 1f) decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
        }
        save(context, picture)
    }.getOrNull()

    fun save(context: Context, picture: Bitmap): String {
        val name = "photo-${System.currentTimeMillis()}"
        folder(context).mkdirs()
        @Suppress("DEPRECATION")
        file(context, name).outputStream().use { picture.compress(Bitmap.CompressFormat.WEBP, 90, it) }
        return name
    }

    /** Deletes the ones no widget shows any more. */
    fun tidy(context: Context, used: Set<String>) {
        folder(context).listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }
}

@Composable
fun PhotoWidget(ui: Ui, item: Item) {
    val context = LocalContext.current
    val name = calm.store.note(item.id).value
    val picture by produceState<ImageBitmap?>(null, name) {
        value = if (name.isEmpty()) null else withContext(Dispatchers.IO) {
            runCatching { ImageDecoder.decodeBitmap(ImageDecoder.createSource(Photos.file(context, name))).asImageBitmap() }.getOrNull()
        }
    }
    val shown = picture
    if (shown != null) Image(
        shown, "Your photo", Modifier.fillMaxSize().clip(if (item.has(Option.Round)) RoundedCornerShape(50) else RoundedCornerShape(WIDGET)),
        contentScale = if (item.has(Option.Whole)) ContentScale.Fit else ContentScale.Crop,
    )
    else Column(
        Modifier.fillMaxSize().tap(label = "Choose a photo") { (ui.activity as MainActivity).pickPhoto(item.id) }.padding(18.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        if (name.isEmpty()) {
            SignIcon(Sign.Photo, 26.dp, color = calm.wallpaper.accent)
            Words("Choose a photo", Type.body)
        }
    }
}

// Compass

/** Where the top of the phone points, in degrees from north. Never jumps from 359 to 0, so it can be turned smoothly. */
@Composable
private fun rememberHeading(on: Boolean): androidx.compose.runtime.FloatState {
    val context = LocalContext.current
    val heading = remember { mutableFloatStateOf(0f) }
    val life = LocalLifecycleOwner.current
    if (on) LaunchedEffect(life) {
        // The sensor costs battery, so it only runs while the page with the compass is in view.
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val sensors = context.getSystemService(SensorManager::class.java)
            val matrix = FloatArray(9)
            val angles = FloatArray(3)
            var first = true
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    SensorManager.getOrientation(matrix, angles)
                    val to = Math.toDegrees(angles[0].toDouble()).toFloat()
                    val now = heading.floatValue
                    val turn = ((to - now) % 360f + 540f) % 360f - 180f
                    // The sensor always trembles a little. Without this the page would be drawn all the time.
                    if (!first && kotlin.math.abs(turn) < 0.7f) return
                    heading.floatValue = now + turn * if (first) 1f else 0.18f
                    first = false
                }
                override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
            }
            sensors.registerListener(listener, sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR), SensorManager.SENSOR_DELAY_GAME)
            try { awaitCancellation() } finally { sensors.unregisterListener(listener) }
        }
    }
    return heading
}

private val WINDS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

@Composable
fun CompassWidget(ui: Ui, item: Item) {
    val context = LocalContext.current
    val works = remember { context.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null }
    if (!works) return Column(Modifier.fillMaxSize().padding(18.dp), Arrangement.spacedBy(10.dp)) {
        SignIcon(Sign.Compass, 26.dp, color = calm.wallpaper.accent)
        Words("This phone has no compass", Type.body)
    }
    val seen by remember(item.page) { derivedStateOf { item.id < 0 || kotlin.math.abs(ui.off(item.page)) < 0.9f && ui.drawer.value < 0.9f } }
    val heading = rememberHeading(seen)
    val degrees by remember { derivedStateOf { ((heading.floatValue % 360f + 360f) % 360f).roundToInt() % 360 } }
    val text = "$degrees° ${WINDS[(degrees + 22) / 45 % 8]}"
    val flat = item.w > item.h
    val dial = @Composable { modifier: Modifier -> Dial({ heading.floatValue }, item.has(Option.Letters), modifier) }
    val number = item.has(Option.Degrees)
    if (flat) androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
        dial(Modifier.weight(1f).fillMaxSize())
        if (number) Words(text, Type.head.copy(fontSize = if (item.h == 1) 30.sp else 38.sp), Modifier.weight(1.2f), lines = 1)
    } else Column(Modifier.fillMaxSize().padding(14.dp, 14.dp, 14.dp, 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        dial(Modifier.weight(1f).fillMaxWidth())
        if (number) Words(text, if (item.h > 2) Type.name else Type.section, lines = 1)
    }
}

@Composable
private fun Dial(heading: () -> Float, letters: Boolean, modifier: Modifier) {
    val accent = calm.wallpaper.accent
    val measurer = rememberTextMeasurer()
    val style = Type.section
    Box(modifier, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val middle = center
            // The mark at the top is where the phone points. The dial turns under it.
            drawPath(Path().apply {
                moveTo(middle.x, middle.y - r * 0.86f)
                lineTo(middle.x - r * 0.07f, middle.y - r)
                lineTo(middle.x + r * 0.07f, middle.y - r)
                close()
            }, accent)
            rotate(-heading(), middle) {
                for (i in 0 until 60) rotate(i * 6f, middle) {
                    val main = i % 5 == 0
                    drawLine(
                        Color.White.copy(alpha = if (main) 1f else 0.45f), middle - Offset(0f, r * if (main) 0.68f else 0.73f), middle - Offset(0f, r * 0.82f),
                        r * if (main) 0.035f else 0.02f, StrokeCap.Round,
                    )
                }
                // North is never left out, or it would not be a compass.
                (if (letters) listOf("N", "E", "S", "W") else listOf("N")).forEachIndexed { index, name ->
                    val letter = measurer.measure(name, style.copy(fontSize = (r * 0.27f).toSp(), color = if (index == 0) accent else Color.White))
                    rotate(index * 90f, middle) {
                        drawText(letter, topLeft = middle - Offset(letter.size.width / 2f, r * 0.5f + letter.size.height / 2f))
                    }
                }
            }
        }
    }
}
