package com.example.tvdashboard

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.KeyEvent.KEYCODE_MENU
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import java.util.Calendar
import kotlinx.coroutines.delay

// The design is drawn at 1920 by 1080. The TV shows that as 960 by 540 dp, so sizes here are half of the design's.

class Look(
    val light: Boolean,
    val base: Color,
    val saverBase: Color,
    val text: Color,
    val sub: Color,
    val muted: Color,
    val glass: Color,
    val glass2: Color,
    val chip: Color,
    val panel: Color,
    val line: Color,
    val ring: Color,
    val inverse: Color,
    val inverseText: Color,
    val scrim: Color,
    val danger: Color,
    val glow: Float,
    val rest: Float,
    val system: Color,
    val systemBadge: Color,
)

private val Ink = Color(0xFF0B0F1A)

val DarkLook = Look(
    light = false, base = Color(0xFF070A12), saverBase = Color.Black, text = Color(0xFFF4F6FB), sub = Color(0xFFC7CEDF), muted = Color(0xFFA9B1C6),
    glass = Color.White.copy(0.07f), glass2 = Color.White.copy(0.12f), chip = Color.White.copy(0.12f), panel = Color(0xFF121826),
    line = Color.White.copy(0.22f), ring = Color.White, inverse = Color(0xFFF4F6FB), inverseText = Ink, scrim = Color(0xFF070A12).copy(0.72f),
    danger = Color(0xFFFF7A7A), glow = 0.42f, rest = 0.35f, system = Color(0xFF1B2333), systemBadge = Color(0xFF2A3448),
)

val LightLook = Look(
    light = true, base = Color(0xFFEEF1F7), saverBase = Color(0xFFE9ECF3), text = Ink, sub = Color(0xFF2E3648), muted = Color(0xFF4A5368),
    glass = Ink.copy(0.06f), glass2 = Ink.copy(0.10f), chip = Ink.copy(0.08f), panel = Color.White,
    line = Ink.copy(0.22f), ring = Ink, inverse = Ink, inverseText = Color.White, scrim = Color(0xFFEEF1F7).copy(0.78f),
    danger = Color(0xFFB4232A), glow = 0.30f, rest = 0.12f, system = Color.White, systemBadge = Color(0xFFE3E7F0),
)

/** Auto is light from 7:00 to 18:00. */
fun Store.look(now: Long): Look {
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    return if (theme == ThemeMode.Light || theme == ThemeMode.Auto && hour in 7..17) LightLook else DarkLook
}

val LocalLook = staticCompositionLocalOf { DarkLook }

@OptIn(ExperimentalTextApi::class)
private fun bricolage(size: Float) = FontFamily(
    listOf(600, 700, 800).map {
        Font(R.font.bricolage, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it), FontVariation.Setting("opsz", size)))
    },
)

/** Bricolage Grotesque has its own drawing for large and for small sizes. */
private val Display = bricolage(96f)
private val DisplaySmall = bricolage(24f)

