package dev.sharknado55.serenitylauncher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sharknado55.serenitykit.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

// The forecast. This is the only part of Serenity that goes online, and only while a weather widget is on home.

/** What the sky is drawn as. */
enum class Sky { Clear, Fair, Cloudy, Fog, Rain, Snow, Storm }

/** One hour, or the weather right now. [code] is the World Meteorological Organization's number for it. */
class Hour(val time: LocalDateTime, val temp: Double, val code: Int, val day: Boolean, val rain: Int)
class Day(val date: LocalDate, val code: Int, val high: Double, val low: Double, val rain: Int)

fun skyOf(code: Int) = when (code) {
    0, 1 -> Sky.Clear
    2 -> Sky.Fair
    3 -> Sky.Cloudy
    45, 48 -> Sky.Fog
    in 71..77, 85, 86 -> Sky.Snow
    in 95..99 -> Sky.Storm
    else -> if (code in 51..82) Sky.Rain else Sky.Cloudy
}

fun wordsFor(code: Int, day: Boolean) = when (code) {
    0 -> if (day) "Sunny" else "Clear"
    1 -> if (day) "Mostly sunny" else "Mostly clear"
    2 -> "Partly cloudy"
    3 -> "Cloudy"
    45, 48 -> "Fog"
    51, 53, 55 -> "Drizzle"
    56, 57, 66, 67 -> "Freezing rain"
    61 -> "Light rain"
    63 -> "Rain"
    65 -> "Heavy rain"
    71 -> "Light snow"
    73, 77 -> "Snow"
    75 -> "Heavy snow"
    80, 81, 82 -> "Showers"
    85, 86 -> "Snow showers"
    95 -> "Thunderstorm"
    96, 97, 99 -> "Storm with hail"
    else -> "Cloudy"
}

/** Times are those of the place itself, [offset] seconds ahead of UTC. */
class Forecast(val at: Long, private val offset: Int, private val first: Hour, private val all: List<Hour>, private val week: List<Day>) {
    private fun there(now: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneOffset.ofTotalSeconds(offset))

    /** From this hour on. */
    fun hours(now: Long): List<Hour> = there(now).truncatedTo(ChronoUnit.HOURS).let { hour -> all.filter { it.time >= hour } }
        .let { if (fresh(now)) listOf(first) + it.drop(1) else it }
    /** Without a connection the forecast stands in for what was measured. Null once that has run out too. */
    fun now(now: Long): Hour? = hours(now).firstOrNull()
    private fun fresh(now: Long) = now - at < 90 * 60_000
    fun days(now: Long): List<Day> = there(now).toLocalDate().let { today -> week.filter { it.date >= today } }

    companion object {
        fun read(text: String, at: Long): Forecast {
            val data = JSONObject(text)
            val hourly = data.getJSONObject("hourly")
            val hours = hourly.getJSONArray("time").let { times ->
                List(times.length()) { i ->
                    Hour(
                        LocalDateTime.parse(times.getString(i)), hourly.getJSONArray("temperature_2m").optDouble(i), hourly.getJSONArray("weather_code").optInt(i),
                        hourly.getJSONArray("is_day").optInt(i, 1) == 1, hourly.getJSONArray("precipitation_probability").optInt(i),
                    )
                }.filter { !it.temp.isNaN() }
            }
            val daily = data.getJSONObject("daily")
            val days = daily.getJSONArray("time").let { times ->
                List(times.length()) { i ->
                    Day(
                        LocalDate.parse(times.getString(i)), daily.getJSONArray("weather_code").optInt(i), daily.getJSONArray("temperature_2m_max").optDouble(i),
                        daily.getJSONArray("temperature_2m_min").optDouble(i), daily.getJSONArray("precipitation_probability_max").optInt(i),
                    )
                }.filter { !it.high.isNaN() && !it.low.isNaN() }
            }
            val now = data.getJSONObject("current")
            return Forecast(
                at, data.optInt("utc_offset_seconds").coerceIn(-64_800, 64_800),
                Hour(LocalDateTime.parse(now.getString("time")), now.getDouble("temperature_2m"), now.getInt("weather_code"), now.optInt("is_day", 1) == 1, 0), hours, days,
            )
        }
    }
}

