package com.example.tvdashboard

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

@Composable
private fun PageFrame(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().keepFocus().padding(top = 28.dp, bottom = 32.dp), content = content)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WithEdge(edge: Dp, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val spec = remember(density, edge) { EdgeSpec(with(density) { edge.toPx() }) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** Rows of equal tiles that scroll when there are more than fit. */
@Composable
private fun <T> Grid(items: List<T>, columns: Int, gap: Dp, modifier: Modifier, side: Dp, id: (T) -> String, tile: @Composable (T, Modifier) -> Unit) {
    WithEdge(22.dp) {
        Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = side, vertical = 20.dp), Arrangement.spacedBy(gap)) {
            items.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { item -> key(id(item)) { tile(item, Modifier.weight(1f)) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
fun AllAppsPage(ui: Ui) {
    val store = ui.store
    val look = LocalLook.current
    var showHidden by remember { mutableStateOf(false) }
    val hidden = store.apps.count { it.id in store.hidden }
    val list = store.apps.filter { showHidden || it.id !in store.hidden }
    PageFrame {
        Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Title("All apps", 32.sp, Modifier.alignByBaseline(), weight = 800, spacing = (-1).sp)
                Label("${list.size} apps · A–Z", 12.sp, Modifier.alignByBaseline(), weight = 400, color = look.sub)
            }
            if (hidden > 0) {
                Pill("$hidden hidden · ${if (showHidden) "Hide" else "Show"}", ui.pageSpots, "hidden", 28.dp, size = 11.sp, side = 14.dp, selected = false) { showHidden = !showHidden }
            }
        }
        Grid(list, 6, 14.dp, Modifier.weight(1f), 48.dp, { it.id }) { app, modifier ->
            AppTile(
                app, ui.pageSpots, 84.dp, modifier, dim = if (app.id in store.hidden) 0.5f else 1f,
                id = if (app == list.first()) FIRST else app.id,
                onHold = { ui.show(Sheet.Options(app.id)) }, onFocus = { ui.accent = app.accent },
            ) { ui.host.open(app.id) }
        }
        Hints("OK" to "Open", "Hold OK" to "Add to favorites, hide, uninstall", "Back" to "Home")
    }
}

/** An HDMI port. [signal] is null when the TV does not know. [device] is the name the connected device reports, if any. */
data class Port(val id: String, val number: Int, val signal: Boolean?, val device: String?)

/** This TV (Xiaomi MiTV-MZTU0) calls HDMI 1 "HW2", HDMI 2 "HW3" and HDMI 3 "HW4". */
private val portIds = (1..3).map { "com.mediatek.tis/.HdmiInputService/HW${it + 1}" }

private fun Context.ports(): List<Port> {
    val tv = getSystemService(TvInputManager::class.java)
    val inputs = runCatching { tv?.tvInputList.orEmpty() }.getOrDefault(emptyList())
    return portIds.mapIndexed { i, id ->
        val state = runCatching { tv?.getInputState(id) }.getOrNull()
        val device = inputs.find { it.parentId == id && it.type == TvInputInfo.TYPE_HDMI }?.loadLabel(this)?.toString()
        // Android also reports "standby" for a port it knows nothing about, so that is not a sign of a device.
        val signal = when (state) {
            TvInputManager.INPUT_STATE_CONNECTED -> true
            TvInputManager.INPUT_STATE_DISCONNECTED -> false
            else -> null
        }
        Port(id, i + 1, signal, device)
    }
}

@Composable
fun InputsPage(ui: Ui) {
    val look = LocalLook.current
    val context = LocalContext.current
    var ports by remember { mutableStateOf(context.ports()) }
    DisposableEffect(Unit) {
        val tv = context.getSystemService(TvInputManager::class.java)
        val callback = object : TvInputManager.TvInputCallback() {
            override fun onInputStateChanged(inputId: String, state: Int) { ports = context.ports() }
            override fun onInputAdded(inputId: String) { ports = context.ports() }
            override fun onInputRemoved(inputId: String) { ports = context.ports() }
        }
        tv?.registerCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { tv?.unregisterCallback(callback) }
    }
    LaunchedEffect(Unit) { ui.accent = Blue }
    PageFrame {
        Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Title("Inputs", 32.sp, weight = 800, spacing = (-1).sp)
                Label("Switch to a device plugged into your TV. Hold OK to rename it.", 13.sp, weight = 400, color = look.sub)
            }
            Pill("All sources", ui.pageSpots, "sources", 32.dp, selected = false) { ui.host.start("All sources", Intent("com.android.tv.action.VIEW_INPUTS")) }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.padding(horizontal = 48.dp), Arrangement.spacedBy(20.dp)) {
            ports.forEachIndexed { i, port ->
                val name = ui.store.inputNames[port.id]
                PortCard(port, name, ui, if (i == 0) FIRST else port.id, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.weight(1f))
        Hints("OK" to "Switch", "Hold OK" to "Rename", "Back" to "Home")
    }
}

@Composable
private fun PortCard(port: Port, name: String?, ui: Ui, id: String, modifier: Modifier) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    val title = name ?: "HDMI ${port.number}"
    Box(
        modifier
            .lit(on, Blue, 16.dp, grow = 1.04f, glow = 0.35f)
            .press(ui.pageSpots, id, title, onHold = { ui.show(Sheet.Rename(port.id, name.orEmpty(), "HDMI ${port.number}")) }, onFocus = { on = it }) {
                ui.host.start(title, Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(port.id)))
            }
            .height(200.dp)
            // Opaque under the focused card, or its own glow would show through it.
            .background(look.base, RoundedCornerShape(16.dp))
            .background(if (on) look.glass2 else look.glass, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp)),
    ) {
        Title("${port.number}", 150.sp, Modifier.align(Alignment.TopEnd).padding(end = 14.dp), color = look.glass2)
        Column(Modifier.fillMaxSize().padding(20.dp), Arrangement.SpaceBetween) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (port.signal != null) Dot(if (port.signal) Color(0xFF2FD27A) else look.line, glow = port.signal)
                Label(if (port.signal == null) "" else if (port.signal) "Signal" else "No signal", 11.sp, weight = 600, color = look.sub)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Title(title, 26.sp, spacing = (-0.5).sp)
                val detail = port.device ?: if (port.signal == null) "Press OK to switch" else if (port.signal) "Device connected" else "Nothing connected"
                Label(if (name != null) "HDMI ${port.number} · $detail" else detail, 12.sp, weight = 400, color = look.sub)
            }
        }
    }
}

