package io.github.pausemath.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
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

    private lateinit var overlayController: OverlayController
    private val handler = Handler(Looper.getMainLooper())

    private var activeMonitoredPkg: String? = null
    private var overlayTargetPkg: String? = null
    private var leavingUntilElapsedMs: Long = 0L
    private var imePackages: Set<String> = emptySet()

    private val tickRunnable = object : Runnable {
        override fun run() {
            val pkg = activeMonitoredPkg ?: return
            if (!isScreenInteractive()) {
                GuardStateManager.onAppPaused(pkg)
                overlayController.hideWarningPill()
                return
            }
            if (overlayController.isMainOverlayShowing) {
                return
            }

            val cooldownMins = PrefsManager.getCooldownMinutes(this@GuardAccessibilityService)
            when (val result = GuardStateManager.tickActive(pkg, 1000L, cooldownMins)) {
                is TickResult.Running -> {
                    overlayController.hideWarningPill()
                    handler.postDelayed(this, 1000L)
                }
                is TickResult.Warning -> {
                    overlayController.showWarningPill(result.secondsLeft)
                    handler.postDelayed(this, 1000L)
                }
                is TickResult.TimedOut -> {
                    overlayController.hideWarningPill()
                    showChallengeGate(
                        pkg = pkg,
                        level = result.nextLevel,
                        title = "约定的 ${result.chosenMinutes} 分钟已到",
                        subtitle = "已触发全戒断区共享冷却，还想续刷请先通过挑战",
                        customRewardMinutes = null
                    )
                }
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    stopTickingAndPause()
                    overlayController.dismissAll()
                    overlayTargetPkg = null
                }
                Intent.ACTION_USER_PRESENT -> {
                    PrefsManager.bumpShuffleSeed(this@GuardAccessibilityService)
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
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        stopTickingAndPause()
        if (::overlayController.isInitialized) {
            overlayController.dismissAll()
        }
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onInterrupt() {
        stopTickingAndPause()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!isScreenInteractive()) return

        val rawPkg = rootInActiveWindow?.packageName?.toString()
            ?: event.packageName?.toString()
            ?: return

        if (rawPkg == packageName) return
        if (rawPkg == "com.android.systemui") return
        if (imePackages.contains(rawPkg)) return
        if (AppInfoHelper.isProtectedSystemPackage(rawPkg)) {
            if (activeMonitoredPkg != null || overlayController.isMainOverlayShowing) {
                stopTickingAndPause()
                overlayController.dismissAll()
                overlayTargetPkg = null
            }
            return
        }

        if (SystemClock.elapsedRealtime() < leavingUntilElapsedMs) return

        val monitored = PrefsManager.getMonitoredPackages(this)
        if (monitored.contains(rawPkg)) {
            handleMonitoredForeground(rawPkg)
        } else {
            if (activeMonitoredPkg != null || overlayController.isMainOverlayShowing) {
                stopTickingAndPause()
                overlayController.dismissAll()
                overlayTargetPkg = null
            }
        }
    }

    private fun handleMonitoredForeground(pkg: String) {
        if (activeMonitoredPkg == pkg && !overlayController.isMainOverlayShowing) {
            return
        }
        if (overlayTargetPkg == pkg && overlayController.isMainOverlayShowing) {
            return
        }

        stopTickingAndPause()

        val cooldownMins = PrefsManager.getCooldownMinutes(this)
        val lateNight = PrefsManager.isLateNightHardcoreNow(this)

        when (val decision = GuardStateManager.onAppEntered(pkg, cooldownMins, lateNight)) {
            is EntryDecision.AllowContinue -> {
                overlayController.dismissMainOverlay()
                overlayTargetPkg = null
                startTicking(pkg)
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
                GuardStateManager.startContract(pkg, mins)
                startTicking(pkg)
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
            if (customRewardMinutes != null && level <= 0) {
                GuardStateManager.startContract(pkg, customRewardMinutes)
            } else {
                GuardStateManager.grantChallengeExtension(pkg, level, customRewardMinutes)
            }
            startTicking(pkg)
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

    private fun startTicking(pkg: String) {
        activeMonitoredPkg = pkg
        handler.removeCallbacks(tickRunnable)
        handler.postDelayed(tickRunnable, 1000L)
    }

    private fun stopTickingAndPause() {
        handler.removeCallbacks(tickRunnable)
        activeMonitoredPkg?.let { GuardStateManager.onAppPaused(it) }
        activeMonitoredPkg = null
        if (::overlayController.isInitialized) {
            overlayController.hideWarningPill()
        }
    }

    private fun goHomeSafely() {
        leavingUntilElapsedMs = SystemClock.elapsedRealtime() + 1500L
        stopTickingAndPause()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isInteractive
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
