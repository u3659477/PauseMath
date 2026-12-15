package io.github.pausemath.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.pausemath.engine.MathGenerator

class OverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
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

    private fun roundedBg(fillColor: Int, radiusDp: Int, strokeColor: Int? = null, strokeDp: Int = 1): GradientDrawable {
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

    fun showContractOverlay(
        appName: String,
        appIcon: Drawable?,
        onSelectFreeMinutes: (Int) -> Unit,
        onSelectLongMinutes: (Int) -> Unit,
        onLeave: () -> Unit
    ) {
        if (!canDraw()) return
        dismissAll()

        val root = createFullScreenRoot()
        val card = createCardContainer()

        if (appIcon != null) {
            val iconView = ImageView(context).apply {
                setImageDrawable(appIcon)
                layoutParams = LinearLayout.LayoutParams(dp(52), dp(52)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(12)
                }
            }
            card.addView(iconView)
        }

        card.addView(TextView(context).apply {
            text = "打开「$appName」之前"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
        })

        card.addView(TextView(context).apply {
            text = "这次打算刷多久？"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
        })

        card.addView(TextView(context).apply {
            text = "先和自己定个小契约，到点再决定要不要继续"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(22))
        })

        val freeOptions = listOf(
            Triple(2, "2 分钟", "查个信息 / 回条消息"),
            Triple(5, "5 分钟", "稍微看看，见好就收"),
            Triple(10, "10 分钟", "专注放松一会儿")
        )

        for ((mins, title, subtitle) in freeOptions) {
            card.addView(createOptionButton(
                title = title,
                subtitle = subtitle,
                bgColor = Color.parseColor("#1E293B"),
                borderColor = Color.parseColor("#334155"),
                titleColor = Color.parseColor("#E2E8F0")
            ) {
                dismissMainOverlay()
                onSelectFreeMinutes(mins)
            })
        }

        card.addView(createOptionButton(
            title = "20 分钟",
            subtitle = "长时使用 · 需先算 1 道热身题",
            bgColor = Color.parseColor("#2A2217"),
            borderColor = Color.parseColor("#FFB74D"),
            titleColor = Color.parseColor("#FFD54F")
        ) {
            dismissMainOverlay()
            onSelectLongMinutes(20)
        })

        card.addView(createLeaveButton("算了，不刷了（返回桌面）") {
            dismissMainOverlay()
            onLeave()
        })

        root.addView(card)
        attachFullScreenView(root)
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

        // Header badge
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })

        val subView = TextView(context).apply {
            text = "$subtitleText\n算对后可继续使用「$appName」$rewardMinutes 分钟"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(14))
        }
        card.addView(subView)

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

        // Equation box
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

        // Built-in anti-cheat numeric keypad (no system keyboard / no paste)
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
                    layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f).apply {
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

        // Submit button
        val submitBtn = TextView(context).apply {
            text = "确认提交"
            setTextColor(Color.parseColor("#0B1117"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = roundedBg(Color.parseColor("#4DD0E1"), 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(50)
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
                        errorView.text = "答对了！还剩最后 1 题"
                        errorView.setTextColor(Color.parseColor("#4ADE80"))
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
            setPadding(dp(22), dp(24), dp(22), dp(22))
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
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