private const val LETTERS = "abcdefghijklmnopqrstuvwxyz1234567890"

/** Lets a real keyboard, or the one in a phone's remote app, type too. */
fun Modifier.typed(onChange: ((String) -> String) -> Unit) = onPreviewKeyEvent { event ->
    val char = event.nativeKeyEvent.unicodeChar
    val erase = event.key == Key.Backspace
    if (!erase && (char == 0 || char == '\n'.code)) return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyDown) onChange { if (erase) it.dropLast(1) else it + char.toChar() }
    true
}

/** The on-screen keyboard. [onChange] gets a function that edits the text. */
@Composable
fun Keyboard(spots: Spots, modifier: Modifier = Modifier, onChange: ((String) -> String) -> Unit) {
    Column(modifier, Arrangement.spacedBy(6.dp)) {
        LETTERS.chunked(10).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    KeyButton("$k", spots, if (k == 'a') FIRST else "key:$k", Modifier.weight(1f)) { onChange { it + k } }
                }
                if (row.length < 10) {
                    KeyButton("Space", spots, "space", Modifier.weight((10 - row.length).toFloat())) { onChange { if (it.isEmpty()) it else "$it " } }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeyButton("Delete", spots, "delete", Modifier.weight(1f)) { onChange { it.dropLast(1) } }
            KeyButton("Clear", spots, "clear", Modifier.weight(1f)) { onChange { "" } }
        }
    }
}

