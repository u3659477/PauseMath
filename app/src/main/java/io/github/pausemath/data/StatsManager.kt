package io.github.pausemath.data

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class BrakeStatsSummary(
    val todayTotal: Int,
    val weekTotal: Int,
    val allTimeTotal: Int,
    val voluntaryLeaves: Int,
    val challengeDeterred: Int,
    val streakDays: Int
)

object StatsManager {
    private const val PREF_NAME = "pausemath_stats"
    private const val KEY_DAILY_JSON = "daily_brake_map"
    private const val KEY_VOLUNTARY_TOTAL = "voluntary_leaves_total"
    private const val KEY_CHALLENGE_TOTAL = "challenge_deterred_total"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private fun dayKey(cal: Calendar): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(cal.time)
    }

    private fun todayKey(): String = dayKey(Calendar.getInstance())

    @Synchronized
    fun recordVoluntaryLeave(context: Context) {
        incrementToday(context, isChallenge = false)
    }

    @Synchronized
    fun recordChallengeDeterred(context: Context) {
        incrementToday(context, isChallenge = true)
    }

    private fun incrementToday(context: Context, isChallenge: Boolean) {
        val p = prefs(context)
        val map = loadDailyMap(context)
        val today = todayKey()
        map.put(today, map.optInt(today, 0) + 1)

        // Prune entries older than 60 days to keep prefs lightweight
        val keys = mutableListOf<String>()
        val iter = map.keys()
        while (iter.hasNext()) keys.add(iter.next())
        if (keys.size > 60) {
            keys.sorted().dropLast(60).forEach { map.remove(it) }
        }

        val editor = p.edit().putString(KEY_DAILY_JSON, map.toString())
        if (isChallenge) {
            editor.putInt(KEY_CHALLENGE_TOTAL, p.getInt(KEY_CHALLENGE_TOTAL, 0) + 1)
        } else {
            editor.putInt(KEY_VOLUNTARY_TOTAL, p.getInt(KEY_VOLUNTARY_TOTAL, 0) + 1)
        }
        editor.apply()
    }

    private fun loadDailyMap(context: Context): JSONObject {
        val raw = prefs(context).getString(KEY_DAILY_JSON, "{}") ?: "{}"
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
    }

    fun getSummary(context: Context): BrakeStatsSummary {
        val p = prefs(context)
        val map = loadDailyMap(context)
        val cal = Calendar.getInstance()
        val todayStr = dayKey(cal)
        val todayCount = map.optInt(todayStr, 0)

        var weekTotal = 0
        for (i in 0..6) {
            val c = Calendar.getInstance()
            c.add(Calendar.DAY_OF_YEAR, -i)
            weekTotal += map.optInt(dayKey(c), 0)
        }

        // Streak days: consecutive days with >= 1 brake (including today or starting yesterday)
        var streak = 0
        val checkCal = Calendar.getInstance()
        if (map.optInt(dayKey(checkCal), 0) == 0) {
            checkCal.add(Calendar.DAY_OF_YEAR, -1)
        }
        for (i in 0..60) {
            if (map.optInt(dayKey(checkCal), 0) > 0) {
                streak++
                checkCal.add(Calendar.DAY_OF_YEAR, -1)
            } else {
                break
            }
        }

        val voluntary = p.getInt(KEY_VOLUNTARY_TOTAL, 0)
        val challenge = p.getInt(KEY_CHALLENGE_TOTAL, 0)

        return BrakeStatsSummary(
            todayTotal = todayCount,
            weekTotal = weekTotal,
            allTimeTotal = voluntary + challenge,
            voluntaryLeaves = voluntary,
            challengeDeterred = challenge,
            streakDays = streak
        )
    }
}
