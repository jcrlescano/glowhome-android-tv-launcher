package com.example.tvdashboard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.Executors

/**
 * Opens Glowhome when Home is pressed. Google TV does not let another app become the Home screen,
 * so the user turns this on in the TV's Accessibility settings instead.
 *
 * It acts on the Home button only. Every other button is passed on untouched, nothing is stored or
 * sent, and it asks for no access to what is on screen.
 *
 * It runs in its own process (see the manifest). Android waits only about half a second for an answer
 * to each button press. Sharing a thread with Glowhome's start-up made it miss that, and Google TV
 * then opened on top.
 */
class HomeButtonService : AccessibilityService() {
    private val launcher = Executors.newSingleThreadExecutor()

    override fun onServiceConnected() {
        // After a restart the TV shows Google TV first, so open Glowhome over it once.
        if (SystemClock.elapsedRealtime() < JUST_STARTED_MS) openLauncher()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) launcher.execute(::openLauncher)
        return true
    }

    private fun openLauncher() {
        // Home never reaches the screensaver, because this service takes it first.
        sendBroadcast(Intent(GlowDream.END).setPackage(packageName))
        startActivity(
            Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    override fun onDestroy() {
        launcher.shutdown()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        private const val JUST_STARTED_MS = 3 * 60_000L
    }
}
