package com.example.tvdashboard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.dreams.DreamService
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Glowhome's clock as the TV's own screensaver, so it also shows when another app was open. Any button ends it. */
class GlowDream : DreamService() {
    private var owner: Owner? = null

    /** From [HomeButtonService], which runs in another process. */
    private val end = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = wakeUp()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        registerReceiver(end, IntentFilter(END), RECEIVER_NOT_EXPORTED)
        isInteractive = false
        isFullscreen = true
        val owner = Owner().also { this.owner = it }
        // Compose looks for these on the window's top view, which only an activity sets up by itself.
        window.decorView.setViewTreeLifecycleOwner(owner)
        window.decorView.setViewTreeSavedStateRegistryOwner(owner)
        setContentView(ComposeView(this).apply { setContent { Dream() } })
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
    }

    override fun onDetachedFromWindow() {
        unregisterReceiver(end)
        owner?.lifecycle?.currentState = Lifecycle.State.DESTROYED
        owner = null
        super.onDetachedFromWindow()
    }

    companion object {
        const val END = "com.example.tvdashboard.END_SCREENSAVER"
    }

    private class Owner : LifecycleOwner, SavedStateRegistryOwner {
        override val lifecycle = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }
        override val savedStateRegistry get() = saved.savedStateRegistry
    }
}

@Composable
private fun Dream() {
    val context = LocalContext.current
    val store = remember { Store.get(context) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var playing by remember { mutableStateOf<List<Playing>?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            playing = withContext(Dispatchers.Default) { context.nowPlaying() }
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    val accent = playing.orEmpty().firstNotNullOfOrNull { store.app(it.app) }?.accent
        ?: store.favorites.firstNotNullOfOrNull { store.app(it) }?.accent
        ?: Blue
    CompositionLocalProvider(LocalLook provides store.look(now)) {
        Box(Modifier.fillMaxSize()) {
            Room({ accent }, saver = true)
            Screensaver(store, now, playing, accent)
        }
    }
}
