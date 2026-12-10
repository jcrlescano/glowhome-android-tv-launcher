package com.example.tvdashboard

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val Accent = Color(0xFF3D7BFF)

private fun Context.network(): Pair<String, String> {
    val net = getSystemService(ConnectivityManager::class.java)
    val now = net.getNetworkCapabilities(net.activeNetwork)
    return when {
        now == null -> "Wi-Fi" to "Not connected"
        now.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Network" to "Cable connected"
        now.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> "Wi-Fi" to "Connected"
        else -> "Wi-Fi" to "No internet"
    }
}

private fun Context.bluetooth(): String {
    val adapter = getSystemService(BluetoothManager::class.java)?.adapter ?: return "Not available"
    if (!adapter.isEnabled) return "Off"
    if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return "On"
    return "On · ${adapter.bondedDevices.orEmpty().size} paired"
}

@Composable
fun QuickSettings(ui: Ui) {
    val look = LocalLook.current
    val store = ui.store
    val context = LocalContext.current
    val spots = ui.sheetSpots
    var network by remember { mutableStateOf(context.network()) }
    var bluetooth by remember { mutableStateOf(context.bluetooth()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3_000)
            network = context.network()
            bluetooth = context.bluetooth()
        }
    }
    Box(Modifier.fillMaxSize().background(look.scrim).padding(16.dp), Alignment.CenterEnd) {
        Column(
            Modifier.width(350.dp).fillMaxHeight().keepFocus().background(look.panel, RoundedCornerShape(18.dp)).padding(22.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.SpaceBetween) {
                Title("Quick settings", 22.sp, Modifier.alignByBaseline(), spacing = (-0.5).sp)
                Label(clock(ui.now), 12.sp, Modifier.alignByBaseline(), color = look.muted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigToggle(network.first, network.second, Icon.Wifi, network.second != "Not connected", spots, "wifi", Modifier.weight(1f)) {
                    ui.host.start("Wi-Fi", Intent(Settings.ACTION_WIFI_SETTINGS))
                }
                BigToggle("Bluetooth", bluetooth, Icon.Bluetooth, bluetooth.startsWith("On"), spots, "bluetooth", Modifier.weight(1f)) { ui.host.pairBluetooth() }
            }
            Column(Modifier.background(look.glass, RoundedCornerShape(13.dp)).padding(11.dp), Arrangement.spacedBy(7.dp)) {
                Label("Theme", 11.sp, weight = 700)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        Choice(mode.name, store.theme == mode, spots, if (store.theme == mode) FIRST else mode.name, Modifier.weight(1f)) {
                            // The chosen button is always the one to start from, so the ids swap here.
                            spots.cover()
                            spots.last = FIRST
                            store.chooseTheme(mode)
                            ui.refocus()
                        }
                    }
                }
            }
            VolumeRow(spots)
            LineButton("Picture", Icon.Picture, spots, "picture", height = 40.dp, note = "Mode and brightness") {
                ui.host.start("Picture", Intent(Settings.ACTION_DISPLAY_SETTINGS))
            }
            if (ui.playing == null) {
                LineButton("Show what’s playing", Icon.Play, spots, "playing", height = 40.dp, note = "Turn on access") { ui.host.askNotificationAccess() }
            }
            Spacer(Modifier.weight(1f))
            OutlineButton("All settings", spots) { ui.host.open(TV_SETTINGS) }
        }
    }
}

