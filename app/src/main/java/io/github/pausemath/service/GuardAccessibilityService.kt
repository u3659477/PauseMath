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
import io.github.pausemath.data.PrefsManager
import io.github.pausemath.engine.EntryDecision
import io.github.pausemath.engine.GuardStateManager
import io.github.pausemath.engine.MathGenerator
import io.github.pausemath.engine.TickResult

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
                    showMathGate(
                        pkg = pkg,
                        level = result.nextLevel,
                        title = "约定的 ${result.chosenMinutes} 分钟已到",
                        subtitle = "还想继续刷？先算对下面这道题"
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
                    // Every phone unlock triggers a new shuffle order for the anti-muscle-memory launcher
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

        // Ignore self, SystemUI transient shades/volume bars, and keyboards (IMEs)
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
            // Switched away to another app (Home, WeChat, Calculator, etc.)
            if (activeMonitoredPkg != null || overlayController.isMainOverlayShowing) {
                stopTickingAndPause()
                overlayController.dismissAll()
                overlayTargetPkg = null
            }
        }
    }

    private fun handleMonitoredForeground(pkg: String) {
        // Already actively running and ticking for this exact app
        if (activeMonitoredPkg == pkg && !overlayController.isMainOverlayShowing) {
            return
        }
        // Overlay is already blocking this exact app
        if (overlayTargetPkg == pkg && overlayController.isMainOverlayShowing) {
            return
        }

        stopTickingAndPause()

        val cooldownMins = PrefsManager.getCooldownMinutes(this)
        when (val decision = GuardStateManager.onAppEntered(pkg, cooldownMins)) {
            is EntryDecision.AllowContinue -> {
                overlayController.dismissMainOverlay()
                overlayTargetPkg = null
                startTicking(pkg)
            }
            is EntryDecision.AskContract -> {
                showContractGate(pkg)
            }
            is EntryDecision.RequireMath -> {
                val minsLeft = (decision.remainingCooldownSeconds + 59) / 60
                val title = if (decision.isCooldownReentry) {
                    "冷却期内再次打开（剩约 $minsLeft 分钟）"
                } else {
                    "约定时间已用完"
                }
                val subtitle = if (decision.isCooldownReentry) {
                    "刚刷完不久，先冷静算一题再决定"
                } else {
                    "还想继续刷？先算对下面这道题"
                }
                showMathGate(
                    pkg = pkg,
                    level = decision.nextLevel,
                    title = title,
                    subtitle = subtitle
                )
            }
        }
    }

    private fun showContractGate(pkg: String) {
        val appName = AppInfoHelper.getAppLabel(this, pkg)
        val appIcon = AppInfoHelper.getAppIcon(this, pkg)
        overlayTargetPkg = pkg

        overlayController.showContractOverlay(
            appName = appName,
            appIcon = appIcon,
            onSelectFreeMinutes = { mins ->
                overlayTargetPkg = null
                GuardStateManager.startContract(pkg, mins)
                startTicking(pkg)
            },
            onSelectLongMinutes = { mins ->
                // 20-minute contract requires solving 1 quick warmup problem upfront
                val hardcore = PrefsManager.isHardcoreTwoDigit(this)
                overlayController.showMathOverlay(
                    appName = appName,
                    titleText = "申请 $mins 分钟长时体验",
                    subtitleText = "先做一道清醒题作为入场券",
                    level = 0,
                    hardcoreTwoDigit = hardcore,
                    totalQuestions = 1,
                    rewardMinutes = mins,
                    onSolved = {
                        overlayTargetPkg = null
                        GuardStateManager.startContract(pkg, mins)
                        startTicking(pkg)
                    },
                    onLeave = {
                        overlayTargetPkg = null
                        goHomeSafely()
                    }
                )
            },
            onLeave = {
                overlayTargetPkg = null
                goHomeSafely()
            }
        )
    }

    private fun showMathGate(pkg: String, level: Int, title: String, subtitle: String) {
        val appName = AppInfoHelper.getAppLabel(this, pkg)
        val hardcore = PrefsManager.isHardcoreTwoDigit(this)
        val totalQ = MathGenerator.questionsRequiredForLevel(level)
        val rewardMins = MathGenerator.extensionMinutesForLevel(level)
        overlayTargetPkg = pkg

        overlayController.showMathOverlay(
            appName = appName,
            titleText = title,
            subtitleText = subtitle,
            level = level,
            hardcoreTwoDigit = hardcore,
            totalQuestions = totalQ,
            rewardMinutes = rewardMins,
            onSolved = {
                overlayTargetPkg = null
                GuardStateManager.grantMathExtension(pkg, level)
                startTicking(pkg)
            },
            onLeave = {
                overlayTargetPkg = null
                goHomeSafely()
            }
        )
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
