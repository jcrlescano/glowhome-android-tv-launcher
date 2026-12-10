package com.example.tvdashboard

import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import java.util.Locale

/** What the big title says: the thing that has focus, and what OK does to it. [art] is the app whose picture to show. */
data class Hero(val name: String, val kind: String, val accent: Color, val action: String = "Open", val options: Boolean = false, val art: String? = null)

private class TopButton(val name: String, val icon: Icon, val hint: String, val run: (Ui) -> Unit)

private val topButtons = listOf(
    TopButton("Search", Icon.Search, "Find an app or video") { it.show(Page.Search) },
    TopButton("Voice", Icon.Mic, "Talk to Google") { it.host.start("Voice", Intent(Intent.ACTION_ASSIST)) },
    TopButton("Google TV", Icon.Tv, "Go to the original home screen") { it.host.open(GOOGLE_TV) },
    TopButton("Google Play", Icon.Bag, "Get new apps") { it.host.open(PLAY_STORE) },
    TopButton("Inputs", Icon.Input, "Switch to a connected device") { it.show(Page.Inputs) },
    TopButton("Quick settings", Icon.Sliders, "Open") { it.show(Sheet.Quick) },
)

const val ALL_APPS = "all"
private const val TOP = "top:"
private const val CONTINUE = "continue:"
private val TILE_WIDTH = (864.dp - 14.dp * 6) / 7

/** A tile in Continue watching. [title] is null when the app has not shared one. [live] means it can go on from here. */
private data class Resume(val app: App, val state: String, val title: String?, val progress: Float?, val live: Boolean)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Home(ui: Ui) {
    val store = ui.store
    val look = LocalLook.current
    val favorites = store.favorites.mapNotNull { store.app(it) }
    val resume = resumeTiles(ui)
    val spots = ui.home
    val firstFavorite = favorites.firstOrNull()?.id ?: ALL_APPS
    SideEffect { spots.first = firstFavorite }

    Column(
        Modifier
            .fillMaxSize()
            // Stays ready under a full page, but costs nothing to draw there.
            .drawWithContent { if (ui.page == null && !ui.saver && store.setUp) drawContent() }
            .padding(top = 28.dp, bottom = 32.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(32.dp).padding(horizontal = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            ClockLine(ui)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val down = spots.of(resume.firstOrNull()?.let { CONTINUE + it.app.id } ?: firstFavorite)
                topButtons.forEach { b -> RoundButton(b, ui, down) }
            }
        }
        Spacer(Modifier.height(19.dp))
        Row(Modifier.padding(horizontal = 48.dp), Arrangement.spacedBy(32.dp)) {
            HeroText(ui, Modifier.weight(1f))
            ui.hero.art?.let { store.art[it] }?.let { Preview(it) }
        }
        Spacer(Modifier.weight(1f))
        if (resume.isNotEmpty()) {
            SectionLine("Continue watching", "From apps that share what’s playing")
            Spacer(Modifier.height(8.dp))
            Row(Modifier.padding(horizontal = 48.dp), Arrangement.spacedBy(14.dp)) {
                resume.forEach { r -> key(r.app.id) { ResumeTile(r, ui, Modifier.weight(1f)) } }
                repeat(4 - resume.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(17.dp))
        }
        SectionLine("Favorites", "Hold OK on an app to move or remove it")
        Spacer(Modifier.height(8.dp))
        val up = if (resume.isEmpty()) Modifier.focusProperties { this.up = spots.of(TOP + "Search") } else Modifier
        val density = LocalDensity.current
        val edge = remember(density) { EdgeSpec(with(density) { 48.dp.toPx() }) }
        CompositionLocalProvider(LocalBringIntoViewSpec provides edge) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 48.dp), Arrangement.spacedBy(14.dp)) {
                if (favorites.isEmpty()) {
                    Row(
                        Modifier.width(TILE_WIDTH * 6 + 14.dp * 5).height(78.dp).dashed(look.line, 12.dp),
                        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
                    ) {
                        Glyph(Icon.Star, 15.dp, look.sub)
                        Label("No favorites yet. Open All apps and hold OK on an app to add it here.", 13.sp, color = look.sub)
                    }
                }
                favorites.forEach { app ->
                    key(app.id) {
                        AppTile(
                            app, spots, 78.dp, up.width(TILE_WIDTH), badge = 24.dp, name = 11.sp,
                            onHold = { ui.show(Sheet.Options(app.id)) },
                            onFocus = { ui.hero = Hero(app.name, app.kind, app.accent, options = true) },
                        ) { ui.host.open(app.id) }
                    }
                }
                AppTile(
                    allApps, spots, 78.dp, up.width(TILE_WIDTH), badge = 24.dp, name = 11.sp,
                    onFocus = { ui.hero = Hero("All apps", "Everything on this TV", Blue) },
                ) { ui.show(Page.AllApps) }
            }
        }
    }
}

