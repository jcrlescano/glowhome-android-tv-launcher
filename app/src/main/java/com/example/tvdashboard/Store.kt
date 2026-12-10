package com.example.tvdashboard

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** An app as Glowhome shows it. [id] is its package. [system] apps take their tile colors from the theme. */
data class App(
    val id: String,
    val name: String,
    val kind: String,
    val accent: Color,
    val bg: Color = Color.Unspecified,
    val fg: Color = Color.White,
    val badgeBg: Color = Color.White,
    val badgeFg: Color = Color.Black,
    val mark: String = "",
    val glyph: Icon? = null,
    val system: Boolean = false,
    val removable: Boolean = false,
)

enum class ThemeMode { Light, Dark, Auto }

const val GOOGLE_TV = "com.google.android.apps.tv.launcherx"
const val TV_SETTINGS = "com.android.tv.settings"
const val PLAY_STORE = "com.android.vending"
const val YOUTUBE = "com.google.android.youtube.tv"

val Blue = Color(0xFF7FA6FF)

private const val MOVIES = "Movies & series"

private fun c(rgb: Long) = Color(0xFF000000 or rgb)

/** Hand-picked colors from the design. Other apps get a color from their icon. */
private val knownApps = listOf(
    App(YOUTUBE, "YouTube", "Videos", c(0xFF3355), c(0xFF0033), badgeFg = c(0xFF0033), glyph = Icon.Play),
    App("com.google.android.youtube.tvmusic", "YouTube Music", "Music", c(0xFF3355), c(0x1A0B10), badgeBg = c(0xFF0033), badgeFg = Color.White, glyph = Icon.Note),
    App("com.netflix.ninja", "Netflix", MOVIES, c(0xE50914), c(0x141414), badgeBg = c(0xE50914), badgeFg = Color.White, mark = "N"),
    App("com.amazon.amazonvideo.livingroom", "Prime Video", MOVIES, c(0x1A98FF), c(0x1A98FF), badgeFg = c(0x0F79D0), mark = "P"),
    App("com.disney.disneyplus", "Disney+", MOVIES, c(0x18D4C6), c(0x0E2A6B), badgeBg = c(0x18D4C6), badgeFg = c(0x0E2A6B), mark = "D"),
    App("com.crunchyroll.crunchyroid", "Crunchyroll", "Anime", c(0xFF7A1F), c(0xFF6A13), badgeFg = c(0xE85A00), mark = "C"),
    App("com.apple.atve.androidtv.appletv", "Apple TV", MOVIES, c(0xB8C2D9), c(0x2A2A2E), badgeBg = c(0xF2F2F7), badgeFg = c(0x1C1C1E), mark = "tv"),
    App("com.wbd.stream", "HBO Max", MOVIES, c(0x5B45FF), c(0x3418C2), badgeFg = c(0x3418C2), mark = "M"),
    App("tv.twitch.android.app", "Twitch", "Live streams", c(0xA970FF), c(0x9146FF), badgeFg = c(0x7A2FF0), mark = "T"),
    App("com.kick.mobile", "Kick", "Live streams", c(0x53FC18), c(0x0E1210), fg = c(0x53FC18), badgeBg = c(0x53FC18), badgeFg = c(0x0E1210), mark = "K"),
    App("com.internet.tvbrowser", "Browser", "Web", c(0x3CC48A), c(0x1F7A55), badgeFg = c(0x1F7A55), mark = "B"),
)
private val knownById = knownApps.associateBy { it.id }

/** Screens that are always listed, even though the TV does not offer them as apps. */
private val builtIn = listOf(
    App(GOOGLE_TV, "Google TV", "Original home screen", Blue, mark = "G", system = true),
    App(TV_SETTINGS, "Settings", "TV settings", Blue, mark = "S", system = true),
)

/**
 * The app list and everything the user chose. It lives as long as the process, because this TV destroys
 * an activity as soon as another app covers it, and Home must not reload each time.
 */