@OptIn(ExperimentalTextApi::class)
private val Inter = FontFamily(
    listOf(400, 500, 600, 700).map { Font(R.font.inter, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

@Composable
fun Label(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    weight: Int = 500,
    color: Color = LocalLook.current.text,
    spacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 1,
) = BasicText(
    text, modifier,
    TextStyle(color, size, FontWeight(weight), fontFamily = Inter, letterSpacing = spacing, lineHeight = lineHeight),
    overflow = TextOverflow.Ellipsis, maxLines = maxLines,
)

@Composable
fun Title(text: String, size: TextUnit, modifier: Modifier = Modifier, weight: Int = 700, color: Color = LocalLook.current.text, spacing: TextUnit = 0.sp, maxLines: Int = 1) = BasicText(
    text, modifier,
    TextStyle(color, size, FontWeight(weight), fontFamily = if (size.value >= 20f) Display else DisplaySmall, letterSpacing = spacing, lineHeight = size * 1.1f),
    overflow = TextOverflow.Ellipsis, maxLines = maxLines,
)

/** The design's line icons, on a 24 by 24 grid. */
enum class Icon(data: String, val filled: Boolean = false) {
    Search("M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0 M20 20l-4 -4"),
    Mic("M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1 -6 0z M5 11a7 7 0 0 0 14 0 M12 18v3"),
    Bag("M5 8h14l-1 12H6z M9 8V6a3 3 0 0 1 6 0v2"),
    Tv("M3 5h18v12H3z M8 21h8"),
    Sliders("M4 6h16 M4 12h16 M4 18h16 M15 4v4 M8 10v4 M17 16v4"),
    Wifi("M2 9a15 15 0 0 1 20 0 M5 12.5a10 10 0 0 1 14 0 M8.5 16a5 5 0 0 1 7 0 M12 20h0.01"),
    Bluetooth("M7 7l10 10l-5 5V2l5 5L7 17"),
    Sound("M4 9h4l5 -4v14l-5 -4H4z M17 9a4 4 0 0 1 0 6"),
    Picture("M3 5h18v14H3z M3 15l5 -5l4 4l3 -3l6 6"),
    Input("M4 9h16v5l-3 3H7l-3 -3z M8 12h8"),
    Move("M12 3v18 M3 12h18 M9 6l3 -3l3 3 M9 18l3 3l3 -3 M6 9l-3 3l3 3 M18 9l3 3l-3 3"),
    Hide("M3 3l18 18 M10.6 6.1A10 10 0 0 1 22 12a14 14 0 0 1 -3 3.6 M6.6 6.6A14 14 0 0 0 2 12s4 7 10 7a9 9 0 0 0 4.4 -1.1"),
    Info("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0 M12 11v5 M12 8h0.01"),
    Trash("M4 7h16 M9 7V4h6v3 M6 7l1 13h10l1 -13"),
    Check("M5 12l5 5l9 -10"),
    Plus("M12 5v14 M5 12h14"),
    Right("M9 6l6 6l-6 6"),
    Left("M15 6l-6 6l6 6"),
    Star("M12 3l2.7 5.6l6.1 0.9l-4.4 4.3l1 6.1L12 17l-5.4 2.9l1 -6.1L3.2 9.5l6.1 -0.9z"),
    Play("M7 4.5v15l13 -7.5z", filled = true),
    Note("M9 18V5l11 -2v13 M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 M14 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0"),
    ;

    val path by lazy(LazyThreadSafetyMode.NONE) { PathParser().parsePathString(data).toPath() }
}

@Composable
fun Glyph(icon: Icon, size: Dp, color: Color, modifier: Modifier = Modifier, width: Float = 2f) {
    Box(
        modifier.size(size).drawBehind {
            scale(this.size.width / 24f, pivot = Offset.Zero) {
                if (icon.filled) drawPath(icon.path, color)
                else drawPath(icon.path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        },
    )
}

/** Two soft lights, drawn once and tinted with the color of whatever has focus. */
private val roomLight by lazy(LazyThreadSafetyMode.NONE) {
    val bitmap = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    fun light(x: Float, y: Float, rx: Float, ry: Float, alpha: Float) {
        val k = 320f / 1920f
        val color = Color.White.copy(alpha)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                0f, 0f, rx * k,
                intArrayOf(android.graphics.Color.argb((color.alpha * 255).toInt(), 255, 255, 255), 0x00FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP,
            )
        }
        canvas.save()
        canvas.translate(x * 320f, y * 180f)
        canvas.scale(1f, ry / rx)
        canvas.drawCircle(0f, 0f, rx * k, paint)
        canvas.restore()
    }
    light(0.78f, 0.12f, 1100f, 640f, 1f)
    light(0.06f, 1.08f, 900f, 520f, 0.53f)
    bitmap.asImageBitmap()
}

/** The background. It waits a moment before changing color, so that holding a direction stays smooth. */
@Composable
fun Room(accent: () -> Color, saver: Boolean) {
    val look = LocalLook.current
    val target = accent()
    var settled by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        delay(120)
        settled = target
    }
    val color = animateColorAsState(settled, tween(400), label = "room")
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(if (saver) look.saverBase else look.base)
            drawImage(
                roomLight,
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                alpha = if (saver) look.glow * 0.7f else look.glow,
                colorFilter = ColorFilter.tint(color.value),
            )
        },
    )
}

private const val SOFT_EDGE = 30f

/** A blurred rounded box, drawn once. Stretched and tinted, it is the shadow or glow of every tile. */
private val softBox by lazy(LazyThreadSafetyMode.NONE) {
    val bitmap = Bitmap.createBitmap(180, 144, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        maskFilter = BlurMaskFilter(SOFT_EDGE * 0.9f, BlurMaskFilter.Blur.NORMAL)
    }
    Canvas(bitmap).drawRoundRect(SOFT_EDGE, SOFT_EDGE, 180f - SOFT_EDGE, 144f - SOFT_EDGE, 12f, 12f, paint)
    bitmap.asImageBitmap()
}

/** Grows, and shows a ring and a glow in [accent], while [on]. */
@Composable
fun Modifier.lit(on: Boolean, accent: Color, radius: Dp, grow: Float = 1.08f, glow: Float = 0.5f, shadow: Boolean = false, raise: Dp = 0.dp, dim: Float = 1f): Modifier {
    val look = LocalLook.current
    val lift = animateFloatAsState(if (on) 1f else 0f, tween(180), label = "lift")
    val tint = remember(accent) { ColorFilter.tint(accent) }
    val black = remember { ColorFilter.tint(Color.Black) }
    return this
        .zIndex(if (on) 1f else 0f)
        .graphicsLayer {
            val s = 1f + (grow - 1f) * lift.value
            scaleX = s
            scaleY = s
            translationY = -raise.toPx() * lift.value
            alpha = dim
            // The usual way to fade cuts off everything outside the tile, such as its ring.
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
        .drawBehind {
            val l = lift.value
            fun soft(edge: Dp, down: Dp, filter: ColorFilter, alpha: Float) {
                val e = edge.toPx()
                drawImage(
                    softBox,
                    dstOffset = IntOffset(-e.toInt(), (down.toPx() - e).toInt()),
                    dstSize = IntSize((size.width + 2 * e).toInt(), (size.height + 2 * e).toInt()),
                    alpha = alpha, colorFilter = filter,
                )
            }
            if (shadow && l < 1f) soft(12.dp, 4.dp, black, look.rest * (1f - l))
            if (l > 0f) {
                if (glow > 0f) soft(SOFT_EDGE.dp, 12.dp, tint, glow * l)
                val gap = 4.25.dp.toPx()
                drawRoundRect(
                    look.ring.copy(alpha = l),
                    topLeft = Offset(-gap, -gap),
                    size = Size(size.width + 2 * gap, size.height + 2 * gap),
                    cornerRadius = CornerRadius(radius.toPx() + gap),
                    style = Stroke(2.5.dp.toPx()),
                )
            }
        }
}

fun Modifier.dashed(color: Color, radius: Dp) = drawBehind {
    val w = 1.5.dp.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
    )
}

/** Remembers which button of a screen has focus, so it can be given back after something covered it. */
@Stable
class Spots(var first: String, var last: String? = null) {
    private val all = HashMap<String, FocusRequester>()
    private var ready = false

    fun of(id: String) = all.getOrPut(id) { FocusRequester() }

    /** Call when something covers this screen: keeps [last] as it is until [restore]. */
    fun cover() {
        ready = false
    }

    /** Ignores the focus that moves by itself, before the first [restore] or when a cover goes away. */
    fun focused(id: String) {
        if (ready) last = id
    }

    /** Tries the last button, then [first], then any other, because a button may be gone by now. */
    fun restore() {
        ready = true
        (listOfNotNull(last, first) + all.keys.toList()).any { id ->
            runCatching { all.getValue(id).requestFocus() }.isSuccess
        }
    }
}

/** Keeps the arrow keys inside this screen or panel. */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.keepFocus() = focusProperties {
    exit = { if (it == FocusDirection.Enter || it == FocusDirection.Exit) FocusRequester.Default else FocusRequester.Cancel }
}.focusGroup()

private val okKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA)

