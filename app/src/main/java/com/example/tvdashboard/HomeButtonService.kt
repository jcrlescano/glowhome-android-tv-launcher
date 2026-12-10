package com.example.tvdashboard

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.Executors

/**
 * Opens Glowhome when Home is pressed and when the TV turns on. Google TV does not let another app become
 * the Home screen, so the user turns this on in the TV's Accessibility settings instead.
 *
 * Every button but Home is passed on untouched, and nothing is stored or sent. It is told when a Google TV
 * screen opens (see home_button_service.xml), but not about other apps, and it cannot read what is on screen.
 *
 * It runs in its own process (see the manifest). Android waits only about half a second for an answer
 * to each button press. Sharing a thread with Glowhome's start-up made it miss that, and Google TV
 * then opened on top.
 */
class HomeButtonService : AccessibilityService() {
    private val launcher = Executors.newSingleThreadExecutor()

    /** True from standby until the TV reports that it is on, which can be seconds after Google TV opens. */
    private var asleep = false

    /** Until then, Google TV is opening because the TV turned on, not because the user chose it. */
    private var turningOnUntil = 0L

    private val power = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> asleep = true
                Intent.ACTION_SCREEN_ON -> {
                    asleep = false
                    turningOnUntil = SystemClock.elapsedRealtime() + TURNING_ON_MS
                }
                GOOGLE_TV_CHOSEN -> {
                    asleep = false
                    turningOnUntil = 0
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        filter.addAction(Intent.ACTION_SCREEN_ON)
        filter.addAction(GOOGLE_TV_CHOSEN)
        registerReceiver(power, filter, RECEIVER_NOT_EXPORTED)
    }

    override fun onServiceConnected() {
        // After a restart the TV shows Google TV first, so open Glowhome over it once.
        if (SystemClock.elapsedRealtime() < JUST_STARTED_MS) {
            turningOnUntil = SystemClock.elapsedRealtime() + TURNING_ON_MS
            openLauncher()
        }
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
        unregisterReceiver(power)
        launcher.shutdown()
        super.onDestroy()
    }

    /** The TV opens Google TV when it turns on, and Google TV opens itself again some seconds later. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName != GOOGLE_TV || event.className?.endsWith(".HomeActivity") != true) return
        val awake = getSystemService(PowerManager::class.java).isInteractive
        if (awake && (asleep || SystemClock.elapsedRealtime() < turningOnUntil)) launcher.execute(::openLauncher)
    }

    override fun onInterrupt() = Unit

    companion object {
        /** Sent by Glowhome before it opens Google TV, so this service leaves it open. */
        const val GOOGLE_TV_CHOSEN = "com.example.tvdashboard.GOOGLE_TV_CHOSEN"

        private const val JUST_STARTED_MS = 3 * 60_000L
        private const val TURNING_ON_MS = 30_000L
    }
}
