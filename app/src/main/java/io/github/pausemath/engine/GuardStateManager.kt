package io.github.pausemath.engine

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

data class AppSession(
    var remainingMs: Long = 0L,
    var chosenMinutes: Int = 0,
    var lastActiveElapsedMs: Long = 0L,
    var lastTickElapsedMs: Long = 0L
)

sealed class EntryDecision {
    data class AllowContinue(val remainingMs: Long) : EntryDecision()
    data object AskContract : EntryDecision()
    data class RequireChallenge(
        val nextLevel: Int,
        val remainingCooldownSeconds: Int,
        val isCooldownReentry: Boolean,
        val isLateNight: Boolean,
        val cooldownSourcePkg: String?,
        val previousChosenMinutes: Int
    ) : EntryDecision()
}

sealed class TickResult {
    data object Running : TickResult()
    data object NoSession : TickResult()
    data class Warning(val secondsLeft: Int) : TickResult()
    data class TimedOut(val chosenMinutes: Int, val nextLevel: Int) : TickResult()
}

object GuardStateManager {
    private val sessions = ConcurrentHashMap<String, AppSession>()

    // Global Shared Cooldown Pool across ALL monitored apps
    private var globalCooldownEndsAtElapsedMs: Long = 0L
    private var globalStreakLevel: Int = 0
    private var lastTimedOutPkg: String? = null
    private var lastAnyMonitoredActiveMs: Long = 0L

    @Synchronized
    fun onAppEntered(
        pkg: String,
        cooldownMinutes: Int,
        isLateNightNow: Boolean
    ): EntryDecision {
        val now = SystemClock.elapsedRealtime()
        val cooldownMs = cooldownMinutes * 60_000L

        // Decay global streak if user stayed away from ALL monitored apps for a full cooldown
        if (lastAnyMonitoredActiveMs > 0L && (now - lastAnyMonitoredActiveMs) >= cooldownMs) {
            if (now >= globalCooldownEndsAtElapsedMs) {
                globalStreakLevel = maxOf(0, globalStreakLevel - 1)
                globalCooldownEndsAtElapsedMs = 0L
                lastTimedOutPkg = null
                sessions.clear()
            }
        }

        // 1. If this exact app already holds an active unexpired time slice, let them continue
        val existing = sessions[pkg]
        if (existing != null && existing.remainingMs > 0L) {
            val awayMs = now - existing.lastActiveElapsedMs
            if (awayMs < cooldownMs) {
                existing.lastActiveElapsedMs = now
                existing.lastTickElapsedMs = now
                lastAnyMonitoredActiveMs = now
                return EntryDecision.AllowContinue(existing.remainingMs)
            } else {
                sessions.remove(pkg)
            }
        }

        // 2. Built-in Late-Night Hardcore Mode: no free durations, immediate challenge
        if (isLateNightNow) {
            return EntryDecision.RequireChallenge(
                nextLevel = maxOf(2, globalStreakLevel + 1),
                remainingCooldownSeconds = 0,
                isCooldownReentry = false,
                isLateNight = true,
                cooldownSourcePkg = null,
                previousChosenMinutes = 0
            )
        }

        // 3. Built-in Shared Cooldown Pool: any recent timeout blocks ALL monitored apps
        if (now < globalCooldownEndsAtElapsedMs) {
            val leftSec = ((globalCooldownEndsAtElapsedMs - now) / 1000L).toInt().coerceAtLeast(1)
            return EntryDecision.RequireChallenge(
                nextLevel = globalStreakLevel + 1,
                remainingCooldownSeconds = leftSec,
                isCooldownReentry = true,
                isLateNight = false,
                cooldownSourcePkg = lastTimedOutPkg,
                previousChosenMinutes = 0
            )
        }

        // Cooldown expired cleanly
        if (globalCooldownEndsAtElapsedMs > 0L && now >= globalCooldownEndsAtElapsedMs) {
            globalCooldownEndsAtElapsedMs = 0L
            lastTimedOutPkg = null
            globalStreakLevel = maxOf(0, globalStreakLevel - 1)
        }

        // 4. Clean entry -> Ask user to sign a time contract
        return EntryDecision.AskContract
    }

