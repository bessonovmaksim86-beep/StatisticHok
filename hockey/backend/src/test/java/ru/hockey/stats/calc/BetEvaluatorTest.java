package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BetEvaluatorTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void overWinsWhenActualAboveLine() {
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.TOTAL, MarketParams.OVER, d("5.50"), 6.2, 7));
        assertEquals(BetEvaluator.Outcome.LOSE,
                BetEvaluator.settle(MarketParams.TOTAL, MarketParams.OVER, d("5.50"), 6.2, 5));
    }

    @Test
    void underWinsWhenPredictionWasUnder() {
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.TOTAL, MarketParams.UNDER, d("5.50"), 4.1, 3));
        assertEquals(BetEvaluator.Outcome.LOSE,
                BetEvaluator.settle(MarketParams.TOTAL, MarketParams.UNDER, d("5.50"), 4.1, 8));
    }

    @Test
    void bettingAgainstOwnPredictionLoses() {
        // Прогноз «меньше» (4.0 < 5.5), но играем «больше». Исход ставки зависит только от
        // фактического результата: 3 шайбы — это ниже 5.5, ставка «больше» проигрывает.
        assertEquals(BetEvaluator.Outcome.LOSE,
                BetEvaluator.settle(MarketParams.TOTAL, MarketParams.OVER, d("5.50"), 4.0, 3));
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.TOTAL, MarketParams.UNDER, d("5.50"), 4.0, 3));
    }

    @Test
    void pushWhenPredictionEqualsLine() {
        assertEquals(BetEvaluator.Outcome.PUSH,
                BetEvaluator.settle(MarketParams.TEAM_TOTAL, MarketParams.OVER, d("2.50"), 2.5, 4));
    }

    @Test
    void roiCountsProfitPerSettledBet() {
        var acc = new BetEvaluator.Accumulator();
        acc.add(BetEvaluator.Outcome.WIN, d("2.00"));   // +1.00
        acc.add(BetEvaluator.Outcome.LOSE, d("2.00"));  // -1.00
        acc.add(BetEvaluator.Outcome.WIN, d("1.50"));   // +0.50

        BetResult r = acc.toResult();
        assertEquals(2, r.wins());
        assertEquals(1, r.losses());
        // Прибыль 0.5 на 3 размещённых ставки = 0.1667 на ставку.
        assertEquals(0, r.roi().compareTo(d("0.166667")));
    }

    @Test
    void pushIsExcludedFromRoiDenominator() {
        var acc = new BetEvaluator.Accumulator();
        acc.add(BetEvaluator.Outcome.WIN, d("2.00"));   // +1.00
        acc.add(BetEvaluator.Outcome.PUSH, d("2.00"));  // 0

        BetResult r = acc.toResult();
        assertEquals(1, r.pushes());
        assertEquals(1, r.samples(), "возврат не считается размещённой ставкой");
        assertEquals(0, r.roi().compareTo(d("1.000000")),
                "в оригинале возврат попадал в знаменатель и занижал ROI");
    }

    @Test
    void handicapHomeMinusOneWinsByTwoGoals() {
        // Линия задаётся со стороны хозяев. Фора хозяев -0.5: победа с разницей 1 проходит.
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.HANDICAP, MarketParams.HOME, d("-0.50"), 0.8, 1));
        // Фора хозяев -1.5: победа с разницей 1 не проходит.
        assertEquals(BetEvaluator.Outcome.LOSE,
                BetEvaluator.settle(MarketParams.HANDICAP, MarketParams.HOME, d("-1.50"), 1.2, 1));
        // Фора хозяев -1.5: победа с разницей 2 проходит.
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.HANDICAP, MarketParams.HOME, d("-1.50"), 1.2, 2));
    }

    @Test
    void handicapAwayWinsOnNarrowLoss() {
        // Хозяева проиграли в одну шайбу (разница -1). Ставим на гостей.
        // «Гости получают +1.5» = линия хозяев -1.5: adjusted = -1 + (-1.5) < 0 → проходит.
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.HANDICAP, MarketParams.AWAY, d("-1.50"), -1.0, -1));
        // «Гости получают -0.5» (линия хозяев +0.5): adjusted = -1 + 0.5 < 0 → тоже проходит,
        // потому что гости и так выиграли.
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.HANDICAP, MarketParams.AWAY, d("0.50"), -1.0, -1));
        // Хозяева выиграли в 1 шайбу (разница +1), ставим на гостей с линией хозяев +1.5:
        // adjusted = 1 + 1.5 > 0 → ставка на гостей проигрывает.
        assertEquals(BetEvaluator.Outcome.LOSE,
                BetEvaluator.settle(MarketParams.HANDICAP, MarketParams.AWAY, d("1.50"), -1.0, 1));
    }

    @Test
    void handicapSideAndSettlementUseSameSign() {
        // Регрессия: выбор стороны в ScorePicks и расчёт в BetEvaluator должны трактовать
        // знак линии одинаково. Прогноз 2:3 (разница -1), линия хозяев -1.5 → выбирается
        // сторона AWAY (diff+line<0). Факт тоже 2:3 → ставка обязана пройти, а не проиграть.
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.HANDICAP, MarketParams.AWAY, d("-1.50"), -1.0, -1));
    }

    @Test
    void bothScoreSettlesOnActualOutcomeOnly() {
        // Обе забили — «да» выигрывает, «нет» проигрывает.
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.BOTH_SCORE, MarketParams.OVER, d("0.50"), 0.7, 1));
        assertEquals(BetEvaluator.Outcome.LOSE,
                BetEvaluator.settle(MarketParams.BOTH_SCORE, MarketParams.UNDER, d("0.50"), 0.7, 1));
        // Одна команда не забила — «да» проигрывает.
        assertEquals(BetEvaluator.Outcome.LOSE,
                BetEvaluator.settle(MarketParams.BOTH_SCORE, MarketParams.OVER, d("0.50"), 0.7, 0));
    }

    @Test
    void bothScoreSidesAreMutuallyExclusive() {
        // Регрессия: для стороны «нет» факт передавался как 1 - bothActual. Вместе с веткой
        // «меньше» в compare() это давало двойную инверсию: ставка «обе забьют: НЕТ»
        // засчиталась выигравшей ровно в тех матчах, где обе команды забили.
        // На выборке NHL обе стороны показывали 91,4% прохода и ROI +65%/+78% одновременно.
        var acc = new BetEvaluator.Accumulator();
        acc.add(BetEvaluator.settle(MarketParams.BOTH_SCORE, MarketParams.OVER, d("0.50"), 0.70, 1), d("1.80"));
        acc.add(BetEvaluator.settle(MarketParams.BOTH_SCORE, MarketParams.UNDER, d("0.50"), 0.30, 1), d("1.95"));

        BetResult r = acc.toResult();
        assertEquals(1, r.wins(), "выиграть может только одна из сторон");
        assertEquals(1, r.losses());

        // Зеркальный матч: одна команда не забила — выигрывает «нет».
        var mirror = new BetEvaluator.Accumulator();
        mirror.add(BetEvaluator.settle(MarketParams.BOTH_SCORE, MarketParams.OVER, d("0.50"), 0.70, 0), d("1.80"));
        mirror.add(BetEvaluator.settle(MarketParams.BOTH_SCORE, MarketParams.UNDER, d("0.50"), 0.30, 0), d("1.95"));
        assertEquals(1, mirror.toResult().wins());
        assertEquals(1, mirror.toResult().losses());
    }

    @Test
    void matchResultIsNotInvertedLikeOverUnder() {
        // Регрессия: ставка на ничью выигрывает ТОЛЬКО когда ничья была,
        // а не когда её не было (из-за ветки «меньше» в compare()).
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.MATCH_RESULT, MarketParams.DRAW, d("0.50"), 0.25, 1));
        assertEquals(BetEvaluator.Outcome.LOSE,
                BetEvaluator.settle(MarketParams.MATCH_RESULT, MarketParams.DRAW, d("0.50"), 0.25, 0));
        assertEquals(BetEvaluator.Outcome.WIN,
                BetEvaluator.settle(MarketParams.MATCH_RESULT, MarketParams.HOME_WIN, d("0.50"), 0.55, 1));
        assertEquals(BetEvaluator.Outcome.LOSE,
                BetEvaluator.settle(MarketParams.MATCH_RESULT, MarketParams.AWAY_WIN, d("0.50"), 0.30, 0));
    }
}