/** A place to show the weather of. */
class Spot(val name: String, val detail: String, val latitude: Double, val longitude: Double) {
    /** Two decimals are about a kilometre. Nobody has to know it closer than that. */
    val at get() = "%.2f|%.2f".format(Locale.US, latitude, longitude)
}

class Weather(private val context: Context, private val store: Store, private val scope: CoroutineScope) {
    var forecast by mutableStateOf<Forecast?>(null)
        private set
    /** Why there is nothing to show, or null. */
    var trouble by mutableStateOf<String?>(null)
        private set
    private var busy = false
    private var tried = 0L
    /** The last answer, with when and for where it was asked on the first line. */
    private val file = File(context.filesDir, "weather")

    init {
        scope.launch {
            val kept = withContext(Dispatchers.IO) {
                runCatching {
                    val (head, text) = file.readText().split('\n', limit = 2)
                    val (at, place) = head.split(' ', limit = 2)
                    if (place == where) Forecast.read(text, at.toLong()) else null
                }.getOrNull()
            }
            if (forecast == null) forecast = kept
        }
    }

    private val where get() = store.weatherPlace.split('|').take(2).joinToString("|")
    val placed get() = store.weatherPlace.isNotEmpty()
    val name get() = store.weatherPlace.substringAfterLast('|')

    fun show(spot: Spot, auto: Boolean = false) {
        val moved = spot.at != where
        store.weatherAuto = auto
        store.weatherPlace = "${spot.at}|${spot.name.replace('|', ' ').replace('\n', ' ')}"
        if (moved) forecast = null
        refresh(now = true)
    }

    /** Asks again after half an hour, or after two minutes when that didn't work. */
    fun refresh(now: Boolean = false) {
        val time = System.currentTimeMillis()
        if (busy || !placed && !store.weatherAuto) return
        if (!now && (time - (forecast?.at ?: 0) in 0..30 * 60_000 || time - tried in 0..2 * 60_000)) return
        busy = true
        tried = time
        scope.launch {
            try {
                if (store.weatherAuto) locate()?.let { store.weatherPlace = "${it.at}|${it.name}" }
                val place = where
                if (place.isEmpty()) { trouble = "Your phone doesn't know where it is"; return@launch }
                val (latitude, longitude) = place.split('|')
                val text = fetch(
                    "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,weather_code,is_day" +
                        "&hourly=temperature_2m,weather_code,is_day,precipitation_probability&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                        "&timezone=auto&forecast_days=7&forecast_hours=48",
                )
                val read = text?.let { runCatching { Forecast.read(it, time) }.getOrNull() }
                if (read == null) trouble = "No connection"
                else if (place == where) {
                    trouble = null
                    forecast = read
                    withContext(Dispatchers.IO) { runCatching { file.writeText("$time $place\n$text") } }
                }
            } finally { busy = false }
            // Another place was picked while this was still asking about the last one.
            if (forecast == null && trouble == null) refresh(now = true)
        }
    }

    /** Places with a name like that, or null without a connection. */
    suspend fun find(name: String): List<Spot>? {
        val text = fetch("https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(name)}&count=5&language=${Locale.getDefault().language}&format=json") ?: return null
        return runCatching {
            val list = JSONObject(text).optJSONArray("results") ?: return emptyList()
            List(list.length()) { list.getJSONObject(it) }.map {
                val parts = listOf(it.optString("admin1"), it.optString("country")).filter { part -> part.isNotEmpty() }.distinct()
                Spot(it.getString("name"), parts.joinToString(", "), it.getDouble("latitude"), it.getDouble("longitude"))
            }
        }.getOrNull()
    }

