package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Просадка как её понимают в подборе: количество ставок подряд, которые не зашли.
 *
 * <p>Метод предсказал счёт, ставка не зашла — просадка 1; следующий матч метод снова
 * ошибся — 2; победа обнуляет счётчик. Худшая такая серия за историю — «макс. просадка».
 *
 * <p>Считает {@link RoiCalculator.StreakTracker}: серия ведётся по всей хронологии
 * метода и не разрывается на границе сезона — «где метод сейчас» одно для всего рынка.
 */
class RoiStreakTest {

    private static RoiCalculator.StreakTracker tracker() {
        return new RoiCalculator.StreakTracker();
    }

    private static final BigDecimal COEF = new BigDecimal("2.00");

    @Test
    void losingStreakCountsUpToOneByOne() {
        RoiCalculator.StreakTracker t = tracker();
        t.add(BetEvaluator.Outcome.LOSE);
        assertEquals(1, t.current());

        t.add(BetEvaluator.Outcome.LOSE);
        assertEquals(2, t.current());

        t.add(BetEvaluator.Outcome.LOSE);
        assertEquals(3, t.current());
    }

    @Test
    void winResetsCurrentStreakButKeepsTheWorst() {
        RoiCalculator.StreakTracker t = tracker();
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.WIN);

        assertEquals(0, t.current(), "победа обнуляет текущую серию");
        assertEquals(2, t.max(), "худшая серия остаётся в истории");
    }

    /**
     * Возврат линии не разыгран: серия не рвётся и не продолжается, как и в старом
     * расчёте серий. Иначе «подряд» перестало бы значить «подряд».
     */
    @Test
    void pushDoesNotBreakOrExtendTheStreak() {
        RoiCalculator.StreakTracker t = tracker();
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.PUSH);
        t.add(BetEvaluator.Outcome.LOSE);

        assertEquals(2, t.current());
    }

    /**
     * Серия — это матчи, а не деньги: три поражения по 2.0 дают просадку 3 и отдельно
     * съеденные 3 единицы счёта. Второе считает {@code Drawdown} (см. DrawdownTest).
     */
    @Test
    void streakIsMatchesNotMoney() {
        RoiCalculator.StreakTracker t = tracker();
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);

        assertEquals(3, t.current());
        assertEquals(3, t.max());
    }

    /**
     * Средняя просадка — длина завершённых полос непопаданий: поражение 2, победа
     * → одна полоса длиной 2, средняя 2.00. Полоса, которая тянется на конец истории,
     * в среднее не входит: она ещё не закончилась, и считать её длиной нельзя.
     */
    @Test
    void avgStreakIsMeanOfCompletedLosingRuns() {
        RoiCalculator.StreakTracker t = tracker();
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.WIN);

        assertEquals(0, t.avg().compareTo(new BigDecimal("2.00")), "одна завершённая полоса длиной 2");
        assertEquals(2, t.max(), "худшая полоса");

        // Продолжаем: ещё одна полоса из 4 поражений, затем победа закрывает её.
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.WIN);

        assertEquals(0, t.avg().compareTo(new BigDecimal("3.00")), "средняя полоса: (2 + 4) / 2");
        assertEquals(4, t.max(), "худшая полоса");
        assertEquals(0, t.current(), "победа закрыла полосу");
    }

    /** Победа без предшествующих поражений полосы не образует — делить на ноль нельзя. */
    @Test
    void avgStreakIsZeroWhenNoLosingRunHappened() {
        RoiCalculator.StreakTracker t = tracker();
        t.add(BetEvaluator.Outcome.WIN);
        t.add(BetEvaluator.Outcome.WIN);

        assertEquals(0, t.avg().compareTo(BigDecimal.ZERO));
    }

    /** Незавершённая полоса в среднее не идёт, даже если поражения копятся. */
    @Test
    void unfinishedRunIsNotCountedInAvgStreak() {
        RoiCalculator.StreakTracker t = tracker();
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);

        assertEquals(0, t.avg().compareTo(BigDecimal.ZERO), "полоса ещё не закрыта победой");
        assertEquals(3, t.max());
        assertEquals(3, t.current());
    }

    /**
     * Граница сезона серию не разрывает. Именно из-за этого раньше «текущей просадкой»
     * в подборе была полоса из 13 непопаданий, закончившаяся в июне закрытого сезона
     * 2025/2026: серию считали внутри сезона, и в новом сезоне она обнулялась вместе
     * с сезоном, а не вместе с первой победой метода.
     */
    @Test
    void seasonBoundaryDoesNotBreakTheStreak() {
        RoiCalculator.StreakTracker t = tracker();
        // Конец сезона 2025/2026: две неудачи подряд.
        t.add(BetEvaluator.Outcome.LOSE);
        t.add(BetEvaluator.Outcome.LOSE);
        // Новый сезон 2026/2027, первый же матч — снова неудача.
        t.add(BetEvaluator.Outcome.LOSE);

        assertEquals(3, t.current(), "серия продолжается через границу сезона");
        assertEquals(3, t.max());
    }

    /**
     * Ставка без реальной котировки засчитывается в проходимость, но не в деньги:
     * ROI по выдуманному коэффициенту был бы фикцией, а у чемпионатов без линии
     * (SM-liiga, SHL, DEL, Чехия) иначе не осталось бы ни одной строки.
     */
    @Test
    void betWithoutOddsCountsAsHitButNotAsMoney() {
        RoiCalculator.Accumulator a = new RoiCalculator.Accumulator();
        a.add(BetEvaluator.Outcome.WIN, null);
        a.add(BetEvaluator.Outcome.LOSE, null);
        a.add(BetEvaluator.Outcome.LOSE, COEF);
        a.add(BetEvaluator.Outcome.LOSE, COEF);
        a.add(BetEvaluator.Outcome.WIN, COEF);

        RoiCalculator.Record r = a.toResult();
        assertEquals(2, r.wins(), "исход засчитан и без котировки");
        assertEquals(3, r.losses(), "исход засчитан и без котировки");
        assertEquals(3, r.priced(), "деньги — только по ставкам с линией");
        // Прибыль −1 (два поражения по 1 и выигрыш 2.0 − 1) на три разыгранные ставки.
        assertEquals(0, r.roi().compareTo(new BigDecimal("-0.333333")));
        // Денежная просадка тоже только по ставкам с линией: счёт сидит на −1 ниже пика.
        assertEquals(0, r.currentDrawdown().compareTo(BigDecimal.ONE),
                "просадка на конец истории: пик 0, счёт −1");
    }
}