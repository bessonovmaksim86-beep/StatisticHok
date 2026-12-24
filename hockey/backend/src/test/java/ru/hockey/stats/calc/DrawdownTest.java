package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Просадка кривой прибыли: сколько счёт терял от своего пика.
 *
 * <p>Проверяется постановка «нужны текущая и максимальная просадка»: текущая — где счёт
 * сидит сейчас, максимальная — худшее падение за историю.
 */
class DrawdownTest {

    @Test
    void newCurveHasNoDrawdown() {
        Drawdown d = new Drawdown();

        assertEquals(0, d.equity());
        assertEquals(0, d.current());
        assertEquals(0, d.max());
    }

    @Test
    void drawdownIsZeroWhileSettingNewHighs() {
        Drawdown d = new Drawdown();
        d.add(1.0);   // выигрыш по 2.0
        d.add(0.5);   // выигрыш по 1.5

        assertEquals(1.5, d.equity(), 1e-9);
        assertEquals(0, d.current(), 1e-9);
        assertEquals(0, d.max(), 1e-9);
    }

    @Test
    void currentAndMaxDrawdownGrowWithLosses() {
        Drawdown d = new Drawdown();
        d.add(1.0);
        d.add(1.0);
        d.add(1.0);   // счёт 3.0 — пик
        d.add(-1.0);
        d.add(-1.0);  // счёт 1.0 — просадка 2.0

        assertEquals(1.0, d.equity(), 1e-9);
        assertEquals(2.0, d.current(), 1e-9);
        assertEquals(2.0, d.max(), 1e-9);
    }

    @Test
    void maxKeepsTheWorstHoleAfterRecovery() {
        Drawdown d = new Drawdown();
        d.add(1.0);
        d.add(-1.0);
        d.add(-1.0);  // счёт -1.0, просадка 2.0 — худшая
        d.add(2.0);   // счёт 1.0 — новый пик, текущая просадка сброшена

        assertEquals(1.0, d.equity(), 1e-9);
        assertEquals(0, d.current(), 1e-9);
        assertEquals(2.0, d.max(), 1e-9);
    }

    /**
     * Просадка считается по деньгам, а не по числу матчей: две одинаковые серии из двух
     * поражений дают разную глубину, если перед ними счёт был на разной высоте.
     */
    @Test
    void drawdownIsMeasuredInStakeUnitsNotMatches() {
        Drawdown lowPeak = new Drawdown();
        lowPeak.add(0.2);   // выигрыш по 1.2
        lowPeak.add(-1.0);
        lowPeak.add(-1.0);  // счёт -1.8, просадка 2.0

        Drawdown highPeak = new Drawdown();
        highPeak.add(2.0);  // выигрыш по 3.0
        highPeak.add(-1.0);
        highPeak.add(-1.0); // счёт 0, просадка 2.0 — от более высокого пика та же глубина вниз

        assertEquals(2.0, lowPeak.current(), 1e-9);
        assertEquals(2.0, highPeak.current(), 1e-9);
        // А вот отыграть дыру ставкой по 3.0 быстрее: один выигрыш закрывает её целиком.
        highPeak.add(2.0);
        lowPeak.add(2.0);
        assertEquals(0, highPeak.current(), 1e-9);
        assertEquals(0, lowPeak.current(), 1e-9);
    }

    @Test
    void pushDoesNotChangeTheScore() {
        Drawdown d = new Drawdown();
        d.add(1.0);
        d.add(0);     // возврат линии
        d.add(-1.0);

        assertEquals(0, d.equity(), 1e-9);
        assertEquals(1.0, d.current(), 1e-9);
        assertEquals(1.0, d.max(), 1e-9);
    }
}