    private suspend fun fetch(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val line = URL(url).openConnection() as HttpURLConnection
            line.connectTimeout = 10_000
            line.readTimeout = 10_000
            // Android would name the phone's model here.
            line.setRequestProperty("User-Agent", "Serenity")
            try {
                if (line.responseCode == 200) line.inputStream.use { it.readBytes() }.decodeToString() else null
            } finally { line.disconnect() }
        }.getOrNull()
    }

    fun located() = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Roughly where the phone is. */
    @SuppressLint("MissingPermission")
    suspend fun locate(): Spot? {
        if (!located()) return null
        val manager = context.getSystemService(LocationManager::class.java)
        val ways = runCatching { manager.getProviders(true) }.getOrDefault(emptyList())
        val last = ways.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        val fresh = if (last != null && System.currentTimeMillis() - last.time < 60 * 60_000) last else {
            val way = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { it in ways }
            if (way == null) null else withTimeoutOrNull(20_000) {
                if (Build.VERSION.SDK_INT < 30) once(manager, way) else suspendCancellableCoroutine<Location?> { wait ->
                    val stop = CancellationSignal()
                    wait.invokeOnCancellation { stop.cancel() }
                    runCatching { manager.getCurrentLocation(way, stop, context.mainExecutor) { if (wait.isActive) wait.resume(it) } }
                        .onFailure { if (wait.isActive) wait.resume(null) }
                }
            }
        }
        return (fresh ?: last)?.let { Spot("Here", "", it.latitude, it.longitude) }
    }

    /** One fix on Android 10. The empty functions have to be there: it calls them, and has no defaults for them. */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    private suspend fun once(manager: LocationManager, way: String) = suspendCancellableCoroutine<Location?> { wait ->
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) { if (wait.isActive) wait.resume(location) }
            override fun onProviderDisabled(provider: String) { if (wait.isActive) wait.resume(null) }
            override fun onProviderEnabled(provider: String) {}
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        wait.invokeOnCancellation { manager.removeUpdates(listener) }
        runCatching { manager.requestSingleUpdate(way, listener, Looper.getMainLooper()) }
            .onFailure { if (wait.isActive) wait.resume(null) }
    }
}

// Drawing it

private val sunny = listOf(Color(0xFFFFE53B), Color(0xFFFFB300))
private val moonlit = listOf(Color(0xFFF4F5FF), Color(0xFFC3CAE8))
private val cloudy = listOf(Color.White, Color(0xFFD3DCEE))
private val wet = Color(0xFF6CB8FF)

private fun circle(x: Float, y: Float, r: Float) = Path().apply { addOval(Rect(Offset(x, y), r)) }
private val cloud by lazy { circle(8f, 14.2f, 4.3f).with(circle(13.2f, 11.4f, 5.6f)).with(circle(18f, 14.7f, 3.8f)).with(round(Rect(6f, 13f, 19.5f, 18.5f), 2f)) }
private val moon by lazy { Path().also { it.op(circle(11.2f, 12.6f, 8f), circle(16.6f, 9f, 7f), PathOperation.Difference) } }
private val bolt by lazy { Path().apply { moveTo(13.4f, 13.4f); lineTo(8.8f, 19.4f); lineTo(12f, 19.4f); lineTo(10.6f, 23.6f); lineTo(15.8f, 17.4f); lineTo(12.6f, 17.4f); close() } }

/** The sky as a picture, 24 units wide. With a [tint] everything is drawn in that one colour. */
private fun DrawScope.sky(sky: Sky, day: Boolean, tint: Color?) {
    val light = if (tint == null) if (day) sunny else moonlit else listOf(lerp(tint, Color.White, 0.25f), tint)
    val grey = if (tint == null) cloudy else listOf(lerp(tint, Color.White, 0.85f), lerp(tint, Color.White, 0.6f))
    val drops = tint ?: wet
    fun body(small: Boolean) {
        fun draw() = drawPath(if (day) circle(12f, 12f, 8f) else moon, Brush.linearGradient(light, Offset(5f, 4f), Offset(19f, 20f)))
        if (small) withTransform({ translate(5.4f, -2.6f); scale(0.76f, 0.76f, Offset(12f, 12f)) }) { draw() } else draw()
    }
    fun cloud(up: Float) = withTransform({ translate(0f, -up) }) { drawPath(cloud, Brush.verticalGradient(grey, 6f, 18.5f)) }
    fun streak(x: Float, y: Float, long: Float) = drawLine(drops, Offset(x, y), Offset(x - long * 0.35f, y + long), 1.7f, StrokeCap.Round)
    when (sky) {
        Sky.Clear -> body(small = false)
        Sky.Fair -> { body(small = true); withTransform({ translate(-1.6f, 1.4f) }) { cloud(0f) } }
        Sky.Cloudy -> cloud(0f)
        Sky.Fog -> {
            cloud(3.6f)
            for ((i, y) in listOf(17.8f, 21.2f).withIndex()) drawLine(grey[1], Offset(4.5f + i * 2, y), Offset(19.5f - (1 - i) * 1.5f, y), 1.7f, StrokeCap.Round, alpha = 0.8f)
        }
        Sky.Rain -> { cloud(3.6f); streak(8.6f, 17.6f, 3.4f); streak(13f, 18.6f, 3.4f); streak(17.4f, 17.6f, 3.4f) }
        Sky.Snow -> {
            cloud(3.6f)
            for (at in listOf(Offset(7.6f, 18.4f), Offset(12.4f, 20.4f), Offset(17f, 18.4f))) drawCircle(if (tint == null) Color.White else tint, 1.35f, at)
        }
        Sky.Storm -> { cloud(3.6f); drawPath(bolt, if (tint == null) Brush.linearGradient(sunny, Offset(9f, 13f), Offset(15f, 23f)) else Brush.linearGradient(listOf(tint, tint))) }
    }
}

