package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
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

    /**
     * Серия стратегии склеивается по дате последней ставки, а не по названию сезона.
     * Раньше «текущей» бралась серия конца сезона, который первым попал при обходе
     * HashMap команд — то есть у произвольной команды лиги, а не у той, что играла
     * последней. У двух команд один и тот же сезон закрывается в разные дни.
     */
    @Test
    void mergedStreakFollowsLastBetDateNotSeasonLabel() {
        StrategyCalculatorService.Acc a = new StrategyCalculatorService.Acc();

        // Команда А: сезон 2025/2026, последняя ставка 14 июня — полоса из 4 непопаданий.
        a.merge(stat("2025/2026", LocalDate.of(2026, 6, 14), 4, 4));
        assertEquals(4, a.streak, "серия свежей на момент прогона");

        // Команда Б: тот же подписанный сезон, но ставка сыграна 15 декабря — серия 1.
        a.merge(stat("2025/2026", LocalDate.of(2026, 12, 15), 1, 6));
        assertEquals(1, a.streak, "берётся серия той команды, что играла последней");

        // Порядок слияния не должен влиять на результат.
        StrategyCalculatorService.Acc b = new StrategyCalculatorService.Acc();
        b.merge(stat("2025/2026", LocalDate.of(2026, 12, 15), 1, 6));
        b.merge(stat("2025/2026", LocalDate.of(2026, 6, 14), 4, 4));
        assertEquals(1, b.streak, "порядок слияния не важен");
        assertEquals(6, b.maxStreak, "худшая серия — максимум по всем командам");
    }

    private static StrategyCalculatorService.StrategyStat stat(String season, LocalDate lastDate,
                                                               int currentStreak, int maxStreak) {
        return new StrategyCalculatorService.StrategyStat("Март", "флэт", season, "",
                10, 5, 5, 10, 0, 0, 0, 1, 1, 0, 2, maxStreak, currentStreak, 0,
                java.math.BigDecimal.ZERO, 0, 0, lastDate);
    }

    /**
     * Средняя просадка стратегии — средняя длина завершённых полос непопаданий. Без
     * этой величины колонка «Ср. просадка» в подборе у стратегий показывала бы ноль,
     * что читается как «просадок не было».
     */
    @Test
    void strategyAvgStreakAveragesCompletedRuns() {
        StrategyCalculatorService.Acc a = new StrategyCalculatorService.Acc();
        LocalDate d = LocalDate.of(2026, 12, 1);
        // Полоса из 3 непопаданий, затем победа закрывает её.
        a.add(d, 1, -1, false, 0);
        a.add(d, 1, -1, false, 0);
        a.add(d, 1, -1, false, 0);
        a.add(d, 1, 1, true, 0);
        // Полоса из 5, закрытая победой.
        for (int i = 0; i < 5; i++) {
            a.add(d, 1, -1, false, 0);
        }
        a.add(d, 1, 1, true, 0);

        assertEquals(0, a.toStat("Март", "флэт", "2026/2027").avgStreak()
                        .compareTo(new java.math.BigDecimal("4.00")),
                "средняя полоса: (3 + 5) / 2");
        assertEquals(5, a.toStat("Март", "флэт", "2026/2027").maxStreak());
        assertEquals(0, a.toStat("Март", "флэт", "2026/2027").currentStreak(), "победа закрыла полосу");
    }

    /** Незавершённая полоса в среднее не идёт — как и в статистике рынков. */
    @Test
    void strategyUnfinishedRunIsNotCounted() {
        StrategyCalculatorService.Acc a = new StrategyCalculatorService.Acc();
        LocalDate d = LocalDate.of(2026, 12, 1);
        a.add(d, 1, -1, false, 0);
        a.add(d, 1, -1, false, 0);

        assertEquals(0, a.toStat("Март", "флэт", "2026/2027").avgStreak()
                .compareTo(java.math.BigDecimal.ZERO), "полоса ещё не закрыта победой");
        assertEquals(2, a.toStat("Март", "флэт", "2026/2027").currentStreak());
    }
}
