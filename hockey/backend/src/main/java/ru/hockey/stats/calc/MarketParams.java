package ru.hockey.stats.calc;

import java.math.BigDecimal;

/**
 * Параметры одной линии рынка для расчёта.
 */
public record MarketParams(
        String market,
        String side,
        BigDecimal line,
        BigDecimal coef
) {
    public static final String TOTAL = "TOTAL";
    public static final String TEAM_TOTAL = "TEAM_TOTAL";
    public static final String HANDICAP = "HANDICAP";
    public static final String BOTH_SCORE = "BOTH_SCORE";
    public static final String MATCH_RESULT = "MATCH_RESULT";
    /**
     * Двойной шанс — страховка исхода: «1 не проиграет» (1X) или «2 не проиграет» (2X).
     * Сторона — та команда, которая не должна проигрывать; линия служебная, как у исхода.
     */
    public static final String DOUBLE_CHANCE = "DOUBLE_CHANCE";

    public static final String OVER = "OVER";
    public static final String UNDER = "UNDER";
    public static final String HOME = "HOME";
    public static final String AWAY = "AWAY";
    public static final String YES = "YES";
    public static final String NO = "NO";
    public static final String HOME_WIN = "HOME_WIN";
    public static final String DRAW = "DRAW";
    public static final String AWAY_WIN = "AWAY_WIN";
}