private class Hold(var down: Boolean = false)

/** A button for the remote: OK runs [onClick] on release, holding OK (or Menu) runs [onHold]. */
@Composable
fun Modifier.press(spots: Spots, id: String, label: String, onHold: (() -> Unit)? = null, onFocus: (Boolean) -> Unit = {}, onClick: () -> Unit): Modifier {
    val click by rememberUpdatedState(onClick)
    val hold by rememberUpdatedState(onHold)
    val state = remember { Hold() }
    return this
        .focusRequester(spots.of(id))
        .onFocusChanged {
            if (it.isFocused) spots.focused(id) else state.down = false
            onFocus(it.isFocused)
        }
        .onKeyEvent { event ->
            val native = event.nativeKeyEvent
            if (native.keyCode == KEYCODE_MENU && hold != null) {
                if (event.type == KeyEventType.KeyUp) hold?.invoke()
                return@onKeyEvent true
            }
            if (event.key !in okKeys) return@onKeyEvent false
            if (event.type == KeyEventType.KeyDown) {
                if (native.repeatCount == 0) {
                    state.down = true
                } else if (state.down && hold != null && (native.isLongPress || native.eventTime - native.downTime >= 450)) {
                    state.down = false
                    hold?.invoke()
                }
            } else if (event.type == KeyEventType.KeyUp && state.down) {
                state.down = false
                click()
            }
            true
        }
        .semantics {
            role = Role.Button
            contentDescription = label
            onClick { click(); true }
        }
        .focusable()
        .pointerInput(Unit) { detectTapGestures(onLongPress = { hold?.invoke() }) { click() } }
}