@Composable
fun SkyIcon(code: Int, day: Boolean, size: Dp, tint: Color?, modifier: Modifier = Modifier) = Canvas(modifier.size(size)) {
    scale(this.size.width / 24f, Offset.Zero) { sky(skyOf(code), day, tint) }
}

fun degrees(celsius: Double) = "${(if (calm.store.weatherFahrenheit) celsius * 9 / 5 + 32 else celsius).roundToInt()}°"

// The widget

/** Shown in the widget picker, where nothing may go online yet. */
private fun sample(now: Long): Forecast {
    val hour = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneOffset.UTC).truncatedTo(ChronoUnit.HOURS)
    val hours = List(24) { Hour(hour.plusHours(it.toLong()), listOf(21.0, 22.0, 22.0, 21.0, 19.0, 18.0)[it % 6], listOf(2, 2, 0, 0, 61, 3)[it % 6], true, 20) }
    val days = List(7) { Day(hour.toLocalDate().plusDays(it.toLong()), listOf(2, 0, 61)[it % 3], 24.0 - it, 14.0 - it, 20) }
    return Forecast(now, 0, hours[0], hours, days)
}

private const val TINT = "accent"

@Composable
fun WeatherWidget(ui: Ui, item: Item) {
    val time = rememberMinute()
    val real = item.id > 0
    val weather = calm.weather
    if (real) LaunchedEffect(time) { weather.refresh() }
    val forecast = if (real) weather.forecast else remember { sample(time) }
    val now = forecast?.now(time)
    val tint = if (calm.store.note(item.id).value == TINT) calm.wallpaper.accent else null
    val (wide, tall) = with(LocalDensity.current) { ui.grid.size(item).let { it.width.toDp().value to it.height.toDp().value } }
    val rain = item.has(Option.Rain)
    val label = if (now == null) "Weather" else "Weather, ${degrees(now.temp)}, ${wordsFor(now.code, now.day)}"
    Box(Modifier.fillMaxSize().tap(label = label) { ui.sheet = if (now != null) Sheet.Sky(item.id) else Sheet.Widget(item.id) }.clipToBounds()) {
        if (now == null) return@Box Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            SkyIcon(2, true, if (item.h == 1) 36.dp else 44.dp, tint)
            if (item.w > 1) Words(if (!weather.placed && !calm.store.weatherAuto) "Tap to choose a city" else weather.trouble ?: "Looking outside", Type.body, Modifier.weight(1f), lines = 3)
        }
        val today = forecast.days(time).firstOrNull()
        if (item.h == 1) return@Box Row(Modifier.fillMaxSize().padding(horizontal = if (item.w > 1) 18.dp else 8.dp), Arrangement.spacedBy(12.dp, if (item.w > 1) Alignment.Start else Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (item.w > 1) SkyIcon(now.code, now.day, 44.dp, tint)
            Words(degrees(now.temp), Type.head.copy(fontSize = if (item.w > 1) 36.sp else 30.sp), lines = 1)
            if (item.w > 2) Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Words(wordsFor(now.code, now.day), Type.body, lines = 1)
                today?.let { Range(it, item.w > 3 && rain) }
            }
        }
        if (item.w < 3) return@Box Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SkyIcon(now.code, now.day, minOf(56f, wide * 0.36f).dp, tint)
                Spacer(Modifier.weight(1f))
                if (item.w > 1) Words(degrees(now.temp), Type.head.copy(fontSize = 44.sp), lines = 1)
            }
            Spacer(Modifier.weight(1f))
            if (item.w == 1) Words(degrees(now.temp), Type.section, lines = 1) else {
                Words(wordsFor(now.code, now.day), Type.body, lines = 1)
                today?.let { Range(it, false, Modifier.padding(top = 4.dp)) }
                val rest = tall - 32 - 56 - 60
                if (rest > 60 && item.has(Option.Week)) for (day in forecast.days(time).drop(1).take((rest / 34).toInt())) DayRow(day, tint, Modifier.height(34.dp), short = true)
            }
        }
        Column(Modifier.fillMaxSize().padding(18.dp, 0.dp)) {
            var left = tall - HEAD
            // Alone it sits in the middle.
            val alone = !item.has(Option.Hours) && !item.has(Option.Week)
            Head(now, today, tint, Modifier.height((if (alone) tall else minOf(HEAD, tall)).dp), rain)
            if (left >= HOURS + 6 && item.has(Option.Hours)) {
                left -= HOURS + 6
                Hours(forecast.hours(time).take(((wide - 36) / 50).toInt()), tint, Modifier.height(HOURS.dp).fillMaxWidth())
            }
            // Whole days only, spread over what is left.
            val days = if (!item.has(Option.Week)) emptyList() else forecast.days(time).drop(1).take(((left - 8) / 38).toInt().coerceAtLeast(0))
            if (days.isNotEmpty()) Column(Modifier.weight(1f).padding(top = 4.dp, bottom = 10.dp), Arrangement.SpaceEvenly) {
                for (day in days) DayRow(day, tint, Modifier.heightIn(min = 32.dp), rain = rain)
            }
        }
    }
}

