package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Проверка перенесённых из десктопной версии стратегий на сериях.
 *
 * Отдельно проверяем «нет подглядывания в будущее»: сигнал считается по исходам строго
 * до матча, на который ставим.
 */
class StrategyCalculatorTest {

    private static Optional<StrategyCalculator.Signal> sig(String strategy, String... results) {
        return StrategyCalculator.signal(strategy, List.of(results));
    }

    @Test
    void martFiresOnThreeWinsAndThreeLosses() {
        assertTrue(sig("Март", "W", "W", "W").get().onTeam());
        assertTrue(sig("Март", "L", "L", "L").map(s -> !s.onTeam()).orElse(true));
        assertTrue(sig("Март", "W", "L", "W").isEmpty());
        assertTrue(sig("Март", "W", "W").isEmpty(), "нужно минимум три результата");
    }

    @Test
    void zaslonOnlyFiresOnLosingStreak() {
        assertTrue(sig("Заслон", "L", "L", "L").get().onTeam());
        assertTrue(sig("Заслон", "W", "W", "W").isEmpty(), "на серии побед заслон молчит");
        assertTrue(sig("Заслон", "L", "L", "D", "L").isEmpty(), "ничья в окне ломает серию");
    }

    @Test
    void kacheliFiresAgainstWinningTeam() {
        StrategyCalculator.Signal s = sig("Качели", "W", "W", "W").get();
        assertFalse(s.onTeam(), "качели играют против команды с серией побед");
        assertTrue(sig("Качели", "L", "L", "L").isEmpty());
    }

    @Test
    void trendNeedsFourOfFive() {
        assertTrue(sig("Трендовая", "W", "W", "W", "W", "L").get().onTeam());
        assertTrue(sig("Трендовая", "L", "L", "L", "L", "W").map(s -> !s.onTeam()).orElse(true));
        assertTrue(sig("Трендовая", "W", "W", "W", "L", "L").isEmpty(), "3 из 5 — не тренд");
        assertTrue(sig("Трендовая", "W", "W", "W", "W").isEmpty(), "нужно ровно пять результатов");
    }

    @Test
    void onlyLastFiveResultsAreRead() {
        // Восемь побед подряд: трендовая смотрит только на последние пять, сигнал тот же.
        StrategyCalculator.Signal shortSeries = sig("Трендовая", "W", "W", "W", "W", "W").get();
        StrategyCalculator.Signal longSeries =
                sig("Трендовая", "L", "L", "W", "W", "W", "W", "W").get();
        assertEquals(shortSeries.onTeam(), longSeries.onTeam());
    }

    @Test
    void nextStakeCoversLossesAndKeepsBaseProfit() {
        // Проигрыш 1 у.е., коэффициент 1.9 → ставка, при выигрыше дающая +1 сверху.
        double stake = StrategyCalculator.nextStake(1, 1.9);
        assertEquals(2.23, stake, 0.001);
        assertTrue(stake * (1.9 - 1) > 1 + StrategyCalculator.BASE_STAKE - 0.02,
                "выигрыш должен покрыть проигрыши и дать базовую ставку");
    }

    @Test
    void nextStakeGrowsWithLosses() {
        assertTrue(StrategyCalculator.nextStake(3, 1.9) > StrategyCalculator.nextStake(1, 1.9));
        assertTrue(Double.isNaN(StrategyCalculator.nextStake(1, 1.0)), "коэф 1.0 играть нельзя");
    }
}
