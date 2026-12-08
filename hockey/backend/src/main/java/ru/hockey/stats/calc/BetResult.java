package ru.hockey.stats.calc;

import java.math.BigDecimal;

/**
 * Результат ставки на один рынок: ROI, победы, поражения, ничьи (push).
 *
 * В исходном проекте BestROI1 — это record(float roi, int win, int lose, int back).
 * Здесь «back» (возврат) называется «push» для соответствия общепринятой терминологии.
 */
public record BetResult(
        BigDecimal roi,
        int wins,
        int losses,
        int pushes,
        BigDecimal avgCoef
) {
    public static BetResult empty() {
        return new BetResult(BigDecimal.ZERO, 0, 0, 0, BigDecimal.ZERO);
    }

    public int samples() {
        return wins + losses;
    }

    public double hitRate() {
        int s = samples();
        return s == 0 ? 0d : wins * 100.0 / s;
    }
}