    @Synchronized
    fun startContract(pkg: String, minutes: Int) {
        val now = SystemClock.elapsedRealtime()
        sessions[pkg] = AppSession(
            remainingMs = minutes * 60_000L,
            chosenMinutes = minutes,
            lastActiveElapsedMs = now,
            lastTickElapsedMs = now
        )
        lastAnyMonitoredActiveMs = now
    }

    @Synchronized
    fun grantChallengeExtension(pkg: String, solvedLevel: Int, customMinutes: Int? = null) {
        val now = SystemClock.elapsedRealtime()
        globalStreakLevel = maxOf(globalStreakLevel, solvedLevel)
        val extMinutes = customMinutes ?: MathGenerator.extensionMinutesForLevel(solvedLevel)
        sessions[pkg] = AppSession(
            remainingMs = extMinutes * 60_000L,
            chosenMinutes = extMinutes,
            lastActiveElapsedMs = now,
            lastTickElapsedMs = now
        )
        lastAnyMonitoredActiveMs = now
    }

    @Synchronized
    fun tickActive(pkg: String, cooldownMinutes: Int): TickResult {
        val now = SystemClock.elapsedRealtime()
        val s = sessions[pkg] ?: return TickResult.NoSession

        val rawDelta = if (s.lastTickElapsedMs > 0L) (now - s.lastTickElapsedMs) else 1000L
        val deltaMs = rawDelta.coerceIn(0L, 15_000L)

        s.remainingMs = (s.remainingMs - deltaMs).coerceAtLeast(0L)
        s.lastTickElapsedMs = now
        s.lastActiveElapsedMs = now
        lastAnyMonitoredActiveMs = now

        return when {
            s.remainingMs <= 0L -> {
                val chosen = s.chosenMinutes
                // Trigger SHARED cooldown across all monitored apps and clear active slices
                sessions.clear()
                globalCooldownEndsAtElapsedMs = now + cooldownMinutes * 60_000L
                lastTimedOutPkg = pkg
                TickResult.TimedOut(
                    chosenMinutes = chosen,
                    nextLevel = globalStreakLevel + 1
                )
            }
            s.remainingMs <= 15_000L -> {
                TickResult.Warning(((s.remainingMs + 999L) / 1000L).toInt())
            }
            else -> TickResult.Running
        }
    }

    @Synchronized
    fun onAppPaused(pkg: String) {
        val now = SystemClock.elapsedRealtime()
        sessions[pkg]?.let {
            it.lastActiveElapsedMs = now
            it.lastTickElapsedMs = 0L
        }
        lastAnyMonitoredActiveMs = now
    }

    @Synchronized
    fun getLiveStatusText(): String {
        val now = SystemClock.elapsedRealtime()
        if (now < globalCooldownEndsAtElapsedMs) {
            val leftSec = ((globalCooldownEndsAtElapsedMs - now) / 1000L).toInt().coerceAtLeast(1)
            val m = leftSec / 60
            val s = leftSec % 60
            return "共享冷却期生效中（剩 ${m} 分 ${s} 秒 · 当前难度 Lv.${globalStreakLevel + 1}）"
        }
        val activeEntry = sessions.entries.firstOrNull { it.value.remainingMs > 0L }
        if (activeEntry != null) {
            val leftSec = ((activeEntry.value.remainingMs + 999L) / 1000L).toInt()
            val m = leftSec / 60
            val s = leftSec % 60
            return "有进行中的时长契约（剩 ${m} 分 ${s} 秒）"
        }
        return "待机监听中 · 打开黑名单应用即触发"
    }
}
