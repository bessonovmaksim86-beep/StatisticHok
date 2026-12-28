package ru.hockey.stats.calc

import ru.hockey.stats.data.db.MarketStatEntity
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Человекочитаемая расшифровка ставки — порт [ru.hockey.stats.calc.MarketLabels].
 *
 * Тот же текст, что в веб-интерфейсе: уведомление и список в приложении должны
 * называть ставку так же, как её показывает стол на компьютере.
 */
object MarketLabels {

    const val TOTAL = "TOTAL"
    const val TEAM_TOTAL = "TEAM_TOTAL"
    const val HANDICAP = "HANDICAP"
    const val BOTH_SCORE = "BOTH_SCORE"
    const val MATCH_RESULT = "MATCH_RESULT"
    const val DOUBLE_CHANCE = "DOUBLE_CHANCE"

    const val OVER = "OVER"
    const val UNDER = "UNDER"
    const val HOME = "HOME"
    const val AWAY = "AWAY"
    const val HOME_WIN = "HOME_WIN"
    const val DRAW = "DRAW"
    const val AWAY_WIN = "AWAY_WIN"

    /** Линия без «хвоста»: 5.50 → «5,5», как в таблицах интерфейса. */
    fun line(line: Double?): String {
        if (line == null) return ""
        val bd = BigDecimal.valueOf(line).setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        return bd.toPlainString().replace('.', ',')
    }

    /** Полное название ставки: «тотал матча больше (5,5)». */
    fun label(market: String, side: String, line: Double?, teamRef: String?): String =
        when (market) {
            TEAM_TOTAL -> "тотал " + if (AWAY == teamRef) "гостей" else "хозяев" +
                " " + if (OVER == side) "больше" else "меньше" + " (" + line(line) + ")"
            TOTAL -> "тотал матча " +
                if (OVER == side) "больше" else "меньше" + " (" + line(line) + ")"
            HANDICAP -> "фора " +
                if (AWAY == side) "гостей" else "хозяев" + " (" + line(line) + ")"
            BOTH_SCORE -> "обе забьют " + if (OVER == side) "да" else "нет"
            MATCH_RESULT -> when (side) {
                // Исход играется по основным трём периодам: в хоккее после ОТ ничьих нет.
                HOME_WIN -> "победа хозяев (П1, осн. время)"
                DRAW -> "ничья (Х, осн. время)"
                AWAY_WIN -> "победа гостей (П2, осн. время)"
                else -> "исход $side"
            }
            DOUBLE_CHANCE -> if (AWAY == side) "гости не проиграют (2X, осн. время)"
            else "хозяева не проиграют (1X, осн. время)"
            else -> "$market $side (${line(line)})"
        }

    /** То же по сущности статистики — чтобы не передавать четыре аргумента вручную. */
    fun label(stat: MarketStatEntity): String =
        label(stat.market, stat.side, stat.line, stat.teamRef)
}