/** The heights of the parts, in dp. */
private const val HEAD = 100f
private const val HOURS = 86f

@Composable
private fun Head(now: Hour, today: Day?, tint: Color?, modifier: Modifier, rain: Boolean = true) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    SkyIcon(now.code, now.day, 62.dp, tint)
    Words(degrees(now.temp), Type.head.copy(fontSize = 52.sp), lines = 1)
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp), Alignment.End) {
        Words(wordsFor(now.code, now.day), Type.body, align = TextAlign.End, lines = 2)
        today?.let { Range(it, rain) }
    }
}

/** Highest and lowest, and how likely rain is. */
@Composable
private fun Range(day: Day, rain: Boolean, modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    if (rain) Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        SignIcon(Sign.Drop, 13.dp, color = Ink.soft)
        Words("${day.rain}%", Type.small, color = Ink.soft, lines = 1)
    }
    Words(degrees(day.high), Type.small.copy(fontWeight = FontWeight(600)), lines = 1)
    Words(degrees(day.low), Type.small, color = Ink.soft, lines = 1)
}

@Composable
private fun clockHour() = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h a"

@Composable
private fun Hours(hours: List<Hour>, tint: Color?, modifier: Modifier, wide: Dp? = null) {
    val clock = clockHour()
    Row(modifier) {
        hours.forEachIndexed { index, hour ->
            Column(
                if (wide != null) Modifier.width(wide) else Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
            ) {
                Words(if (index == 0) "Now" else hour.time.say(clock), Type.small, color = Ink.soft, lines = 1)
                SkyIcon(hour.code, hour.day, 27.dp, tint)
                Words(degrees(hour.temp), Type.body, lines = 1)
            }
        }
    }
}

@Composable
private fun DayRow(day: Day, tint: Color?, modifier: Modifier, short: Boolean = false, today: Boolean = false, rain: Boolean = true) =
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(if (short) 6.dp else 12.dp), Alignment.CenterVertically) {
        SkyIcon(day.code, true, 26.dp, tint)
        val name = day.date.format(DateTimeFormatter.ofPattern(if (short) "EEE" else "EEEE"))
        Words(if (today) "Today" else name, Type.body, Modifier.weight(1f), lines = 1)
        if (!short && rain && day.rain >= 10) Words("${day.rain}%", Type.small, color = if (tint != null) lerp(tint, Color.White, 0.4f) else wet, lines = 1)
        Words(degrees(day.high), Type.body, Modifier.width(if (short) 32.dp else 38.dp), align = TextAlign.End, lines = 1)
        if (!short) Words(degrees(day.low), Type.body, Modifier.width(38.dp), Ink.soft, TextAlign.End, 1)
    }

// The whole forecast

