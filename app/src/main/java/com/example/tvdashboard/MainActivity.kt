package com.example.tvdashboard

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A screen that covers Home. */
enum class Page { AllApps, Inputs, Search, Arrange }

/** A panel over Home or over a [Page]. */
sealed interface Sheet {
    data object Quick : Sheet
    data class Options(val app: String) : Sheet
    data class Rename(val id: String, val name: String, val port: String) : Sheet
}

/** The button a page or panel starts on. */
const val FIRST = "first"

/** What is on screen. Home is always there; a page, a panel and the screensaver can lie over it. */
@Stable
class Ui(val store: Store, val host: MainActivity) {
    var page by mutableStateOf<Page?>(null)
        private set
    var sheet by mutableStateOf<Sheet?>(null)
        private set
    var saver by mutableStateOf(false)
    var hero by mutableStateOf(Hero("", "", Blue))
    var accent by mutableStateOf(Blue)
    var query by mutableStateOf("")
    var moving by mutableStateOf<String?>(null)
    var now by mutableLongStateOf(System.currentTimeMillis())

    /** Null until the user gives notification access. */
    var playing by mutableStateOf<List<Playing>?>(emptyList())
    var focusCalls by mutableIntStateOf(0)
        private set

    val home = Spots(store.favorites.firstOrNull { store.app(it) != null } ?: ALL_APPS, store.lastFocus)
    var pageSpots = Spots(FIRST)
        private set
    var sheetSpots = Spots(FIRST)
        private set

    fun show(next: Page, focus: String = FIRST) {
        home.cover()
        pageSpots = Spots(focus)
        query = ""
        accent = hero.accent
        page = next
    }

    fun show(next: Sheet) {
        (if (page == null) home else pageSpots).cover()
        sheetSpots = Spots(FIRST)
        sheet = next
    }

    fun close() {
        sheet = null
    }

    fun refocus() {
        focusCalls++
    }

    /** Closes the top layer. False if only Home is left. */
    fun back(): Boolean {
        when {
            sheet != null -> sheet = null
            page != null -> {
                page = null
                moving = null
            }
            else -> return false
        }
        return true
    }