class Store private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("dashboard", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loading: Job? = null

    /** Every app, A to Z. */
    var apps by mutableStateOf(readCache() ?: knownOnly())
        private set
    var favorites by mutableStateOf(readList("favorites"))
        private set
    var hidden by mutableStateOf(readList("hidden").toSet())
        private set
    var theme by mutableStateOf(runCatching { ThemeMode.valueOf(prefs.getString("theme", null)!!) }.getOrDefault(ThemeMode.Dark))
        private set
    var setUp by mutableStateOf(prefs.getBoolean("setUp", false))
        private set

    /** When each app was last opened from Glowhome, latest first. */
    var opened by mutableStateOf(readOpened())
        private set
    var inputNames by mutableStateOf(readMap("inputNames"))
        private set

    /** The tile that had focus on Home, for when the TV destroyed the activity in the meantime. */
    var lastFocus: String? = null

    init {
        val changes = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        context.registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED)
        refresh()
    }

    fun app(id: String) = apps.find { it.id == id }

    fun chooseTheme(mode: ThemeMode) {
        theme = mode
        prefs.edit { putString("theme", mode.name) }
    }

    fun chooseFavorites(ids: List<String>) {
        favorites = ids
        prefs.edit { putString("favorites", JSONArray(ids).toString()) }
    }

    fun addFavorite(id: String) = chooseFavorites(favorites - id + id)

    fun removeFavorite(id: String) = chooseFavorites(favorites - id)

    /** A hidden app also leaves Favorites. */
    fun setHidden(id: String, hide: Boolean) {
        hidden = if (hide) hidden + id else hidden - id
        prefs.edit { putString("hidden", JSONArray(hidden.toList()).toString()) }
        if (hide && id in favorites) removeFavorite(id)
    }

    fun finishSetUp() {
        setUp = true
        prefs.edit { putBoolean("setUp", true) }
    }

    fun recordOpened(id: String) {
        opened = (listOf(id to System.currentTimeMillis()) + opened.filter { it.first != id }).take(12)
        val json = JSONArray()
        opened.forEach { (app, at) -> json.put(JSONObject().put("id", app).put("at", at)) }
        prefs.edit { putString("opened", json.toString()) }
    }

    /** An empty [name] brings back the TV's own name. */
    fun renameInput(id: String, name: String) {
        inputNames = if (name.isBlank()) inputNames - id else inputNames + (id to name.trim())
        prefs.edit { putString("inputNames", JSONObject(inputNames).toString()) }
    }

    /** The six apps the design starts with, or as many of them as are installed. */
    fun suggestedFavorites() = knownApps.map { it.id }.filter { app(it) != null }.take(6)

    private fun refresh() {
        loading?.cancel()
        loading = scope.launch {
            val fresh = withContext(Dispatchers.Default) { load() }
            if (fresh != apps) {
                apps = fresh
                withContext(Dispatchers.IO) { writeCache(fresh) }
            }
        }
    }

    private fun installed(): Map<String, ResolveInfo> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        return context.packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .associateBy { it.activityInfo.packageName }
    }

    private fun ResolveInfo.isSystem() = activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0

    private fun List<App>.sorted() = sortedBy { it.name.lowercase() }

    /** Only for the very first start: needs no artwork, so it is ready for the first frame. */
    private fun knownOnly(): List<App> {
        val installed = installed()
        return (knownApps.filter { it.id in installed } + builtIn).sorted()
    }

    private fun load(): List<App> {
        val before = apps.associateBy { it.id }
        val builtInIds = builtIn.map { it.id }
        return (installed() - builtInIds.toSet()).map { (id, info) ->
            val removable = !info.isSystem()
            knownById[id]?.copy(removable = removable)
                ?: before[id]?.takeIf { it.name == info.loadLabel(context.packageManager).toString() }?.copy(removable = removable)
                ?: discovered(info, removable)
        }.plus(builtIn).sorted()
    }

    private fun discovered(info: ResolveInfo, removable: Boolean): App {
        val name = info.loadLabel(context.packageManager).toString()
        val mark = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
        val id = info.activityInfo.packageName
        if (!removable) return App(id, name, "System", Blue, mark = mark, system = true)
        val icon = runCatching { info.activityInfo.loadIcon(context.packageManager).toBitmap(32, 32, Bitmap.Config.ARGB_8888) }.getOrNull()
        val hsv = icon?.let { mainColor(it) } ?: floatArrayOf(220f, 0.35f, 0.5f)
        // Darken the tile until white text on it is easy to read.
        val bg = hsv.copyOf().also { it[2] = it[2].coerceAtLeast(0.2f) }
        while (ColorUtils.calculateContrast(android.graphics.Color.WHITE, android.graphics.Color.HSVToColor(bg)) < 4.5) bg[2] *= 0.92f
        val accent = hsv.copyOf().also { it[2] = it[2].coerceAtLeast(0.85f) }
        val bgColor = Color(android.graphics.Color.HSVToColor(bg))
        return App(id, name, "App", Color(android.graphics.Color.HSVToColor(accent)), bgColor, badgeFg = bgColor, mark = mark, removable = true)
    }

    private fun readCache(): List<App>? = runCatching {
        val json = JSONArray(prefs.getString("apps", null) ?: return null)
        (0 until json.length()).map { i ->
            val o = json.getJSONObject(i)
            val id = o.getString("id")
            val removable = o.getBoolean("removable")
            val bg = if (o.has("bg")) Color(o.getInt("bg")) else Color.Unspecified
            knownById[id]?.copy(removable = removable)
                ?: App(
                    id, o.getString("name"), o.getString("kind"), Color(o.getInt("accent")), bg,
                    badgeFg = bg, mark = o.getString("mark"), system = o.getBoolean("system"), removable = removable,
                )
        }
    }.getOrNull()

    private fun writeCache(apps: List<App>) {
        val json = JSONArray()
        apps.forEach {
            val o = JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind).put("accent", it.accent.toArgb())
                .put("mark", it.mark).put("system", it.system).put("removable", it.removable)
            if (!it.system) o.put("bg", it.bg.toArgb())
            json.put(o)
        }
        prefs.edit { putString("apps", json.toString()) }
    }

    private fun readList(key: String): List<String> = runCatching {
        JSONArray(prefs.getString(key, "[]")).let { a -> List(a.length()) { a.getString(it) } }
    }.getOrDefault(emptyList())

    private fun readMap(key: String): Map<String, String> = runCatching {
        JSONObject(prefs.getString(key, "{}")!!).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
    }.getOrDefault(emptyMap())

    private fun readOpened(): List<Pair<String, Long>> = runCatching {
        JSONArray(prefs.getString("opened", "[]")).let { a ->
            List(a.length()) { a.getJSONObject(it).run { getString("id") to getLong("at") } }
        }
    }.getOrDefault(emptyList())

    companion object {
        @SuppressLint("StaticFieldLeak") // Holds the application context, which lives as long as the process.
        private var instance: Store? = null

        /** Call on the main thread. */
        fun get(context: Context) = instance ?: Store(context.applicationContext).also { instance = it }
    }
}

/** The most common strong color in a 32 by 32 [icon] as hue, saturation and value, or null if it is all greys. */
private fun mainColor(icon: Bitmap): FloatArray? {
    val weight = FloatArray(12)
    val rgb = Array(12) { FloatArray(3) }
    val hsv = FloatArray(3)
    for (y in 0 until 32) for (x in 0 until 32) {
        val p = icon.getPixel(x, y)
        if (android.graphics.Color.alpha(p) < 128) continue
        android.graphics.Color.colorToHSV(p, hsv)
        if (hsv[1] < 0.25f || hsv[2] < 0.2f) continue
        val bin = ((hsv[0] + 15f) / 30f).toInt() % 12
        val w = hsv[1] * hsv[2]
        weight[bin] += w
        rgb[bin][0] += w * android.graphics.Color.red(p)
        rgb[bin][1] += w * android.graphics.Color.green(p)
        rgb[bin][2] += w * android.graphics.Color.blue(p)
    }
    val best = weight.indices.maxBy { weight[it] }
    if (weight[best] < 10f) return null
    val (r, g, b) = rgb[best].map { (it / weight[best]).toInt().coerceIn(0, 255) }
    android.graphics.Color.RGBToHSV(r, g, b, hsv)
    return hsv
}
