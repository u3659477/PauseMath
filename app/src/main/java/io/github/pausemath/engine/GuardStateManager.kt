package io.github.pausemath.engine

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

enum class GuardPhase {
    IDLE,
    ACTIVE,
    COOLDOWN
}

data class AppSession(
    var phase: GuardPhase = GuardPhase.IDLE,
    var remainingMs: Long = 0L,
    var chosenMinutes: Int = 0,
    var lastActiveElapsedMs: Long = 0L,
    var cooldownEndsAtElapsedMs: Long = 0L,
    var streakLevel: Int = 0
)

sealed class EntryDecision {
    data class AllowContinue(val remainingMs: Long) : EntryDecision()
    data object AskContract : EntryDecision()
    data class RequireMath(
        val nextLevel: Int,
        val remainingCooldownSeconds: Int,
        val isCooldownReentry: Boolean,
        val previousChosenMinutes: Int
    ) : EntryDecision()
}

sealed class TickResult {
    data object Running : TickResult()
    data class Warning(val secondsLeft: Int) : TickResult()
    data class TimedOut(val chosenMinutes: Int, val nextLevel: Int) : TickResult()
}

object GuardStateManager {
    private val sessions = ConcurrentHashMap<String, AppSession>()

    private fun getOrCreate(pkg: String): AppSession =
        sessions.getOrPut(pkg) { AppSession() }

    @Synchronized
    fun onAppEntered(pkg: String, cooldownMinutes: Int): EntryDecision {
        val now = SystemClock.elapsedRealtime()
        val cooldownMs = cooldownMinutes * 60_000L
        val s = getOrCreate(pkg)

        return when (s.phase) {
            GuardPhase.IDLE -> EntryDecision.AskContract

            GuardPhase.ACTIVE -> {
                val awayMs = now - s.lastActiveElapsedMs
                if (awayMs >= cooldownMs && s.lastActiveElapsedMs > 0L) {
                    // User stayed away for a full cooldown period -> clean reset & difficulty decay
                    s.phase = GuardPhase.IDLE
                    s.remainingMs = 0L
                    s.streakLevel = maxOf(0, s.streakLevel - 1)
                    EntryDecision.AskContract
                } else if (s.remainingMs > 0L) {
                    s.lastActiveElapsedMs = now
                    EntryDecision.AllowContinue(s.remainingMs)
                } else {
                    s.phase = GuardPhase.COOLDOWN
                    s.cooldownEndsAtElapsedMs = now + cooldownMs
                    EntryDecision.RequireMath(
                        nextLevel = s.streakLevel + 1,
                        remainingCooldownSeconds = cooldownMinutes * 60,
                        isCooldownReentry = false,
                        previousChosenMinutes = s.chosenMinutes
                    )
                }
            }

            GuardPhase.COOLDOWN -> {
                if (now >= s.cooldownEndsAtElapsedMs) {
                    s.phase = GuardPhase.IDLE
                    s.remainingMs = 0L
                    s.streakLevel = maxOf(0, s.streakLevel - 1)
                    EntryDecision.AskContract
                } else {
                    val leftSec = ((s.cooldownEndsAtElapsedMs - now) / 1000L).toInt().coerceAtLeast(1)
                    EntryDecision.RequireMath(
                        nextLevel = s.streakLevel + 1,
                        remainingCooldownSeconds = leftSec,
                        isCooldownReentry = true,
                        previousChosenMinutes = s.chosenMinutes
                    )
                }
            }
        }
    }

    @Synchronized
    fun startContract(pkg: String, minutes: Int) {
        val now = SystemClock.elapsedRealtime()
        val s = getOrCreate(pkg)
        s.phase = GuardPhase.ACTIVE
        s.chosenMinutes = minutes
        s.remainingMs = minutes * 60_000L
        s.lastActiveElapsedMs = now
    }

    @Synchronized
    fun grantMathExtension(pkg: String, solvedLevel: Int) {
        val now = SystemClock.elapsedRealtime()
        val s = getOrCreate(pkg)
        s.streakLevel = solvedLevel
        val extMinutes = MathGenerator.extensionMinutesForLevel(solvedLevel)
        s.phase = GuardPhase.ACTIVE
        s.chosenMinutes = extMinutes
        s.remainingMs = extMinutes * 60_000L
        s.lastActiveElapsedMs = now
    }

    @Synchronized
    fun tickActive(pkg: String, deltaMs: Long, cooldownMinutes: Int): TickResult {
        val now = SystemClock.elapsedRealtime()
        val s = getOrCreate(pkg)
        if (s.phase != GuardPhase.ACTIVE) return TickResult.Running

        s.remainingMs = (s.remainingMs - deltaMs).coerceAtLeast(0L)
        s.lastActiveElapsedMs = now

        return when {
            s.remainingMs <= 0L -> {
                s.phase = GuardPhase.COOLDOWN
                s.cooldownEndsAtElapsedMs = now + cooldownMinutes * 60_000L
                TickResult.TimedOut(
                    chosenMinutes = s.chosenMinutes,
                    nextLevel = s.streakLevel + 1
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
        val s = sessions[pkg] ?: return
        if (s.phase == GuardPhase.ACTIVE) {
            s.lastActiveElapsedMs = SystemClock.elapsedRealtime()
        }
    }
}