private val allApps = App(ALL_APPS, "All apps", "", Blue, mark = "+", system = true)

@Composable
private fun resumeTiles(ui: Ui): List<Resume> {
    val store = ui.store
    val shown = { id: String -> store.app(id)?.takeIf { !it.system && id !in store.hidden } }
    val live = ui.playing.orEmpty().mapNotNull { p ->
        shown(p.app)?.let { Resume(it, if (p.playing) "Playing now" else "Paused", p.title, p.progress, live = true) }
    }
    val today = dayNumber(ui.now)
    fun day(at: Long) = when (val days = today - dayNumber(at)) {
        in Long.MIN_VALUE..0L -> "today"
        1L -> "yesterday"
        else -> "$days days ago"
    }
    val watched = store.watched.associateBy { it.app }
    val times = (store.opened + store.watched.map { it.app to it.at }).groupBy({ it.first }, { it.second }).mapValues { it.value.max() }
    val recent = times.entries.sortedByDescending { it.value }.mapNotNull { (id, at) ->
        if (today - dayNumber(at) > 6 || live.any { it.app.id == id }) return@mapNotNull null
        val app = shown(id) ?: return@mapNotNull null
        val last = watched[id]
        if (last != null) Resume(app, "Watched ${day(last.at)}", last.title, last.progress, live = false)
        else Resume(app, "Opened ${day(at)}", null, null, live = false)
    }
    return (live + recent).take(4)
}

private fun dayNumber(time: Long) = Calendar.getInstance().run {
    timeInMillis = time
    (time + get(Calendar.ZONE_OFFSET) + get(Calendar.DST_OFFSET)) / 86_400_000L
}

@Composable
private fun SectionLine(title: String, note: String) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), Arrangement.SpaceBetween) {
        Label(title, 13.sp, Modifier.alignByBaseline(), weight = 600, color = look.sub)
        Label(note, 10.sp, Modifier.alignByBaseline(), weight = 400, color = look.muted)
    }
}

/** "9:41", in the TV's own 12 or 24 hour style. */
@Composable
fun clock(now: Long): String {
    val context = LocalContext.current
    return DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", now).toString()
}

fun longDate(time: Long): String = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEMMMMd"), time).toString()

@Composable
private fun ClockLine(ui: Ui) {
    val hour = Calendar.getInstance().apply { timeInMillis = ui.now }.get(Calendar.HOUR_OF_DAY)
    val greeting = if (hour < 12) "Good morning" else if (hour < 18) "Good afternoon" else "Good evening"
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Title(clock(ui.now), 26.sp, Modifier.alignByBaseline(), weight = 600, spacing = (-0.5).sp)
        Label("$greeting · ${longDate(ui.now)}", 13.sp, Modifier.alignByBaseline(), color = LocalLook.current.sub)
    }
}

@Composable
private fun HeroText(ui: Ui, modifier: Modifier) {
    val look = LocalLook.current
    val hero = ui.hero
    Column(modifier, Arrangement.spacedBy(7.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(hero.accent)
            Label(hero.kind.uppercase(), 11.sp, weight = 600, color = look.sub, spacing = 1.5.sp)
        }
        // Video titles are long.
        if (hero.name.length <= 18) Title(hero.name, 52.sp, weight = 800, spacing = (-1.5).sp)
        else Title(hero.name, 32.sp, weight = 800, spacing = (-0.8).sp, maxLines = 2)
        Row(Modifier.padding(top = 3.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                KeyCap("OK", filled = true)
                Label(hero.action, 12.sp, weight = 400, color = look.sub)
            }
            if (hero.options) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    KeyCap("Hold OK")
                    Label("Options", 12.sp, weight = 400, color = look.sub)
                }
            }
        }
    }
}

/** The picture an app shares for a video. */
@Composable
private fun Preview(art: ImageBitmap) {
    Image(
        art, null,
        Modifier.padding(top = 4.dp).height(135.dp).aspectRatio((art.width / art.height.toFloat()).coerceIn(0.7f, 1.78f)).clip(RoundedCornerShape(14.dp)),
        contentScale = ContentScale.Crop,
    )
}