@Composable
private fun BigToggle(name: String, state: String, icon: Icon, active: Boolean, spots: Spots, id: String, modifier: Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    val color = if (active) Color.White else look.text
    Column(
        modifier
            .lit(on, Accent, 13.dp, grow = 1f, glow = 0f)
            .press(spots, id, "$name, $state", onFocus = { on = it }, onClick = onClick)
            .height(70.dp)
            .background(if (active) Accent else look.glass2, RoundedCornerShape(13.dp))
            .padding(11.dp),
        Arrangement.SpaceBetween,
    ) {
        Glyph(icon, 16.dp, color)
        Column {
            Label(name, 12.sp, weight = 700, color = color)
            Label(state, 10.sp, weight = 500, color = color)
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, spots: Spots, id: String, modifier: Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    Box(
        modifier
            .lit(on, Accent, 9.dp, grow = 1f, glow = 0f)
            .press(spots, id, text, onFocus = { on = it }, onClick = onClick)
            .height(29.dp)
            .background(if (selected) look.inverse else look.glass, RoundedCornerShape(9.dp)),
        Alignment.Center,
    ) { Label(text, 11.sp, weight = 700, color = if (selected) look.inverseText else look.text) }
}

/** Left and right change the volume while this has focus. */
@Composable
private fun VolumeRow(spots: Spots) {
    val look = LocalLook.current
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    var on by remember { mutableStateOf(false) }
    // The remote's own volume buttons work too, so keep up with them.
    LaunchedEffect(Unit) {
        while (true) {
            delay(400)
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
    }
    Row(
        Modifier
            .lit(on, Accent, 13.dp, grow = 1f, glow = 0f)
            .onPreviewKeyEvent { event ->
                val step = if (event.key == Key.DirectionLeft) AudioManager.ADJUST_LOWER else if (event.key == Key.DirectionRight) AudioManager.ADJUST_RAISE else return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
                    volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                }
                true
            }
            .press(spots, "sound", "Sound, volume $volume", onFocus = { on = it }) {}
            .fillMaxWidth()
            .height(42.dp)
            .background(look.glass, RoundedCornerShape(13.dp))
            .padding(horizontal = 11.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) {
        Glyph(Icon.Sound, 15.dp, look.text)
        Label("Sound", 11.sp, weight = 700)
        Box(
            Modifier.weight(1f).height(14.dp).drawBehind {
                val h = 6.dp.toPx()
                val top = Offset(0f, (size.height - h) / 2)
                val x = size.width * volume / max
                drawRoundRect(look.glass2, top, Size(size.width, h), CornerRadius(h / 2))
                drawRoundRect(Accent, top, Size(x, h), CornerRadius(h / 2))
                drawCircle(look.text, size.height / 2, Offset(x.coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2))
            },
        )
        Box(Modifier.width(30.dp), Alignment.CenterEnd) { Title("$volume", 17.sp) }
    }
}

@Composable
private fun OutlineButton(text: String, spots: Spots, onClick: () -> Unit) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.5.dp)
    Box(
        Modifier
            .press(spots, text, text, onFocus = { on = it }, onClick = onClick)
            .fillMaxWidth()
            .height(33.dp)
            .then(if (on) Modifier.background(look.inverse, shape) else Modifier.border(1.dp, look.line, shape)),
        Alignment.Center,
    ) { Label(text, 11.sp, weight = 700, color = if (on) look.inverseText else look.text) }
}

@Composable
fun AppOptions(ui: Ui, app: App) {
    val look = LocalLook.current
    val store = ui.store
    val favorite = app.id in store.favorites
    val hidden = app.id in store.hidden
    val bg = if (app.system) look.system else app.bg
    val fg = if (app.system) look.text else app.fg
    Box(Modifier.fillMaxSize().background(look.scrim), Alignment.Center) {
        Column(
            Modifier
                .width(310.dp)
                .keepFocus()
                .background(look.panel, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp)),
        ) {
            Row(Modifier.fillMaxWidth().background(bg).padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Badge(app, 36.dp, 10.dp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Title(app.name, 20.sp, color = fg, spacing = (-0.4).sp)
                    Label((if (favorite) "In favorites · " else if (hidden) "Hidden · " else "") + app.kind, 10.sp, color = fg.copy(alpha = 0.8f))
                }
            }
            Column(Modifier.padding(10.dp), Arrangement.spacedBy(4.dp)) {
                if (favorite) {
                    Option("Move", Icon.Move, ui, FIRST) {
                        ui.close()
                        ui.moving = app.id
                        ui.show(Page.Arrange, focus = app.id)
                    }
                    Option("Remove from favorites", Icon.Star, ui, "remove") { store.removeFavorite(app.id); ui.close() }
                } else {
                    Option("Add to favorites", Icon.Star, ui, FIRST) {
                        if (hidden) store.setHidden(app.id, false)
                        store.addFavorite(app.id)
                        ui.close()
                    }
                }
                if (hidden) Option("Show again", Icon.Plus, ui, "hide") { store.setHidden(app.id, false); ui.close() }
                else Option("Hide", Icon.Hide, ui, "hide", note = "Find it under All apps") { store.setHidden(app.id, true); ui.close() }
                if (store.watched.any { it.app == app.id } || store.opened.any { it.first == app.id }) {
                    Option("Remove from Continue watching", Icon.Trash, ui, "forget") { store.forget(app.id); ui.close() }
                }
                Option("App info", Icon.Info, ui, "info") {
                    ui.close()
                    ui.host.start("App info", Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.id, null)))
                }
                // The TV asks for confirmation before it removes anything.
                if (app.removable) Option("Uninstall", Icon.Trash, ui, "uninstall", color = look.danger) {
                    ui.close()
                    ui.host.start("Uninstall", Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.id, null)))
                }
            }
        }
    }
}

@Composable
private fun Option(text: String, icon: Icon, ui: Ui, id: String, note: String = "", color: Color = LocalLook.current.text, onClick: () -> Unit) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    Row(
        Modifier
            .lit(on, Accent, 10.dp, grow = 1f, glow = 0f)
            .press(ui.sheetSpots, id, text, onFocus = { on = it }, onClick = onClick)
            .fillMaxWidth()
            .height(38.dp)
            .background(if (on) look.glass2 else Color.Transparent, RoundedCornerShape(10.dp))
            .padding(horizontal = 11.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) {
        Glyph(icon, 14.dp, color)
        Label(text, 13.sp, Modifier.weight(1f), weight = 600, color = color)
        if (note.isNotEmpty()) Label(note, 10.sp, color = look.muted)
    }
}

@Composable
fun RenameInput(ui: Ui, sheet: Sheet.Rename) {
    val look = LocalLook.current
    var name by remember { mutableStateOf(sheet.name) }
    // Starts each word with a capital letter, since the keyboard has only small ones.
    fun edit(change: (String) -> String) {
        name = change(name).take(18).split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
    }
    Box(Modifier.fillMaxSize().background(look.scrim).typed(::edit), Alignment.Center) {
        Column(Modifier.width(470.dp).keepFocus().background(look.panel, RoundedCornerShape(18.dp)).padding(24.dp), Arrangement.spacedBy(14.dp)) {
            Title("Rename ${sheet.port}", 22.sp, spacing = (-0.5).sp)
            TextLine(name, sheet.port, Modifier.fillMaxWidth().padding(4.dp), height = 44.dp)
            Keyboard(ui.sheetSpots, onChange = ::edit)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.End)) {
                Pill("Cancel", ui.sheetSpots, "cancel", 34.dp, selected = false) { ui.close() }
                Pill("Save", ui.sheetSpots, "save", 34.dp) { ui.store.renameInput(sheet.id, name); ui.close() }
            }
        }
    }
}
