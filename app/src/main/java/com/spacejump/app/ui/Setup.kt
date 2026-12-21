package com.spacejump.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.spacejump.app.data.SecretStore
import com.spacejump.app.service.SpaceJumpService

object Setup {
    const val TOTAL = 2

    fun accessibilityOn() = SpaceJumpService.instance != null

    /** DOOMDOWN is switched on in Accessibility settings, whether or not its service is running. */
    fun accessibilityEnabled(context: Context): Boolean {
        val enabled = android.provider.Settings.Secure.getString(
            context.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = android.content.ComponentName(context, SpaceJumpService::class.java)
        return enabled.split(':').any { android.content.ComponentName.unflattenFromString(it) == me }
    }

    /** Switched on but not running: Android shows "Not working" for it. */
    fun accessibilityStuck(context: Context) = !accessibilityOn() && accessibilityEnabled(context)

    fun micAllowed(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun notificationsAllowed(context: Context) = android.os.Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun keySaved(secrets: SecretStore) = secrets.openRouterKey.isNotBlank()

    fun missing(context: Context, secrets: SecretStore): List<String> = buildList {
        if (accessibilityStuck(context)) add("Accessibility says Not working: turn DOOMDOWN off and on")
        else if (!accessibilityOn()) add("turn on Accessibility")
        if (!micAllowed(context)) add("allow the microphone")
    }
}
