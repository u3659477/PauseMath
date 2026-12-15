package io.github.pausemath.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import io.github.pausemath.data.AppInfoHelper
import io.github.pausemath.data.ChallengeMode
import io.github.pausemath.data.PrefsManager
import io.github.pausemath.data.StatsManager
import io.github.pausemath.engine.EntryDecision
import io.github.pausemath.engine.GuardStateManager
import io.github.pausemath.engine.MathGenerator
import io.github.pausemath.engine.TickResult
import kotlin.random.Random

class GuardAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private sealed class ForegroundState {
        data class MonitoredVisible(val pkg: String) : ForegroundState()
        data class OtherAppVisible(val pkg: String) : ForegroundState()
        data object Ambiguous : ForegroundState()
    }

    private lateinit var overlayController: OverlayController
    private val handler = Handler(Looper.getMainLooper())

    private var activeMonitoredPkg: String? = null
    private var overlayTargetPkg: String? = null
    private var leavingUntilElapsedMs: Long = 0L
    private var imePackages: Set<String> = emptySet()

    private var watchdogRunning: Boolean = false
    private var nonMonitoredStreak: Int = 0
    private var ambiguousStreak: Int = 0

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) {
                watchdogRunning = false
                return
            }
            if (!isScreenInteractive()) {
                watchdogRunning = false
                pauseActiveSession()
                return
            }

            // Keep watchdog alive continuously while screen is interactive
            handler.postDelayed(this, 1000L)

            if (isDeviceLocked()) {
                pauseActiveSession()
                return
            }

            if (SystemClock.elapsedRealtime() < leavingUntilElapsedMs) {
                return
            }

            val monitored = PrefsManager.getMonitoredPackages(this@GuardAccessibilityService)
            if (monitored.isEmpty()) {
                pauseActiveSession()
                if (overlayController.isMainOverlayShowing) {
                    overlayController.dismissAll()
                    overlayTargetPkg = null
                }
                return
            }

            when (val fg = detectForeground(monitored)) {
                is ForegroundState.MonitoredVisible -> {
                    nonMonitoredStreak = 0
                    ambiguousStreak = 0
                    val pkg = fg.pkg

                    if (overlayController.isMainOverlayShowing) {
                        if (overlayTargetPkg != pkg) {
                            handleMonitoredForeground(pkg)
                        }
                    } else {
                        if (activeMonitoredPkg == pkg) {
                            val cooldownMins = PrefsManager.getCooldownMinutes(this@GuardAccessibilityService)
                            when (val tick = GuardStateManager.tickActive(pkg, cooldownMins)) {
                                is TickResult.Running -> {
                                    overlayController.hideWarningPill()
                                }
                                is TickResult.Warning -> {
                                    overlayController.showWarningPill(tick.secondsLeft)
                                }
                                is TickResult.TimedOut -> {
                                    activeMonitoredPkg = null
                                    overlayController.hideWarningPill()
                                    showChallengeGate(
                                        pkg = pkg,
                                        level = tick.nextLevel,
                                        title = "约定的 ${tick.chosenMinutes} 分钟已到",
                                        subtitle = "已触发全戒断区共享冷却，还想续刷请先通过挑战",
                                        customRewardMinutes = null
                                    )
                                }
                                is TickResult.NoSession -> {
                                    activeMonitoredPkg = null
                                    handleMonitoredForeground(pkg)
                                }
                            }
                        } else {
                            // User entered or unlocked straight back into a monitored app
                            handleMonitoredForeground(pkg)
                        }
                    }
                }

                is ForegroundState.OtherAppVisible -> {
                    ambiguousStreak = 0
                    nonMonitoredStreak++
                    // Wait 2 consecutive checks so transient popups or overlay transitions never kill active timers
                    if (nonMonitoredStreak >= 2) {
                        pauseActiveSession()
                        if (overlayController.isMainOverlayShowing) {
                            overlayController.dismissAll()
                            overlayTargetPkg = null
                        }
                    }
                }

                is ForegroundState.Ambiguous -> {
                    nonMonitoredStreak = 0
                    // If our fullscreen overlay is showing, keep it firmly on screen
                    if (overlayController.isMainOverlayShowing) {
                        return
                    }
                    // If user is actively in a monitored app and a toast/sidebar briefly took focus, keep ticking up to 5s
                    val currentActive = activeMonitoredPkg
                    if (currentActive != null) {
                        ambiguousStreak++
                        if (ambiguousStreak <= 5) {
                            val cooldownMins = PrefsManager.getCooldownMinutes(this@GuardAccessibilityService)
                            when (val tick = GuardStateManager.tickActive(currentActive, cooldownMins)) {
                                is TickResult.Running -> overlayController.hideWarningPill()
                                is TickResult.Warning -> overlayController.showWarningPill(tick.secondsLeft)
                                is TickResult.TimedOut -> {
                                    activeMonitoredPkg = null
                                    overlayController.hideWarningPill()
                                    showChallengeGate(
                                        pkg = currentActive,
                                        level = tick.nextLevel,
                                        title = "约定的 ${tick.chosenMinutes} 分钟已到",
                                        subtitle = "已触发全戒断区共享冷却，还想续刷请先通过挑战",
                                        customRewardMinutes = null
                                    )
                                }
                                is TickResult.NoSession -> {
                                    activeMonitoredPkg = null
                                }
                            }
                        } else {
                            pauseActiveSession()
                        }
                    }
                }
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    stopWatchdog()
                    pauseActiveSession()
                    if (::overlayController.isInitialized) {
                        overlayController.dismissAll()
                    }
                    overlayTargetPkg = null
                }
                Intent.ACTION_SCREEN_ON -> {
                    nonMonitoredStreak = 0
                    ambiguousStreak = 0
                    ensureWatchdogRunning(delayMs = 500L)
                }
                Intent.ACTION_USER_PRESENT -> {
                    PrefsManager.bumpShuffleSeed(this@GuardAccessibilityService)
                    nonMonitoredStreak = 0
                    ambiguousStreak = 0
                    ensureWatchdogRunning(delayMs = 300L)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        overlayController = OverlayController(this)
        refreshImePackages()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )

        if (isScreenInteractive()) {
            ensureWatchdogRunning(delayMs = 500L)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        stopWatchdog()
        pauseActiveSession()
        if (::overlayController.isInitialized) {
            overlayController.dismissAll()
        }
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onInterrupt() {
        pauseActiveSession()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!isScreenInteractive()) return

        // Always make sure the 1s watchdog is alive whenever any accessibility event arrives
        ensureWatchdogRunning(delayMs = 1000L)

        if (isDeviceLocked()) return
        if (SystemClock.elapsedRealtime() < leavingUntilElapsedMs) return

        val rawPkg = event.packageName?.toString()
            ?: rootInActiveWindow?.packageName?.toString()
            ?: return

        if (rawPkg == packageName) return
        if (rawPkg == "com.android.systemui" || rawPkg == "android") return
        if (imePackages.contains(rawPkg)) return

        // Never obstruct emergency dialer or system Settings
        if (AppInfoHelper.isProtectedSystemPackage(rawPkg)) {
            pauseActiveSession()
            if (overlayController.isMainOverlayShowing) {
                overlayController.dismissAll()
                overlayTargetPkg = null
            }
            return
        }

        val monitored = PrefsManager.getMonitoredPackages(this)
        if (monitored.contains(rawPkg)) {
            nonMonitoredStreak = 0
            ambiguousStreak = 0
            handleMonitoredForeground(rawPkg)
        } else if (overlayController.isMainOverlayShowing) {
            // If user swiped Home or switched away to a real non-monitored app while overlay is up, dismiss responsively
            val fg = detectForeground(monitored)
            if (fg is ForegroundState.OtherAppVisible) {
                pauseActiveSession()
                overlayController.dismissAll()
                overlayTargetPkg = null
            }
        }
    }

    private fun detectForeground(monitored: Set<String>): ForegroundState {
        // 1. Inspect all interactive application windows (defeats split-screen & ignores system HUD/toasts)
        val appPackages = LinkedHashSet<String>()
        try {
            val winList = windows
            if (winList != null) {
                for (w in winList) {
                    if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                    val root = try {
                        w.root
                    } catch (_: Exception) {
                        null
                    }
                    val pkg = root?.packageName?.toString()
                    if (!pkg.isNullOrBlank() &&
                        pkg != packageName &&
                        pkg != "com.android.systemui" &&
                        pkg != "android" &&
                        !imePackages.contains(pkg)
                    ) {
                        appPackages.add(pkg)
                    }
                }
            }
        } catch (_: Exception) {
        }

        for (pkg in appPackages) {
            if (monitored.contains(pkg)) {
                return ForegroundState.MonitoredVisible(pkg)
            }
        }
        if (appPackages.isNotEmpty()) {
            return ForegroundState.OtherAppVisible(appPackages.first())
        }

        // 2. Fallback to rootInActiveWindow
        val rootPkg = try {
            rootInActiveWindow?.packageName?.toString()
        } catch (_: Exception) {
            null
        }
        if (!rootPkg.isNullOrBlank() &&
            rootPkg != packageName &&
            rootPkg != "com.android.systemui" &&
            rootPkg != "android" &&
            !imePackages.contains(rootPkg)
        ) {
            return if (monitored.contains(rootPkg)) {
                ForegroundState.MonitoredVisible(rootPkg)
            } else {
                ForegroundState.OtherAppVisible(rootPkg)
            }
        }

        return ForegroundState.Ambiguous
    }

    private fun handleMonitoredForeground(pkg: String) {
        if (activeMonitoredPkg == pkg && !overlayController.isMainOverlayShowing) {
            return
        }
        if (overlayTargetPkg == pkg && overlayController.isMainOverlayShowing) {
            return
        }

        // Pause any previous monitored app if switching directly between two monitored apps
        if (activeMonitoredPkg != null && activeMonitoredPkg != pkg) {
            pauseActiveSession()
        }

        val cooldownMins = PrefsManager.getCooldownMinutes(this)
        val lateNight = PrefsManager.isLateNightHardcoreNow(this)

        when (val decision = GuardStateManager.onAppEntered(pkg, cooldownMins, lateNight)) {
            is EntryDecision.AllowContinue -> {
                overlayController.dismissMainOverlay()
                overlayTargetPkg = null
                activeMonitoredPkg = pkg
                ensureWatchdogRunning(delayMs = 1000L)
            }
            is EntryDecision.AskContract -> {
                showContractGate(pkg)
            }
            is EntryDecision.RequireChallenge -> {
                val (title, subtitle) = when {
                    decision.isLateNight -> {
                        val win = PrefsManager.formatLateNightWindow(this)
                        "熬夜硬核时段已生效（$win）" to "深夜已取消免费时长，请通过挑战或早点休息"
                    }
                    decision.isCooldownReentry -> {
                        val minsLeft = (decision.remainingCooldownSeconds + 59) / 60
                        val srcName = decision.cooldownSourcePkg?.let {
                            if (it != pkg) AppInfoHelper.getAppLabel(this, it) else null
                        }
                        val sub = if (srcName != null) {
                            "「$srcName」刚刚触发了共享冷却池，切换应用同样需要冷静挑战"
                        } else {
                            "刚刷完不久，先冷静通过挑战再决定要不要继续"
                        }
                        "共享冷却期中（剩约 $minsLeft 分钟）" to sub
                    }
                    else -> {
                        "约定时间已用完" to "还想继续刷？先通过下面的清醒挑战"
                    }
                }
                showChallengeGate(
                    pkg = pkg,
                    level = decision.nextLevel,
                    title = title,
                    subtitle = subtitle,
                    customRewardMinutes = null
                )
            }
        }
    }

    private fun showContractGate(pkg: String) {
        val appName = AppInfoHelper.getAppLabel(this, pkg)
        val appIcon = AppInfoHelper.getAppIcon(this, pkg)
        overlayTargetPkg = pkg

        val config = ContractConfig(
            shuffleOptions = PrefsManager.isShuffleContractOptions(this),
            calmLockEnabled = PrefsManager.isCalmLockEnabled(this),
            foldLongOptions = PrefsManager.isFoldLongOptions(this),
            selfReminder = PrefsManager.getSelfReminder(this),
            intentTagEnabled = PrefsManager.isIntentTagEnabled(this)
        )

        overlayController.showContractOverlay(
            appName = appName,
            appIcon = appIcon,
            config = config,
            onSelectFreeMinutes = { mins ->
                overlayTargetPkg = null
                nonMonitoredStreak = 0
                ambiguousStreak = 0
                GuardStateManager.startContract(pkg, mins)
                activeMonitoredPkg = pkg
                ensureWatchdogRunning(delayMs = 1000L)
            },
            onSelectChallengeMinutes = { mins ->
                showChallengeGate(
                    pkg = pkg,
                    level = 0,
                    title = "申请 $mins 分钟使用时长",
                    subtitle = "先完成一道清醒挑战作为入场券",
                    customRewardMinutes = mins
                )
            },
            onLeave = {
                overlayTargetPkg = null
                StatsManager.recordVoluntaryLeave(this)
                goHomeSafely()
            }
        )
    }

    private fun showChallengeGate(
        pkg: String,
        level: Int,
        title: String,
        subtitle: String,
        customRewardMinutes: Int?
    ) {
        val appName = AppInfoHelper.getAppLabel(this, pkg)
        val mode = PrefsManager.getChallengeMode(this)
        val rewardMins = customRewardMinutes ?: MathGenerator.extensionMinutesForLevel(level)
        overlayTargetPkg = pkg

        val resolvedMode = when (mode) {
            ChallengeMode.MIXED -> if (Random.nextBoolean()) ChallengeMode.MATH else ChallengeMode.FLASHCARD
            else -> mode
        }

        val onSolvedAction = {
            overlayTargetPkg = null
            nonMonitoredStreak = 0
            ambiguousStreak = 0
            if (customRewardMinutes != null && level <= 0) {
                GuardStateManager.startContract(pkg, customRewardMinutes)
            } else {
                GuardStateManager.grantChallengeExtension(pkg, level, customRewardMinutes)
            }
            activeMonitoredPkg = pkg
            ensureWatchdogRunning(delayMs = 1000L)
        }

        val onLeaveAction = {
            overlayTargetPkg = null
            StatsManager.recordChallengeDeterred(this)
            goHomeSafely()
        }

        when (resolvedMode) {
            ChallengeMode.FLASHCARD -> {
                val totalQ = MathGenerator.flashcardQuestionsRequiredForLevel(level)
                overlayController.showFlashcardOverlay(
                    appName = appName,
                    titleText = title,
                    subtitleText = subtitle,
                    totalQuestions = totalQ,
                    rewardMinutes = rewardMins,
                    onSolved = onSolvedAction,
                    onLeave = onLeaveAction
                )
            }
            ChallengeMode.BREATH -> {
                overlayController.showBreathOverlay(
                    appName = appName,
                    titleText = title,
                    subtitleText = subtitle,
                    rewardMinutes = rewardMins,
                    onSolved = onSolvedAction,
                    onLeave = onLeaveAction
                )
            }
            else -> {
                val hardcore = PrefsManager.isHardcoreTwoDigit(this) ||
                    PrefsManager.isLateNightHardcoreNow(this)
                val totalQ = MathGenerator.mathQuestionsRequiredForLevel(level)
                overlayController.showMathOverlay(
                    appName = appName,
                    titleText = title,
                    subtitleText = subtitle,
                    level = level,
                    hardcoreTwoDigit = hardcore,
                    totalQuestions = totalQ,
                    rewardMinutes = rewardMins,
                    onSolved = onSolvedAction,
                    onLeave = onLeaveAction
                )
            }
        }
    }

    private fun ensureWatchdogRunning(delayMs: Long = 1000L) {
        if (!isRunning) return
        if (!watchdogRunning) {
            watchdogRunning = true
            handler.removeCallbacks(watchdogRunnable)
            handler.postDelayed(watchdogRunnable, delayMs)
        }
    }

    private fun stopWatchdog() {
        watchdogRunning = false
        handler.removeCallbacks(watchdogRunnable)
    }

    private fun pauseActiveSession() {
        activeMonitoredPkg?.let { GuardStateManager.onAppPaused(it) }
        activeMonitoredPkg = null
        if (::overlayController.isInitialized) {
            overlayController.hideWarningPill()
        }
    }

    private fun goHomeSafely() {
        leavingUntilElapsedMs = SystemClock.elapsedRealtime() + 1500L
        pauseActiveSession()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isInteractive
    }

    private fun isDeviceLocked(): Boolean {
        return try {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.isKeyguardLocked
        } catch (_: Exception) {
            false
        }
    }

    private fun refreshImePackages() {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imePackages = imm.enabledInputMethodList.mapNotNull { it.packageName }.toSet()
        } catch (_: Exception) {
            imePackages = emptySet()
        }
    }
}
