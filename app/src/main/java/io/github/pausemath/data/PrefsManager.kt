package io.github.pausemath.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import io.github.pausemath.ui.LauncherActivity

object PrefsManager {
    private const val PREF_NAME = "pausemath_prefs"
    private const val KEY_MONITORED = "monitored_packages"
    private const val KEY_ESSENTIALS = "essential_packages"
    private const val KEY_COOLDOWN_MINUTES = "cooldown_minutes"
    private const val KEY_HARDCORE_TWO_DIGIT = "hardcore_two_digit"
    private const val KEY_GRAYSCALE = "launcher_grayscale"
    private const val KEY_TEXT_ONLY = "launcher_text_only"
    private const val KEY_SHUFFLE_SEED = "launcher_shuffle_seed"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getMonitoredPackages(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_MONITORED, emptySet())?.toSet() ?: emptySet()

    fun setMonitored(context: Context, packageName: String, monitored: Boolean) {
        val updated = getMonitoredPackages(context).toMutableSet()
        if (monitored) updated.add(packageName) else updated.remove(packageName)
        prefs(context).edit().putStringSet(KEY_MONITORED, updated).apply()
    }

    fun getEssentialPackages(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_ESSENTIALS, emptySet())?.toSet() ?: emptySet()

    fun setEssential(context: Context, packageName: String, essential: Boolean) {
        val updated = getEssentialPackages(context).toMutableSet()
        if (essential) updated.add(packageName) else updated.remove(packageName)
        prefs(context).edit().putStringSet(KEY_ESSENTIALS, updated).apply()
    }

    fun getCooldownMinutes(context: Context): Int =
        prefs(context).getInt(KEY_COOLDOWN_MINUTES, 15)

    fun setCooldownMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_COOLDOWN_MINUTES, minutes).apply()
    }

    fun isHardcoreTwoDigit(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HARDCORE_TWO_DIGIT, false)

    fun setHardcoreTwoDigit(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HARDCORE_TWO_DIGIT, enabled).apply()
    }

    fun isGrayscaleMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_GRAYSCALE, true)

    fun setGrayscaleMode(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_GRAYSCALE, enabled).apply()
    }

    fun isTextOnlyMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TEXT_ONLY, false)

    fun setTextOnlyMode(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_TEXT_ONLY, enabled).apply()
    }

    fun getShuffleSeed(context: Context): Long =
        prefs(context).getLong(KEY_SHUFFLE_SEED, System.currentTimeMillis())

    fun bumpShuffleSeed(context: Context): Long {
        val newSeed = System.nanoTime() xor System.currentTimeMillis()
        prefs(context).edit().putLong(KEY_SHUFFLE_SEED, newSeed).apply()
        return newSeed
    }

    fun isLauncherComponentEnabled(context: Context): Boolean {
        val component = ComponentName(context, LauncherActivity::class.java)
        val state = context.packageManager.getComponentEnabledSetting(component)
        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    fun setLauncherComponentEnabled(context: Context, enabled: Boolean) {
        val component = ComponentName(context, LauncherActivity::class.java)
        val newState = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        context.packageManager.setComponentEnabledSetting(
            component,
            newState,
            PackageManager.DONT_KILL_APP
        )
    }
}