    /** The Home button: everything closes, and focus goes to the first favorite. */
    fun goHome() {
        sheet = null
        page = null
        moving = null
        saver = false
        home.last = store.favorites.firstOrNull { store.app(it) != null } ?: ALL_APPS
        refocus()
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var ui: Ui
    private var homeHelperOn by mutableStateOf(false)
    private var lastTouched = 0L
    private var swallow = false

    /** Returns at once, without a prompt, when the permission was already given. */
    private val askBluetooth = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // The TV's pairing screen crashes when an old copy is reopened, so start a fresh one each time.
        if (granted) start("Bluetooth", Intent("com.google.android.intent.action.CONNECT_INPUT").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        else Toast.makeText(this, R.string.bluetooth_permission, Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store.get(this)
        // Coming back to Home keeps the place. Opening it with the Home button starts at the top.
        if (savedInstanceState == null) store.lastFocus = null
        ui = Ui(store, this)
        setContent { App(ui, homeHelperOn) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                touched()
                launch { watchClock() }
                while (true) {
                    ui.playing = withContext(Dispatchers.Default) { nowPlaying() }
                    ui.playing?.let { ui.store.recordWatched(it) }
                    delay(5_000)
                }
            }
        }
    }

    private suspend fun watchClock() {
        while (true) {
            ui.now = System.currentTimeMillis()
            if (!ui.saver && ui.store.setUp && System.currentTimeMillis() - lastTouched >= IDLE_MS) showSaver()
            // Wakes on the minute for the clock, or earlier if the screensaver is due.
            val minute = 60_000 - System.currentTimeMillis() % 60_000
            val idle = lastTouched + IDLE_MS - System.currentTimeMillis()
            delay(if (ui.saver || idle <= 0) minute else minOf(minute, idle))
        }
    }

    private fun showSaver() {
        ui.back()
        ui.back()
        ui.saver = true
        // From here on the TV's own sleep and screensaver timers run as usual.
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun touched() {
        lastTouched = System.currentTimeMillis()
        if (ui.saver) {
            ui.saver = false
            ui.refocus()
        }
        // Otherwise the TV's own screensaver could come first.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** Any button ends the screensaver, and does nothing else. */
    @SuppressLint("RestrictedApi") // Lint mistakes this public Activity method for an androidx one.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (ui.saver && event.action == KeyEvent.ACTION_DOWN) swallow = true
        touched()
        if (swallow) {
            if (event.action == KeyEvent.ACTION_UP) swallow = false
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /** The Home button was pressed while Glowhome was already running. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) ui.goHome()
    }

    override fun onStart() {
        super.onStart()
        homeHelperOn = getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName }
    }

    override fun onStop() {
        super.onStop()
        ui.store.lastFocus = ui.home.last
    }

    /** Opens an app, and presses play if it comes back paused on [title]. */
    fun resume(id: String, title: String?) {
        open(id)
        if (title != null) ui.store.continueSoon(id, title)
    }

    /** Opens an app by its package. */
    fun open(id: String) {
        val name = ui.store.app(id)?.name ?: id
        val intent = when (id) {
            GOOGLE_TV -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(ComponentName(GOOGLE_TV, "$GOOGLE_TV.home.HomeActivity"))
            TV_SETTINGS -> Intent(Settings.ACTION_SETTINGS)
            else -> packageManager.getLeanbackLaunchIntentForPackage(id)
        }
        if (start(name, intent)) ui.store.recordOpened(id)
    }

    /** Starts a screen, or says that [name] is not available. Never crashes when it is missing. */
    fun start(name: String, intent: Intent?): Boolean {
        // Otherwise the TV's settings come back on the page that was open last.
        if (intent?.action?.startsWith("android.settings.") == true) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val started = intent != null && try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
        if (!started) Toast.makeText(this, getString(R.string.not_available, name), Toast.LENGTH_LONG).show()
        return started
    }

    fun pairBluetooth() = askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT)

    fun askNotificationAccess() {
        start("Notification access", Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private companion object {
        const val IDLE_MS = 5 * 60_000L
    }
}

@Composable
private fun App(ui: Ui, homeHelperOn: Boolean) {
    val store = ui.store
    val hour = Calendar.getInstance().apply { timeInMillis = ui.now }.get(Calendar.HOUR_OF_DAY)
    val light = store.theme == ThemeMode.Light || store.theme == ThemeMode.Auto && hour in 7..17
    val page = ui.page
    val sheet = ui.sheet

    // While Glowhome stands in for the Home screen, Back must not close it and reveal Google TV.
    BackHandler(enabled = page != null || sheet != null || homeHelperOn || !store.setUp) { ui.back() }

    CompositionLocalProvider(LocalLook provides if (light) LightLook else DarkLook) {
        Box(Modifier.fillMaxSize()) {
            Room({ if (page == null && store.setUp) ui.hero.accent else ui.accent }, ui.saver)
            Home(ui)
            if (!store.setUp) FirstRun(ui)
            if (!ui.saver) {
                when (page) {
                    Page.AllApps -> AllAppsPage(ui)
                    Page.Inputs -> InputsPage(ui)
                    Page.Search -> SearchPage(ui)
                    Page.Arrange -> ArrangePage(ui)
                    null -> {}
                }
                key(sheet) {
                    when (sheet) {
                        Sheet.Quick -> QuickSettings(ui)
                        is Sheet.Options -> store.app(sheet.app)?.let { AppOptions(ui, it) }
                        is Sheet.Rename -> RenameInput(ui, sheet)
                        null -> {}
                    }
                }
            } else {
                Screensaver(ui)
            }
        }
    }

    // Whatever is on top gets the focus, on the button that had it last.
    val inFront = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(page, sheet, store.setUp, ui.saver, ui.focusCalls, inFront) {
        if (inFront) when {
            sheet != null -> ui.sheetSpots
            page != null || !store.setUp -> ui.pageSpots
            else -> ui.home
        }.restore()
    }
}