@Composable
private fun KeyButton(text: String, spots: Spots, id: String, modifier: Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    Box(
        modifier
            .press(spots, id, text, onFocus = { on = it }, onClick = onClick)
            .height(36.dp)
            .background(if (on) look.inverse else look.glass, RoundedCornerShape(9.dp)),
        Alignment.Center,
    ) {
        Label(text, if (text.length == 1) 14.sp else 11.sp, weight = 600, color = if (on) look.inverseText else look.text)
    }
}

/** The box that shows what has been typed. */
@Composable
fun TextLine(text: String, hint: String, modifier: Modifier, height: Dp = 52.dp, icon: Icon? = null) {
    val look = LocalLook.current
    Row(
        modifier
            .drawBehind {
                val gap = 3.5.dp.toPx()
                drawRoundRect(
                    look.ring, Offset(-gap, -gap), Size(size.width + 2 * gap, size.height + 2 * gap),
                    CornerRadius(size.height / 2 + gap), Stroke(2.dp.toPx()),
                )
            }
            .height(height)
            .background(look.glass2, RoundedCornerShape(height / 2))
            .padding(horizontal = 20.dp),
        Arrangement.spacedBy(11.dp), Alignment.CenterVertically,
    ) {
        if (icon != null) Glyph(icon, 18.dp, look.sub)
        Title(text.ifEmpty { hint }, 24.sp, weight = 600, color = if (text.isEmpty()) look.muted else look.text)
    }
}

private class Place(val name: String, val app: String, val icon: Icon, val search: (String) -> Intent)

private val places = listOf(
    Place("Google TV", GOOGLE_TV, Icon.Tv) { Intent("android.search.action.GLOBAL_SEARCH").putExtra(SearchManager.QUERY, it) },
    Place("YouTube", YOUTUBE, Icon.Play) { Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(it))).setPackage(YOUTUBE) },
    Place("Google Play", PLAY_STORE, Icon.Bag) { Intent(Intent.ACTION_VIEW, Uri.parse("market://search?c=apps&q=" + Uri.encode(it))).setPackage(PLAY_STORE) },
)