/** An app tile: its color, a letter or symbol, and its name. */
@Composable
fun AppTile(
    app: App,
    spots: Spots,
    height: Dp,
    modifier: Modifier = Modifier,
    id: String = app.id,
    badge: Dp = 26.dp,
    name: TextUnit = 13.sp,
    raise: Dp = 0.dp,
    dim: Float = 1f,
    onHold: (() -> Unit)? = null,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    Column(
        modifier
            .lit(on, app.accent, 12.dp, shadow = true, raise = raise, dim = dim)
            .press(spots, id, app.name, onHold, { on = it; if (it) onFocus() }, onClick)
            .height(height)
            .background(if (app.system) look.system else app.bg, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Badge(app, badge, 7.dp)
        Title(app.name, name, color = if (app.system) look.text else app.fg, spacing = (-0.2).sp, maxLines = 2)
    }
}

@Composable
fun Badge(app: App, size: Dp, radius: Dp, bg: Color? = null, fg: Color? = null) {
    val look = LocalLook.current
    val color = fg ?: if (app.system) look.text else app.badgeFg
    Box(
        Modifier.size(size).background(bg ?: if (app.system) look.systemBadge else app.badgeBg, RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center,
    ) {
        if (app.glyph != null) Glyph(app.glyph, size / 2, color, width = 2.2f) else Title(app.mark, (size.value / 2).sp, color = color)
    }
}

/** A round-ended button with text. */
@Composable
fun Pill(text: String, spots: Spots, id: String, height: Dp, modifier: Modifier = Modifier, size: TextUnit = 12.sp, side: Dp = 18.dp, selected: Boolean = true, onClick: () -> Unit) {
    val look = LocalLook.current
    var on by remember { mutableStateOf(false) }
    Box(
        modifier
            .lit(on, Blue, height / 2, grow = 1.04f, glow = if (selected) 0.35f else 0f)
            .press(spots, id, text, onFocus = { on = it }, onClick = onClick)
            .height(height)
            .background(if (selected) look.inverse else look.glass2, RoundedCornerShape(height / 2))
            .padding(horizontal = side),
        contentAlignment = Alignment.Center,
    ) {
        Label(text, size, weight = 700, color = if (selected) look.inverseText else look.text)
    }
}

@Composable
fun KeyCap(text: String, filled: Boolean = false) {
    val look = LocalLook.current
    Box(
        Modifier.height(21.dp).widthIn(min = 30.dp).background(if (filled) look.inverse else look.chip, RoundedCornerShape(10.5.dp)).padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(text, 10.sp, weight = 700, color = if (filled) look.inverseText else look.text)
    }
}

const val ARROWS = "◀︎ ▶︎"

/** The line at the bottom that says what the buttons do here. */
@Composable
fun Hints(vararg hints: Pair<String, String>) {
    Row(Modifier.padding(horizontal = 48.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        hints.forEach { (key, does) ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                KeyCap(key)
                Label(does, 11.sp, weight = 400, color = LocalLook.current.muted)
            }
        }
    }
}

/** Scrolls just enough to show the focused tile with room for its ring. */
@OptIn(ExperimentalFoundationApi::class)
class EdgeSpec(private val edge: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < edge -> offset - edge
        offset + size > containerSize - edge -> offset + size - (containerSize - edge)
        else -> 0f
    }
}
