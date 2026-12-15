package io.github.pausemath.engine

import kotlin.random.Random

data class MathProblem(
    val expression: String,
    val answer: Int,
    val difficultyLabel: String
)

object MathGenerator {

    private fun randomNonRound(min: Int, max: Int): Int {
        var value = Random.nextInt(min, max + 1)
        var attempts = 0
        while (value % 10 == 0 && attempts < 10) {
            value = Random.nextInt(min, max + 1)
            attempts++
        }
        return value
    }

    /**
     * level = 0: entry down-payment for 20-min contract
     * level = 1: first timeout extension
     * level = 2: second timeout extension (2-digit x 2-digit)
     * level = 3: third timeout extension (harder 2-digit x 2-digit)
     * level >= 4: fourth+ extension (hard 2-digit x 2-digit, 2 questions required)
     */
    fun generate(level: Int, hardcoreTwoDigit: Boolean): MathProblem {
        if (hardcoreTwoDigit) {
            return when {
                level <= 1 -> {
                    val a = randomNonRound(12, 49)
                    val b = randomNonRound(12, 39)
                    MathProblem("$a × $b = ?", a * b, "硬核 · 两位数乘法")
                }
                level == 2 -> {
                    val a = randomNonRound(23, 79)
                    val b = randomNonRound(23, 69)
                    MathProblem("$a × $b = ?", a * b, "硬核 Lv.2 · 进阶乘法")
                }
                else -> {
                    val a = randomNonRound(36, 98)
                    val b = randomNonRound(36, 98)
                    MathProblem("$a × $b = ?", a * b, "硬核 Lv.${level} · 高难乘法")
                }
            }
        }

        return when {
            level <= 0 -> {
                val a = randomNonRound(14, 49)
                val b = Random.nextInt(3, 10)
                MathProblem("$a × $b = ?", a * b, "长时入场热身题")
            }
            level == 1 -> {
                val a = randomNonRound(23, 89)
                val b = Random.nextInt(4, 10)
                MathProblem("$a × $b = ?", a * b, "Lv.1 · 清醒检验")
            }
            level == 2 -> {
                val a = randomNonRound(13, 49)
                val b = randomNonRound(13, 49)
                MathProblem("$a × $b = ?", a * b, "Lv.2 · 两位数乘法")
            }
            level == 3 -> {
                val a = randomNonRound(32, 89)
                val b = randomNonRound(23, 79)
                MathProblem("$a × $b = ?", a * b, "Lv.3 · 高阶两位数乘法")
            }
            else -> {
                val a = randomNonRound(43, 98)
                val b = randomNonRound(43, 98)
                MathProblem("$a × $b = ?", a * b, "Lv.${level} · 连续高难挑战")
            }
        }
    }

    fun extensionMinutesForLevel(level: Int): Int = when {
        level <= 1 -> 5
        level == 2 -> 3
        level == 3 -> 2
        else -> 1
    }

    fun questionsRequiredForLevel(level: Int): Int = when {
        level >= 4 -> 2
        else -> 1
    }
}