@Composable
fun ColumnScope.SkyPage(ui: Ui, id: Int) {
    val time = rememberMinute()
    val weather = calm.weather
    LaunchedEffect(time) { weather.refresh() }
    val forecast = weather.forecast
    val now = forecast?.now(time)
    val tint = if (calm.store.note(id).value == TINT) calm.wallpaper.accent else null
    if (now == null) Words(weather.trouble ?: "Looking outside", Type.body, Modifier.padding(12.dp), Ink.soft) else {
        val days = forecast.days(time)
        Column(Modifier.fillMaxWidth().glass(32.dp).padding(18.dp, 6.dp)) { Head(now, days.firstOrNull(), tint, Modifier.height(HEAD.dp)) }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().glass(32.dp).padding(vertical = 18.dp)) {
            Hours(forecast.hours(time).take(24), tint, Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp), wide = 60.dp)
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().glass(32.dp).padding(18.dp, 8.dp)) {
            for (day in days) DayRow(day, tint, Modifier.heightIn(min = 50.dp), today = day === days.first())
        }
        if (weather.trouble != null) Words("${weather.trouble}. This is the last forecast that came through.", Type.small, Modifier.padding(12.dp, 12.dp, 12.dp, 0.dp), Ink.soft)
    }
    Spacer(Modifier.height(12.dp))
    Group { Link(Sign.Settings, "City and look", if (calm.store.weatherAuto) "Where your phone is" else weather.name) { ui.sheet = Sheet.Widget(id) } }
    Sources(ui)
}

/** Open-Meteo and GeoNames give their data away for being named next to it. */
@Composable
private fun Sources(ui: Ui) = Column(Modifier.padding(12.dp, 4.dp)) {
    for ((text, link) in listOf("Weather data by Open-Meteo.com" to "https://open-meteo.com/", "City names from GeoNames" to "https://www.geonames.org/"))
        Box(Modifier.tap { ui.start(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }.heightIn(min = 40.dp), Alignment.CenterStart) { Words(text, Type.small, color = Ink.soft) }
}

// What the widget can change

@Composable
fun ColumnScope.WeatherEditor(ui: Ui, item: Item) {
    val store = calm.store
    val weather = calm.weather
    var typed by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Spot>?>(emptyList()) }
    var asked by remember { mutableStateOf("") }
    LaunchedEffect(typed) {
        val name = typed.trim()
        if (name.length < 2) { found = emptyList(); asked = ""; return@LaunchedEffect }
        delay(450)
        found = weather.find(name)
        asked = name
    }
    Words(
        if (store.weatherAuto) "Showing the weather where your phone is." else if (weather.placed) "Showing ${weather.name}." else "Where do you want the weather of?",
        Type.body, Modifier.padding(12.dp, 0.dp, 12.dp, 16.dp), Ink.soft,
    )
    Field(typed, "Type a city") { typed = it.take(60) }
    val spots = found
    if (asked.isNotEmpty() && typed.isNotBlank()) {
        Spacer(Modifier.height(12.dp))
        if (spots.isNullOrEmpty()) Words(if (spots == null) "No connection. Try again in a moment." else "No city by that name", Type.body, Modifier.padding(horizontal = 12.dp), Ink.soft)
        else Group { for (spot in spots) Link(Sign.Pin, spot.name, spot.detail) { weather.show(spot); typed = ""; ui.buzz() } }
    }
    Spacer(Modifier.height(12.dp))
    if (!store.weatherAuto) Pill("Use my location", Modifier.fillMaxWidth()) { (ui.activity as MainActivity).askLocation() }
    Section("Look")
    Group {
        Choice(listOf("Celsius", "Fahrenheit"), if (store.weatherFahrenheit) 1 else 0) { store.weatherFahrenheit = it == 1 }
        Toggle("Accent colour", "Draws the weather in your accent instead of its own colours", store.note(item.id).value == TINT) { store.setNote(item.id, if (it) TINT else "") }
        Show(item, Option.Hours, "Next hours", "When there is room for them")
        Show(item, Option.Week, "Next days", "When there is room for them")
        Show(item, Option.Rain, "Chance of rain")
    }
    Words(
        "This is the only thing Serenity goes online for. Open-Meteo gets the city you type and the place, rounded to about a kilometre. Nothing else is sent.",
        Type.small, Modifier.padding(12.dp, 16.dp, 12.dp, 4.dp), Ink.soft,
    )
    Sources(ui)
}