@Composable
fun SearchPage(ui: Ui) {
    val store = ui.store
    val look = LocalLook.current
    val query = ui.query
    val text = query.trim()
    val hits = if (text.isEmpty()) {
        store.favorites.mapNotNull { store.app(it) }.take(2)
    } else {
        store.apps.filter { it.name.contains(text, ignoreCase = true) }.sortedBy { !it.name.startsWith(text, ignoreCase = true) }.take(2)
    }
    val accent = if (text.isEmpty()) Blue else hits.firstOrNull()?.accent ?: Blue
    LaunchedEffect(accent) { ui.accent = accent }
    Box(Modifier.typed { ui.query = it(ui.query) }) {
        PageFrame {
            Row(Modifier.padding(horizontal = 48.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                TextLine(query, "Type to search", Modifier.weight(1f), icon = Icon.Search)
                MicButton(ui)
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.padding(horizontal = 48.dp), Arrangement.spacedBy(40.dp)) {
                Keyboard(ui.pageSpots, Modifier.width(414.dp)) { ui.query = it(ui.query) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                    Label(if (text.isEmpty()) "Favorites" else "Apps", 13.sp, weight = 600, color = look.sub)
                    if (hits.isEmpty()) {
                        Box(Modifier.height(84.dp), Alignment.CenterStart) { Label("No app called “$text” on this TV", 12.sp, color = look.sub) }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            hits.forEach { app ->
                                key(app.id) { AppTile(app, ui.pageSpots, 84.dp, Modifier.weight(1f), name = 14.sp) { ui.host.open(app.id) } }
                            }
                            repeat(2 - hits.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (text.isNotEmpty()) {
                        Label("Search “$text” in", 13.sp, Modifier.padding(top = 10.dp), weight = 600, color = look.sub)
                        places.filter { store.app(it.app) != null }.forEach { place ->
                            LineButton(place.name, place.icon, ui.pageSpots, "in:${place.name}") { ui.host.start(place.name, place.search(text)) }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Hints("OK" to "Type", "Back" to "Home")
        }
    }
}

@Composable
private fun MicButton(ui: Ui) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    Box(
        Modifier
            .press(ui.pageSpots, "mic", "Voice search", onFocus = { on = it }) { ui.host.start("Voice", Intent(Intent.ACTION_ASSIST)) }
            .size(52.dp)
            .background(if (on) look.inverse else look.glass2, CircleShape),
        Alignment.Center,
    ) { Glyph(Icon.Mic, 20.dp, if (on) look.inverseText else look.text) }
}

/** A full-width button with an icon and an arrow. */
@Composable
fun LineButton(text: String, icon: Icon, spots: Spots, id: String, modifier: Modifier = Modifier, height: Dp = 36.dp, note: String = "", onClick: () -> Unit) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    val color = if (on) look.inverseText else look.text
    Row(
        modifier
            .press(spots, id, text, onFocus = { on = it }, onClick = onClick)
            .fillMaxWidth()
            .height(height)
            .background(if (on) look.inverse else look.glass, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Glyph(icon, 13.dp, color)
        Label(text, 12.sp, Modifier.weight(1f), weight = 600, color = color)
        if (note.isNotEmpty()) Label(note, 10.sp, color = color.copy(alpha = 0.75f))
        Glyph(Icon.Right, 11.dp, color)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArrangePage(ui: Ui) {
    val store = ui.store
    val look = LocalLook.current
    val favorites = store.favorites.mapNotNull { store.app(it) }
    val rest = store.apps.filter { it.id !in store.favorites && it.id !in store.hidden }.sortedBy { it.system }
    val moving = favorites.find { it.id == ui.moving }
    val width = (864.dp - 14.dp * 5) / 6

    fun slide(by: Int) {
        val ids = favorites.map { it.id }.toMutableList()
        val from = ids.indexOf(ui.moving)
        val to = from + by
        if (from < 0 || to !in ids.indices) return
        ids.add(to, ids.removeAt(from))
        store.chooseFavorites(ids)
    }

    val slideKeys = Modifier.onPreviewKeyEvent { event ->
        if (ui.moving == null || event.key !in setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyDown) {
            if (event.key == Key.DirectionLeft) slide(-1)
            if (event.key == Key.DirectionRight) slide(1)
        }
        true
    }
    Box(slideKeys) {
        PageFrame {
            Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Title("Arrange favorites", 32.sp, weight = 800, spacing = (-1).sp)
                    Label(
                        if (moving != null) "Moving ${moving.name}. Press $ARROWS to slide it, OK to drop it." else "Press OK on a favorite to pick it up.",
                        13.sp, weight = 400, color = look.sub,
                    )
                }
                Pill("Done", ui.pageSpots, "done", 32.dp) { ui.back() }
            }
            Spacer(Modifier.weight(1f))
            Label("Favorites · ${favorites.size}", 13.sp, Modifier.padding(horizontal = 48.dp), weight = 600, color = look.sub)
            WithEdge(48.dp) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 48.dp, end = 48.dp, top = 17.dp), Arrangement.spacedBy(14.dp)) {
                    favorites.forEach { app ->
                        key(app.id) {
                            val mine = app.id == ui.moving
                            val view = remember { BringIntoViewRequester() }
                            if (mine) LaunchedEffect(store.favorites) { view.bringIntoView() }
                            Box(Modifier.zIndex(if (mine) 1f else 0f).width(width).bringIntoViewRequester(view)) {
                                AppTile(
                                    app, ui.pageSpots, 84.dp, Modifier.fillMaxWidth(), dim = if (moving == null || mine) 1f else 0.6f,
                                    raise = if (mine) 8.dp else 0.dp, onFocus = { ui.accent = app.accent },
                                ) { ui.moving = if (mine) null else app.id }
                                if (mine) {
                                    Glyph(Icon.Left, 18.dp, look.text, Modifier.zIndex(2f).align(Alignment.CenterStart).offset(x = (-4).dp, y = (-8).dp), 2.6f)
                                    Glyph(Icon.Right, 18.dp, look.text, Modifier.zIndex(2f).align(Alignment.CenterEnd).offset(x = 4.dp, y = (-8).dp), 2.6f)
                                }
                            }
                        }
                    }
                }
            }
            Label("Add to favorites", 13.sp, Modifier.padding(start = 48.dp, top = 30.dp, bottom = 9.dp), weight = 600, color = look.sub)
            WithEdge(48.dp) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 48.dp), Arrangement.spacedBy(14.dp)) {
                    rest.forEachIndexed { i, app ->
                        key(app.id) {
                            AddTile(app, ui) {
                                // This tile is about to go, so hand the focus to its neighbor.
                                val next = rest.getOrNull(i + 1) ?: rest.getOrNull(i - 1)
                                store.addFavorite(app.id)
                                ui.pageSpots.cover()
                                ui.pageSpots.last = next?.id ?: "done"
                                ui.refocus()
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (moving != null) Hints(ARROWS to "Slide", "OK" to "Drop", "Back" to "Done") else Hints("OK" to "Pick up or add", "Back" to "Done")
        }
    }
}

@Composable
private fun AddTile(app: App, ui: Ui, onClick: () -> Unit) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    Row(
        Modifier
            .lit(on, app.accent, 11.dp, grow = 1.04f, glow = 0f)
            .press(ui.pageSpots, app.id, "Add ${app.name}", onFocus = { on = it; if (it) ui.accent = app.accent }, onClick = onClick)
            .width((864.dp - 14.dp * 4) / 5)
            .height(48.dp)
            .dashed(look.line, 11.dp)
            .padding(horizontal = 11.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        Glyph(Icon.Plus, 13.dp, look.text)
        Label(app.name, 12.sp, weight = 600)
    }
}

@Composable
fun FirstRun(ui: Ui) {
    val store = ui.store
    val look = LocalLook.current
    val list = store.apps.filter { !it.system }
    var picked by remember { mutableStateOf(store.favorites.ifEmpty { store.suggestedFavorites() }) }
    LaunchedEffect(Unit) { ui.accent = Blue }
    Row(Modifier.fillMaxSize().keepFocus().padding(start = 48.dp, top = 44.dp), Arrangement.spacedBy(28.dp)) {
        Column(Modifier.width(310.dp).fillMaxHeight().padding(bottom = 44.dp), Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(Blue)
                Label("WELCOME TO GLOWHOME", 11.sp, weight = 600, color = look.sub, spacing = 1.5.sp)
            }
            Title("Let’s set up your Home.", 44.sp, spacing = (-1.5).sp, maxLines = 3)
            Label("Pick a look and the apps you want up front. You can change both later.", 14.sp, weight = 400, color = look.sub, lineHeight = 20.sp, maxLines = 3)
            Spacer(Modifier.weight(1f))
            Label("Look", 13.sp, weight = 600, color = look.sub)
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                listOf(ThemeMode.Dark, ThemeMode.Light, ThemeMode.Auto).forEach { mode ->
                    Pill(mode.name, ui.pageSpots, mode.name, 34.dp, selected = store.theme == mode) { store.chooseTheme(mode) }
                }
            }
            Pill("Start", ui.pageSpots, FIRST, 42.dp, Modifier.padding(top = 8.dp), size = 15.sp, side = 28.dp) {
                store.chooseFavorites(picked)
                store.finishSetUp()
                ui.goHome()
            }
        }
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 48.dp), Arrangement.SpaceBetween) {
                Label("Favorites", 13.sp, weight = 600, color = look.sub)
                Label("${picked.size} picked", 11.sp, weight = 400, color = look.sub)
            }
            WithEdge(22.dp) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 48.dp, top = 12.dp, bottom = 44.dp), Arrangement.spacedBy(10.dp)) {
                    list.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { app ->
                                val on = app.id in picked
                                Box(Modifier.weight(1f)) {
                                    AppTile(app, ui.pageSpots, 75.dp, Modifier.fillMaxWidth(), dim = if (on) 1f else 0.5f, badge = 24.dp, name = 11.sp) {
                                        picked = if (on) picked - app.id else picked + app.id
                                    }
                                    if (on) {
                                        Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(20.dp).background(Color.White, CircleShape), Alignment.Center) {
                                            Glyph(Icon.Check, 12.dp, Color(0xFF0B0F1A), width = 3f)
                                        }
                                    }
                                }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}
