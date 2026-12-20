package com.lycaennaa.iosselectall

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView

/**
 * Tiny launcher: only shows whether the accessibility service is on and
 * sends the user to the system accessibility settings to turn it on. The
 * actual behaviour lives in [SelectAllAccessibilityService].
 *
 * The status is polled on a timer (and on resume) because enabling the
 * service happens in a different app, and `onResume` alone misses the
 * moment it is switched on while this activity sits in the background.
 * The "Open accessibility settings" button is always visible; the
 * launcher icon can be hidden, after which the app is reachable only
 * via Settings > Apps > Open (the activity itself stays enabled).
 */
class MainActivity : android.app.Activity() {

    private lateinit var status: TextView
    private lateinit var accessibilitySettingsButton: Button
    private lateinit var hideLauncherButton: Button
    private lateinit var hideLauncherHint: TextView

    private val pollHandler = Handler(Looper.getMainLooper())

    private val statusPoll = object : Runnable {
        override fun run() {
            refreshStatus()
            pollHandler.postDelayed(this, STATUS_POLL_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        accessibilitySettingsButton = findViewById(R.id.accessibility_settings_button)
        hideLauncherButton = findViewById(R.id.hide_launcher_button)
        hideLauncherHint = findViewById(R.id.hide_launcher_hint)
        accessibilitySettingsButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        hideLauncherButton.setOnClickListener {
            val show = !isLauncherIconVisible()
            setLauncherIconEnabled(show)
            refreshLauncherButton()
            if (!show) finish()
        }
    }
    override fun onResume() {
        super.onResume()
        refreshStatus()
        refreshLauncherButton()
        pollHandler.removeCallbacks(statusPoll)
        pollHandler.postDelayed(statusPoll, STATUS_POLL_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        pollHandler.removeCallbacks(statusPoll)
    }

    /** Re-read the service state and update the status text. */
    private fun refreshStatus() {
        status.setText(
            if (isServiceEnabled(this)) R.string.service_enabled else R.string.service_disabled,
        )
    }

    /** Show or hide the launcher icon by toggling the MAIN/LAUNCHER alias. */
    private fun setLauncherIconEnabled(enabled: Boolean) {
        val state = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        packageManager.setComponentEnabledSetting(
            ComponentName(this, "$packageName.$LAUNCHER_ALIAS"),
            state,
            // No DONT_KILL_APP: with it the process (and the launcher's
            // cached icon) survives the disable, leaving a stale icon
            // that taps to a dead component. Killing the process forces
            // the launcher to re-resolve and drop the icon.
            0,
        )
    }

    private fun isLauncherIconVisible(): Boolean =
        packageManager.getComponentEnabledSetting(
            ComponentName(this, "$packageName.$LAUNCHER_ALIAS"),
        ) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    /** Label the toggle after the state it will switch to, and show the
     *  restart caveat only while the icon is visible (i.e. hideable). */
    private fun refreshLauncherButton() {
        val visible = isLauncherIconVisible()
        hideLauncherButton.setText(
            if (visible) R.string.hide_launcher else R.string.show_launcher,
        )
        hideLauncherHint.visibility = if (visible) View.VISIBLE else View.GONE
    }

    companion object {
        private const val STATUS_POLL_INTERVAL_MS = 1_000L
        private const val LAUNCHER_ALIAS = "MainActivityLauncher"
        fun isServiceEnabled(context: Context): Boolean {
            val expected = ComponentName(context, SelectAllAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabledServices.split(':').any { component ->
                runCatching { ComponentName.unflattenFromString(component) }
                    .getOrNull() == expected
            }
        }
    }
}
