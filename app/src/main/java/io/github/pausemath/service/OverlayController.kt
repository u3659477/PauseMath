package io.github.pausemath.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import io.github.pausemath.data.FlashcardRepository
import io.github.pausemath.engine.MathGenerator

data class ContractConfig(
    val shuffleOptions: Boolean,
    val calmLockEnabled: Boolean,
    val foldLongOptions: Boolean,
    val selfReminder: String,
    val intentTagEnabled: Boolean
)

class OverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val overlayHandler = Handler(Looper.getMainLooper())
    private var mainOverlayView: View? = null
    private var warningPillView: View? = null
    private var warningTextView: TextView? = null

    val isMainOverlayShowing: Boolean
        get() = mainOverlayView != null

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics
    ).toInt()

    private fun roundedBg(
        fillColor: Int,
        radiusDp: Int,
        strokeColor: Int? = null,
        strokeDp: Int = 1
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fillColor)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) {
                setStroke(dp(strokeDp), strokeColor)
            }
        }
    }

    private fun canDraw(): Boolean = Settings.canDrawOverlays(context)

    fun dismissMainOverlay() {
        overlayHandler.removeCallbacksAndMessages(null)
        mainOverlayView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
            mainOverlayView = null
        }
    }

    fun hideWarningPill() {
        warningPillView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
            warningPillView = null
            warningTextView = null
        }
    }

    fun dismissAll() {
        dismissMainOverlay()
        hideWarningPill()
    }

    fun showWarningPill(secondsLeft: Int) {
        if (!canDraw()) return
        if (warningPillView != null) {
            warningTextView?.text = "本次约定还剩 ${secondsLeft} 秒"
            return
        }

        val tv = TextView(context).apply {
            text = "本次约定还剩 ${secondsLeft} 秒"
            setTextColor(Color.parseColor("#FFF8E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = roundedBg(
                fillColor = Color.parseColor("#E6263238"),
                radiusDp = 20,
                strokeColor = Color.parseColor("#FFB74D"),
                strokeDp = 1
            )
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }

        try {
            windowManager.addView(tv, params)
            warningPillView = tv
            warningTextView = tv
        } catch (_: Exception) {
        }
    }

    private data class DurationOption(
        val minutes: Int,
        val title: String,
        val subtitle: String,
        val requiresChallenge: Boolean
    )

    fun showContractOverlay(
        appName: String,
        appIcon: Drawable?,
        config: ContractConfig,
        onSelectFreeMinutes: (Int) -> Unit,
        onSelectChallengeMinutes: (Int) -> Unit,
        onLeave: () -> Unit
    ) {
        if (!canDraw()) return
        dismissAll()

        val root = createFullScreenRoot()
        val card = createCardContainer()

        if (appIcon != null) {
            val iconView = ImageView(context).apply {
                setImageDrawable(appIcon)
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(10)
                }
            }
            card.addView(iconView)
        }

        // Optional Self-Reminder banner
        if (config.selfReminder.isNotBlank()) {
            card.addView(TextView(context).apply {
                text = "“${config.selfReminder}”"
                setTextColor(Color.parseColor("#FFD54F"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = roundedBg(
                    fillColor = Color.parseColor("#241F13"),
                    radiusDp = 12,
                    strokeColor = Color.parseColor("#665322")
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(12)
                }
            })
        }

        card.addView(TextView(context).apply {
            text = "打开「$appName」之前"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
        })

        card.addView(TextView(context).apply {
            text = "这次打算刷多久？"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        })

        val subHintView = TextView(context).apply {
            text = if (config.shuffleOptions) {
                "选项已随机打乱，避免大拇指盲点"
            } else {
                "先和自己定个小契约，到点再决定要不要继续"
            }
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(14))
        }
        card.addView(subHintView)

        val optionsHost = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val interactiveOptionViews = mutableListOf<View>()
        var calmLockActive = config.calmLockEnabled

        fun applyCalmLockVisuals() {
            for (v in interactiveOptionViews) {
                v.isEnabled = !calmLockActive
                v.alpha = if (calmLockActive) 0.42f else 1.0f
            }
        }

        fun renderDurationButtons(mode: String) {
            optionsHost.removeAllViews()
            interactiveOptionViews.clear()

            val baseOptions = when (mode) {
                "TASK" -> listOf(
                    DurationOption(2, "2 分钟", "快速查资料 / 回消息", false),
                    DurationOption(5, "5 分钟", "处理完就退出", false),
                    DurationOption(10, "10 分钟", "稍长处理 · 需先做 1 次挑战", true)
                )
                "BORED" -> listOf(
                    DurationOption(2, "2 分钟", "解个闷，见好就收", false),
                    DurationOption(5, "5 分钟", "刷一会儿就放下", false),
                    DurationOption(10, "10 分钟", "无聊长刷 · 需先做挑战", true),
                    DurationOption(20, "20 分钟", "长时娱乐 · 需先做挑战", true)
                )
                else -> listOf(
                    DurationOption(2, "2 分钟", "查个信息 / 回条消息", false),
                    DurationOption(5, "5 分钟", "稍微看看，见好就收", false),
                    DurationOption(10, "10 分钟", "专注放松一会儿", false),
                    DurationOption(20, "20 分钟", "长时使用 · 需先做挑战", true)
                )
            }

            fun buildButtonView(opt: DurationOption): View {
                val bg = if (opt.requiresChallenge) Color.parseColor("#2A2217") else Color.parseColor("#1E293B")
                val border = if (opt.requiresChallenge) Color.parseColor("#FFB74D") else Color.parseColor("#334155")
                val titleColor = if (opt.requiresChallenge) Color.parseColor("#FFD54F") else Color.parseColor("#E2E8F0")
                return createOptionButton(
                    title = opt.title,
                    subtitle = opt.subtitle,
                    bgColor = bg,
                    borderColor = border,
                    titleColor = titleColor
                ) {
                    if (calmLockActive) return@createOptionButton
                    dismissMainOverlay()
                    if (opt.requiresChallenge) {
                        onSelectChallengeMinutes(opt.minutes)
                    } else {
                        onSelectFreeMinutes(opt.minutes)
                    }
                }
            }

            if (config.foldLongOptions) {
                val shortList = baseOptions.filter { it.minutes <= 5 }.let {
                    if (config.shuffleOptions) it.shuffled() else it
                }
                val longList = baseOptions.filter { it.minutes > 5 }.let {
                    if (config.shuffleOptions) it.shuffled() else it
                }

                // Folded long options at the TOP (farther from thumb)
                if (longList.isNotEmpty()) {
                    val longContainer = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        visibility = View.GONE
                    }
                    for (opt in longList) {
                        val v = buildButtonView(opt)
                        interactiveOptionViews.add(v)
                        longContainer.addView(v)
                    }
                    val toggleBtn = TextView(context).apply {
                        text = "需要更长时间（10 / 20 分钟）▾"
                        setTextColor(Color.parseColor("#94A3B8"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        gravity = Gravity.CENTER
                        setPadding(dp(10), dp(8), dp(10), dp(12))
                        setOnClickListener {
                            if (calmLockActive) return@setOnClickListener
                            if (longContainer.visibility == View.GONE) {
                                longContainer.visibility = View.VISIBLE
                                text = "收起长时选项 ▴"
                            } else {
                                longContainer.visibility = View.GONE
                                text = "需要更长时间（10 / 20 分钟）▾"
                            }
                        }
                    }
                    interactiveOptionViews.add(toggleBtn)
                    optionsHost.addView(toggleBtn)
                    optionsHost.addView(longContainer)
                }

                // Short options at the BOTTOM (closest to thumb)
                for (opt in shortList) {
                    val v = buildButtonView(opt)
                    interactiveOptionViews.add(v)
                    optionsHost.addView(v)
                }
            } else {
                val displayList = if (config.shuffleOptions) baseOptions.shuffled() else baseOptions
                for (opt in displayList) {
                    val v = buildButtonView(opt)
                    interactiveOptionViews.add(v)
                    optionsHost.addView(v)
                }
            }

            applyCalmLockVisuals()
        }

        // Optional Intent Quick-Select row
        if (config.intentTagEnabled) {
            val intentRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(12)
                }
            }

            lateinit var taskPill: TextView
            lateinit var boredPill: TextView

            fun updateIntentPills(selected: String) {
                taskPill.background = roundedBg(
                    if (selected == "TASK") Color.parseColor("#16323B") else Color.parseColor("#11161D"),
                    12,
                    if (selected == "TASK") Color.parseColor("#4DD0E1") else Color.parseColor("#2A3342")
                )
                taskPill.setTextColor(
                    if (selected == "TASK") Color.parseColor("#4DD0E1") else Color.parseColor("#94A3B8")
                )
                boredPill.background = roundedBg(
                    if (selected == "BORED") Color.parseColor("#2A2217") else Color.parseColor("#11161D"),
                    12,
                    if (selected == "BORED") Color.parseColor("#FFB74D") else Color.parseColor("#2A3342")
                )
                boredPill.setTextColor(
                    if (selected == "BORED") Color.parseColor("#FFD54F") else Color.parseColor("#94A3B8")
                )
                if (selected == "BORED") {
                    subHintView.text = "无聊刷手机最容易超时，建议选短时长或直接放下"
                } else {
                    subHintView.text = "速战速决，办完正事立刻退出"
                }
                renderDurationButtons(selected)
            }

            taskPill = TextView(context).apply {
                text = "查资料 / 回消息"
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(12), dp(10), dp(12))
                background = roundedBg(Color.parseColor("#11161D"), 12, Color.parseColor("#2A3342"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = dp(6)
                }
                setOnClickListener { updateIntentPills("TASK") }
            }

            boredPill = TextView(context).apply {
                text = "纯属无聊 / 放松"
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(12), dp(10), dp(12))
                background = roundedBg(Color.parseColor("#11161D"), 12, Color.parseColor("#2A3342"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = dp(6)
                }
                setOnClickListener { updateIntentPills("BORED") }
            }

            intentRow.addView(taskPill)
            intentRow.addView(boredPill)
            card.addView(intentRow)

            // Placeholder prompt until intent is chosen
            optionsHost.addView(TextView(context).apply {
                text = "先点选上方打开目的，再选择本次时长"
                setTextColor(Color.parseColor("#64748B"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(20), dp(12), dp(20))
            })
        } else {
            renderDurationButtons("NORMAL")
        }

        card.addView(optionsHost)

        // Calm lock countdown notice
        val calmNotice = TextView(context).apply {
            text = "冷静 1.5 秒后再选择（离开按钮可随时点）"
            setTextColor(Color.parseColor("#4DD0E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            visibility = if (config.calmLockEnabled) View.VISIBLE else View.GONE
            setPadding(0, dp(2), 0, dp(6))
        }
        card.addView(calmNotice)

        // Leave button is ALWAYS immediately clickable!
        card.addView(createLeaveButton("算了，不刷了（返回桌面）") {
            dismissMainOverlay()
            onLeave()
        })

        root.addView(card)
        attachFullScreenView(root)

        if (config.calmLockEnabled) {
            overlayHandler.postDelayed({
                calmLockActive = false
                calmNotice.visibility = View.GONE
                applyCalmLockVisuals()
            }, 1500L)
        }
    }

    fun showMathOverlay(
        appName: String,
        titleText: String,
        subtitleText: String,
        level: Int,
        hardcoreTwoDigit: Boolean,
        totalQuestions: Int,
        rewardMinutes: Int,
        onSolved: () -> Unit,
        onLeave: () -> Unit
    ) {
        if (!canDraw()) return
        dismissAll()

        var solvedCount = 0
        var currentProblem = MathGenerator.generate(level, hardcoreTwoDigit)
        val inputBuffer = StringBuilder()

        val root = createFullScreenRoot()
        val card = createCardContainer()

        val badgeView = TextView(context).apply {
            text = currentProblem.difficultyLabel
            setTextColor(Color.parseColor("#4DD0E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = roundedBg(Color.parseColor("#16323B"), 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        }
        card.addView(badgeView)

        card.addView(TextView(context).apply {
            text = titleText
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })

        card.addView(TextView(context).apply {
            text = "$subtitleText\n算对后可继续使用「$appName」$rewardMinutes 分钟"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(12))
        })

        val progressView = TextView(context).apply {
            text = if (totalQuestions > 1) "进度：第 1 / $totalQuestions 题" else ""
            visibility = if (totalQuestions > 1) View.VISIBLE else View.GONE
            setTextColor(Color.parseColor("#FFB74D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        }
        card.addView(progressView)

        val equationBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = roundedBg(
                fillColor = Color.parseColor("#0F172A"),
                radiusDp = 16,
                strokeColor = Color.parseColor("#334155")
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
        }

        val exprView = TextView(context).apply {
            text = currentProblem.expression
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
        }

        val answerView = TextView(context).apply {
            text = "请输入结果"
            setTextColor(Color.parseColor("#64748B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }

        val errorView = TextView(context).apply {
            text = ""
            setTextColor(Color.parseColor("#F87171"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }

        equationBox.addView(exprView)
        equationBox.addView(answerView)
        equationBox.addView(errorView)
        card.addView(equationBox)

        fun refreshAnswerText() {
            if (inputBuffer.isEmpty()) {
                answerView.text = "请输入结果"
                answerView.setTextColor(Color.parseColor("#64748B"))
            } else {
                answerView.text = inputBuffer.toString()
                answerView.setTextColor(Color.parseColor("#4DD0E1"))
            }
        }

        // Standard fixed numeric keypad (anti-paste, user-friendly layout)
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("清空", "0", "⌫")
        )

        val keypadContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        for (row in rows) {
            val rowLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(8)
                }
            }
            for ((idx, key) in row.withIndex()) {
                val btn = TextView(context).apply {
                    text = key
                    setTextColor(
                        if (key == "清空" || key == "⌫") Color.parseColor("#94A3B8")
                        else Color.WHITE
                    )
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (key == "清空") 15f else 22f)
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    background = roundedBg(Color.parseColor("#1E293B"), 12)
                    layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                        if (idx > 0) leftMargin = dp(8)
                    }
                    setOnClickListener {
                        errorView.text = ""
                        when (key) {
                            "清空" -> inputBuffer.clear()
                            "⌫" -> if (inputBuffer.isNotEmpty()) inputBuffer.deleteCharAt(inputBuffer.length - 1)
                            else -> if (inputBuffer.length < 7) inputBuffer.append(key)
                        }
                        refreshAnswerText()
                    }
                }
                rowLayout.addView(btn)
            }
            keypadContainer.addView(rowLayout)
        }
        card.addView(keypadContainer)

        val submitBtn = TextView(context).apply {
            text = "确认提交"
            setTextColor(Color.parseColor("#0B1117"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = roundedBg(Color.parseColor("#4DD0E1"), 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply {
                topMargin = dp(4)
                bottomMargin = dp(10)
            }
            setOnClickListener {
                val typed = inputBuffer.toString().toIntOrNull()
                if (typed == null) {
                    errorView.text = "请先输入计算结果"
                    return@setOnClickListener
                }
                if (typed == currentProblem.answer) {
                    solvedCount++
                    if (solvedCount >= totalQuestions) {
                        dismissMainOverlay()
                        onSolved()
                    } else {
                        inputBuffer.clear()
                        refreshAnswerText()
                        currentProblem = MathGenerator.generate(level, hardcoreTwoDigit)
                        exprView.text = currentProblem.expression
                        badgeView.text = currentProblem.difficultyLabel
                        progressView.text = "进度：第 ${solvedCount + 1} / $totalQuestions 题"
                        errorView.setTextColor(Color.parseColor("#4ADE80"))
                        errorView.text = "答对了！还剩最后 1 题"
                    }
                } else {
                    inputBuffer.clear()
                    refreshAnswerText()
                    errorView.setTextColor(Color.parseColor("#F87171"))
                    errorView.text = "算错了，深呼吸再算一次（或直接放下手机）"
                }
            }
        }
        card.addView(submitBtn)

        card.addView(createLeaveButton("算了，放下手机（返回桌面）") {
            dismissMainOverlay()
            onLeave()
        })

        root.addView(card)
        attachFullScreenView(root)
    }

    fun showFlashcardOverlay(
        appName: String,
        titleText: String,
        subtitleText: String,
        totalQuestions: Int,
        rewardMinutes: Int,
        onSolved: () -> Unit,
        onLeave: () -> Unit
    ) {
        if (!canDraw()) return
        dismissAll()

        var solvedCount = 0
        var lockedForFeedback = false
        var currentQuestion = FlashcardRepository.generateQuestion(context)

        val root = createFullScreenRoot()
        val card = createCardContainer()

        val badgeView = TextView(context).apply {
            text = "闪卡词典 · ${currentQuestion.deckHint}"
            setTextColor(Color.parseColor("#4DD0E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = roundedBg(Color.parseColor("#16323B"), 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        }
        card.addView(badgeView)

        card.addView(TextView(context).apply {
            text = titleText
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })

        card.addView(TextView(context).apply {
            text = "$subtitleText\n连续答对 $totalQuestions 题可继续使用「$appName」$rewardMinutes 分钟"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(10))
        })

        val progressView = TextView(context).apply {
            text = "连对进度：0 / $totalQuestions"
            setTextColor(Color.parseColor("#FFB74D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10))
        }
        card.addView(progressView)

        // Word / Front prompt card
        val promptBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(20), dp(16), dp(20))
            background = roundedBg(
                fillColor = Color.parseColor("#0F172A"),
                radiusDp = 16,
                strokeColor = Color.parseColor("#334155")
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }

        val promptView = TextView(context).apply {
            text = currentQuestion.prompt
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val feedbackView = TextView(context).apply {
            text = "请选择对应的正确释义（选错将重置进度）"
            setTextColor(Color.parseColor("#64748B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }

        promptBox.addView(promptView)
        promptBox.addView(feedbackView)
        card.addView(promptBox)

        val optionsHost = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        card.addView(optionsHost)

        fun renderQuestion() {
            optionsHost.removeAllViews()
            badgeView.text = "闪卡词典 · ${currentQuestion.deckHint}"
            promptView.text = currentQuestion.prompt
            progressView.text = "连对进度：$solvedCount / $totalQuestions"

            val optionViews = mutableListOf<TextView>()
            val letters = listOf("A", "B", "C", "D")

            for (idx in currentQuestion.options.indices) {
                val optText = currentQuestion.options[idx]
                val prefix = letters.getOrElse(idx) { "${idx + 1}" }
                val btn = TextView(context).apply {
                    text = "$prefix.  $optText"
                    setTextColor(Color.parseColor("#E2E8F0"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    background = roundedBg(
                        fillColor = Color.parseColor("#1E293B"),
                        radiusDp = 12,
                        strokeColor = Color.parseColor("#334155")
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(9)
                    }
                    setOnClickListener {
                        if (lockedForFeedback) return@setOnClickListener
                        lockedForFeedback = true

                        if (idx == currentQuestion.correctIndex) {
                            background = roundedBg(
                                Color.parseColor("#143625"),
                                12,
                                Color.parseColor("#4ADE80")
                            )
                            setTextColor(Color.parseColor("#4ADE80"))
                            solvedCount++
                            progressView.text = "连对进度：$solvedCount / $totalQuestions"
                            if (solvedCount >= totalQuestions) {
                                feedbackView.setTextColor(Color.parseColor("#4ADE80"))
                                feedbackView.text = "全部答对！正在放行…"
                                overlayHandler.postDelayed({
                                    dismissMainOverlay()
                                    onSolved()
                                }, 450L)
                            } else {
                                feedbackView.setTextColor(Color.parseColor("#4ADE80"))
                                feedbackView.text = "答对了！加载下一题…"
                                overlayHandler.postDelayed({
                                    currentQuestion = FlashcardRepository.generateQuestion(context)
                                    feedbackView.setTextColor(Color.parseColor("#64748B"))
                                    feedbackView.text = "请选择对应的正确释义（选错将重置进度）"
                                    lockedForFeedback = false
                                    renderQuestion()
                                }, 550L)
                            }
                        } else {
                            // Highlight wrong choice in red & correct answer in green; reset streak!
                            background = roundedBg(
                                Color.parseColor("#3B161A"),
                                12,
                                Color.parseColor("#F87171")
                            )
                            setTextColor(Color.parseColor("#F87171"))
                            optionViews.getOrNull(currentQuestion.correctIndex)?.apply {
                                background = roundedBg(
                                    Color.parseColor("#143625"),
                                    12,
                                    Color.parseColor("#4ADE80")
                                )
                                setTextColor(Color.parseColor("#4ADE80"))
                            }
                            solvedCount = 0
                            progressView.text = "连对进度：0 / $totalQuestions"
                            feedbackView.setTextColor(Color.parseColor("#F87171"))
                            feedbackView.text = "选错了，绿框为正确答案。进度已重置，正在换题…"
                            overlayHandler.postDelayed({
                                currentQuestion = FlashcardRepository.generateQuestion(context)
                                feedbackView.setTextColor(Color.parseColor("#64748B"))
                                feedbackView.text = "请选择对应的正确释义（选错将重置进度）"
                                lockedForFeedback = false
                                renderQuestion()
                            }, 1600L)
                        }
                    }
                }
                optionViews.add(btn)
                optionsHost.addView(btn)
            }
        }

        renderQuestion()

        card.addView(createLeaveButton("算了，放下手机（返回桌面）") {
            dismissMainOverlay()
            onLeave()
        })

        root.addView(card)
        attachFullScreenView(root)
    }

    fun showBreathOverlay(
        appName: String,
        titleText: String,
        subtitleText: String,
        rewardMinutes: Int,
        onSolved: () -> Unit,
        onLeave: () -> Unit
    ) {
        if (!canDraw()) return
        dismissAll()

        val targetMs = 10_000L
        var heldMs = 0L
        var isHolding = false

        val root = createFullScreenRoot()
        val card = createCardContainer()

        card.addView(TextView(context).apply {
            text = "慢呼吸清醒检查"
            setTextColor(Color.parseColor("#4DD0E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(4), dp(12), dp(4))
            background = roundedBg(Color.parseColor("#16323B"), 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        })

        card.addView(TextView(context).apply {
            text = titleText
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })

        card.addView(TextView(context).apply {
            text = "$subtitleText\n按住下方按钮缓慢呼吸 10 秒后，可继续使用「$appName」$rewardMinutes 分钟"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(20))
        })

        val phaseText = TextView(context).apply {
            text = "长按不放，开始慢呼吸"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(6))
        }
        card.addView(phaseText)

        val timerText = TextView(context).apply {
            text = "0.0 / 10.0 秒"
            setTextColor(Color.parseColor("#4DD0E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(18))
        }
        card.addView(timerText)

        val holdButton = TextView(context).apply {
            text = "按住这里 · 慢呼吸 10 秒"
            setTextColor(Color.parseColor("#0B1117"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = roundedBg(Color.parseColor("#4DD0E1"), 28)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(68)
            ).apply {
                bottomMargin = dp(14)
            }
        }

        val tickBreath = object : Runnable {
            override fun run() {
                if (!isHolding) return
                heldMs += 100L
                val secs = heldMs / 1000.0
                timerText.text = String.format(Locale.US, "%.1f / 10.0 秒", secs.coerceAtMost(10.0))
                phaseText.text = when {
                    heldMs < 4000L -> "慢慢吸气…"
                    heldMs < 6000L -> "轻停片刻，问问自己真的想刷吗…"
                    else -> "缓缓呼气…"
                }
                if (heldMs >= targetMs) {
                    isHolding = false
                    dismissMainOverlay()
                    onSolved()
                } else {
                    overlayHandler.postDelayed(this, 100L)
                }
            }
        }

        holdButton.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    isHolding = true
                    heldMs = 0L
                    holdButton.background = roundedBg(Color.parseColor("#80DEEA"), 28)
                    holdButton.text = "保持按住，不要松手…"
                    overlayHandler.removeCallbacks(tickBreath)
                    overlayHandler.postDelayed(tickBreath, 100L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isHolding) {
                        isHolding = false
                        overlayHandler.removeCallbacks(tickBreath)
                        heldMs = 0L
                        holdButton.background = roundedBg(Color.parseColor("#4DD0E1"), 28)
                        holdButton.text = "按住这里 · 慢呼吸 10 秒"
                        phaseText.text = "松手了，已重新计时"
                        timerText.text = "0.0 / 10.0 秒"
                    }
                    v.performClick()
                    true
                }
                else -> false
            }
        }

        card.addView(holdButton)

        card.addView(createLeaveButton("算了，放下手机（返回桌面）") {
            isHolding = false
            dismissMainOverlay()
            onLeave()
        })

        root.addView(card)
        attachFullScreenView(root)
    }

    private fun createFullScreenRoot(): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F20B0F14"))
            setPadding(dp(20), dp(36), dp(20), dp(36))
            isClickable = true
            isFocusable = true
        }
    }

    private fun createCardContainer(): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(
                fillColor = Color.parseColor("#161B22"),
                radiusDp = 24,
                strokeColor = Color.parseColor("#2A3342")
            )
            setPadding(dp(20), dp(22), dp(20), dp(20))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun createOptionButton(
        title: String,
        subtitle: String,
        bgColor: Int,
        borderColor: Int,
        titleColor: Int,
        onClick: () -> Unit
    ): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(bgColor, 14, borderColor)
            setPadding(dp(18), dp(14), dp(18), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            setOnClickListener { onClick() }
        }

        val leftText = TextView(context).apply {
            text = title
            setTextColor(titleColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val rightText = TextView(context).apply {
            text = subtitle
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        box.addView(leftText)
        box.addView(rightText)
        return box
    }

    private fun createLeaveButton(label: String, onClick: () -> Unit): View {
        return TextView(context).apply {
            text = label
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            background = roundedBg(Color.parseColor("#11161D"), 14, Color.parseColor("#2A3342"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun attachFullScreenView(content: View) {
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(content)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        try {
            windowManager.addView(scroll, params)
            mainOverlayView = scroll
        } catch (_: Exception) {
        }
    }
}