/** A small light. */
@Composable
fun Dot(color: Color, glow: Boolean = true) {
    Box(
        Modifier.size(7.dp).drawBehind {
            if (glow) {
                drawCircle(
                    androidx.compose.ui.graphics.Brush.radialGradient(listOf(color.copy(alpha = 0.7f), color.copy(alpha = 0f)), radius = size.width * 1.6f),
                    radius = size.width * 1.6f,
                )
            }
        }.background(color, CircleShape),
    )
}

/** An icon whose label slides out only while it has focus. */
@Composable
private fun RoundButton(button: TopButton, ui: Ui, down: FocusRequester) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    val color = if (on) look.inverseText else look.text
    Row(
        Modifier
            .focusProperties { this.down = down }
            .press(
                ui.home, TOP + button.name, button.name,
                onFocus = {
                    on = it
                    if (it) ui.hero = Hero(button.name, "Top bar", Blue, button.hint)
                },
            ) { button.run(ui) }
            .height(32.dp)
            .widthIn(min = 32.dp)
            .background(if (on) look.inverse else look.glass2, RoundedCornerShape(16.dp))
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(button.icon, 14.dp, color)
        AnimatedVisibility(on, enter = expandHorizontally(tween(180)) + fadeIn(tween(180)), exit = shrinkHorizontally(tween(180)) + fadeOut(tween(120))) {
            Label(button.name, 11.sp, Modifier.padding(start = 6.dp), weight = 600, color = color)
        }
    }
}

private fun Resume.hero() = if (title == null) Hero(app.name, app.kind, app.accent, options = true)
else Hero(title, "${app.name} · $state", app.accent, if (live) "Resume" else "Open ${app.name}", options = true, art = app.id)

@Composable
private fun ResumeTile(item: Resume, ui: Ui, modifier: Modifier) {
    val look = LocalLook.current
    val app = item.app
    var on by remember { mutableStateOf(false) }
    // What is playing can change while this has focus.
    LaunchedEffect(item) { if (on) ui.hero = item.hero() }
    Row(
        modifier
            .focusProperties { up = ui.home.of(TOP + "Search") }
            .lit(on, app.accent, 11.dp, grow = 1.05f, glow = 0.35f)
            .press(
                ui.home, CONTINUE + app.id, "${app.name}, ${item.state}, ${item.title.orEmpty()}",
                onHold = { ui.show(Sheet.Options(app.id)) },
                onFocus = {
                    on = it
                    if (it) ui.hero = item.hero()
                },
            ) { ui.host.resume(app.id, item.title) }
            .height(64.dp)
            .background(look.glass, RoundedCornerShape(11.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) {
        val art = ui.store.art[app.id]?.takeIf { item.title != null }
        if (art != null) Image(art, null, Modifier.size(64.dp, 44.dp).clip(RoundedCornerShape(7.dp)), contentScale = ContentScale.Crop)
        else Badge(app, 36.dp, 9.dp, app.bg, app.fg)
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
            Label("${app.name} · ${item.state.substringAfter("Opened ").substringAfter("Watched ").replaceFirstChar { it.uppercase() }}", 9.5.sp, weight = 600, color = look.muted)
            Label(item.title ?: "Open ${app.name}", 12.sp, weight = 700)
            item.progress?.let { Bar(it, app.accent, look.glass2) }
        }
    }
}

@Composable
private fun Bar(progress: Float, color: Color, track: Color) {
    Box(
        Modifier.padding(top = 2.dp).fillMaxWidth().height(2.5.dp).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(track, cornerRadius = r)
            drawRoundRect(color, size = Size(size.width * progress, size.height), cornerRadius = r)
        },
    )
}

/** Shown after five idle minutes on Home, and by [GlowDream] everywhere else. Moves a little every minute, so nothing stays in one place. */
@Composable
fun Screensaver(store: Store, now: Long, playing: List<Playing>?, accent: Color) {
    val look = LocalLook.current
    val step = (now / 60_000 % 8).toInt()
    val paused = playing.orEmpty().firstOrNull { store.app(it.app) != null }
    Column(
        Modifier.fillMaxSize().padding(start = (60 + step * 6).dp, bottom = (48 + (step % 4) * 8).dp),
        Arrangement.spacedBy(5.dp, Alignment.Bottom),
    ) {
        Title(clock(now), 140.sp, weight = 600, spacing = (-5).sp)
        Label(longDate(now), 20.sp, color = look.sub)
        Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            val app = paused?.let { store.app(it.app) }
            Dot(app?.accent ?: accent)
            val state = app?.let { (if (paused.playing) "Playing on " else "Paused on ") + it.name + " · press" } ?: "Press"
            Label("$state any button to return", 12.sp, weight = 400, color = look.sub)
        }
    }
}
