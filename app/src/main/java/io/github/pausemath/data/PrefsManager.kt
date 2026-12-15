package io.github.pausemath.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import io.github.pausemath.ui.LauncherActivity
import java.util.Calendar
import java.util.Locale

enum class ChallengeMode(val key: String, val label: String, val desc: String) {
    MATH("MATH", "数学题", "心算防沉迷，越刷越难"),
    FLASHCARD("FLASHCARD", "闪卡词典", "四选一背词，选错重置进度"),
    MIXED("MIXED", "数学 + 闪卡混合", "随机切换心算与闪卡词典"),
    BREATH("BREATH", "慢呼吸 10 秒", "长按深呼吸 10 秒，松手重来");

    companion object {
        fun fromKey(key: String?): ChallengeMode =
            entries.firstOrNull { it.key == key } ?: MATH
    }
}

object PrefsManager {
    private const val PREF_NAME = "pausemath_prefs"
    private const val KEY_MONITORED = "monitored_packages"
    private const val KEY_ESSENTIALS = "essential_packages"
    private const val KEY_COOLDOWN_MINUTES = "cooldown_minutes"
    private const val KEY_HARDCORE_TWO_DIGIT = "hardcore_two_digit"

    // Fixed built-in late-night hardcore window (always active, customizable hours)
    private const val KEY_LATE_NIGHT_START = "late_night_start_hour"
    private const val KEY_LATE_NIGHT_END = "late_night_end_hour"

    // Optional contract anti-blind-tap & nudges
    private const val KEY_SHUFFLE_CONTRACT_OPTIONS = "shuffle_contract_options"
    private const val KEY_CALM_LOCK_ENABLED = "calm_lock_enabled"
    private const val KEY_FOLD_LONG_OPTIONS = "fold_long_options"
    private const val KEY_SELF_REMINDER = "self_reminder_text"
    private const val KEY_INTENT_TAG_ENABLED = "intent_tag_enabled"

    // Challenge mode & active flashcard decks
    private const val KEY_CHALLENGE_MODE = "challenge_mode"
    private const val KEY_ACTIVE_DECK_IDS = "active_deck_ids"

    // Launcher preferences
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

    // Late-night hardcore schedule (built-in, default 23:00 - 02:00)
    fun getLateNightStartHour(context: Context): Int =
        prefs(context).getInt(KEY_LATE_NIGHT_START, 23)

    fun setLateNightStartHour(context: Context, hour: Int) {
        prefs(context).edit().putInt(KEY_LATE_NIGHT_START, hour.coerceIn(0, 23)).apply()
    }

    fun getLateNightEndHour(context: Context): Int =
        prefs(context).getInt(KEY_LATE_NIGHT_END, 2)

    fun setLateNightEndHour(context: Context, hour: Int) {
        prefs(context).edit().putInt(KEY_LATE_NIGHT_END, hour.coerceIn(0, 23)).apply()
    }

    fun isLateNightHardcoreNow(context: Context): Boolean {
        val start = getLateNightStartHour(context)
        val end = getLateNightEndHour(context)
        if (start == end) return false
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (start < end) {
            hour in start until end
        } else {
            hour >= start || hour < end
        }
    }

    fun formatLateNightWindow(context: Context): String {
        val s = getLateNightStartHour(context)
        val e = getLateNightEndHour(context)
        return String.format(Locale.US, "%02d:00 - %02d:00", s, e)
    }

    // Optional contract features
    fun isShuffleContractOptions(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHUFFLE_CONTRACT_OPTIONS, true)

    fun setShuffleContractOptions(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHUFFLE_CONTRACT_OPTIONS, enabled).apply()
    }

    fun isCalmLockEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CALM_LOCK_ENABLED, true)

    fun setCalmLockEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_CALM_LOCK_ENABLED, enabled).apply()
    }

    fun isFoldLongOptions(context: Context): Boolean =
        prefs(context).getBoolean(KEY_FOLD_LONG_OPTIONS, false)

    fun setFoldLongOptions(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_FOLD_LONG_OPTIONS, enabled).apply()
    }

    fun getSelfReminder(context: Context): String =
        prefs(context).getString(KEY_SELF_REMINDER, "")?.trim() ?: ""

    fun setSelfReminder(context: Context, text: String) {
        prefs(context).edit().putString(KEY_SELF_REMINDER, text.trim()).apply()
    }

    fun isIntentTagEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_INTENT_TAG_ENABLED, false)

    fun setIntentTagEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_INTENT_TAG_ENABLED, enabled).apply()
    }

    // Challenge Mode
    fun getChallengeMode(context: Context): ChallengeMode =
        ChallengeMode.fromKey(prefs(context).getString(KEY_CHALLENGE_MODE, ChallengeMode.MATH.key))

    fun setChallengeMode(context: Context, mode: ChallengeMode) {
        prefs(context).edit().putString(KEY_CHALLENGE_MODE, mode.key).apply()
    }

    fun getActiveDeckIds(context: Context): Set<String> {
        val raw = prefs(context).getStringSet(KEY_ACTIVE_DECK_IDS, null)
        return raw?.toSet() ?: setOf(FlashcardRepository.BUILTIN_DECK_ID)
    }

    fun setActiveDeckIds(context: Context, ids: Set<String>) {
        prefs(context).edit().putStringSet(KEY_ACTIVE_DECK_IDS, ids.toSet()).apply()
    }

    // Launcher settings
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
