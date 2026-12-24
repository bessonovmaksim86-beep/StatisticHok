package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Обратный расчёт метода: тот же матч, но ставка берётся с противоположной стороны.
 *
 * <p>Проверяется ровно то, о чём просил пользователь: «если они показывают ТБ 5,5 —
 * сделай плюс, если матч окончился ТМ 5,5».
 */
class InverseTest {

    /** Матч 3:2 — тотал 5 (закончился ТМ 5,5), разница +1. */
    private final SimpleGame game = game(3, 2);

    @Test
    void namesAndBase() {
        assertEquals("ОМетод1", Inverse.name("Метод1"));
        assertTrue(Inverse.isInverse("ОМетод7"));
        assertFalse(Inverse.isInverse("Метод1"));
        assertFalse(Inverse.isInverse("Метод1_1"));
        assertEquals("Метод1", Inverse.strip("ОМетод1"));
        assertEquals("Метод1", Inverse.strip("Метод1"));
        assertEquals(7, Inverse.allMethods().size());
        assertEquals("ОМетод1", Inverse.allMethods().get(0));
    }

    @Test
    void overBecomesUnderOnTheSameLine() {
        ScorePicks.Pick over = new ScorePicks.Pick(MarketParams.TOTAL, MarketParams.OVER,
                new BigDecimal("5.50"), null, 5.4);

        Optional<ScorePicks.Pick> flipped = Inverse.flip(over);

        assertTrue(flipped.isPresent());
        assertEquals(MarketParams.TOTAL, flipped.get().market());
        assertEquals(MarketParams.UNDER, flipped.get().side());
        assertEquals(0, new BigDecimal("5.50").compareTo(flipped.get().line()));
    }

    @Test
    void teamTotalKeepsTheTeam() {
        ScorePicks.Pick pick = new ScorePicks.Pick(MarketParams.TEAM_TOTAL, MarketParams.OVER,
                new BigDecimal("2.50"), MarketParams.HOME, 2.6);

        ScorePicks.Pick flipped = Inverse.flip(pick).orElseThrow();

        assertEquals(MarketParams.UNDER, flipped.side());
        assertEquals(MarketParams.HOME, flipped.teamRef());
    }

    @Test
    void handicapFlipsTheSideButKeepsTheLine() {
        ScorePicks.Pick home = new ScorePicks.Pick(MarketParams.HANDICAP, MarketParams.HOME,
                new BigDecimal("-1.50"), null, 1);

        ScorePicks.Pick flipped = Inverse.flip(home).orElseThrow();

        assertEquals(MarketParams.AWAY, flipped.side());
        // Линия хранится от лица хозяев и не меняется: «гости с линией хозяев −1,5»
        // — это ставка в обратную сторону на той же линии.
        assertEquals(0, new BigDecimal("-1.50").compareTo(flipped.line()));
    }

    @Test
    void bothScoreFlips() {
        ScorePicks.Pick yes = new ScorePicks.Pick(MarketParams.BOTH_SCORE, MarketParams.OVER,
                ScorePicks.BOTH_SCORE_LINE, null, 1);

        assertEquals(MarketParams.UNDER, Inverse.flip(yes).orElseThrow().side());
    }

    @Test
    void matchResultFlipsExceptDraw() {
        ScorePicks.Pick homeWin = new ScorePicks.Pick(MarketParams.MATCH_RESULT,
                MarketParams.HOME_WIN, ScorePicks.BINARY_LINE, null, 1);
        assertEquals(MarketParams.AWAY_WIN, Inverse.flip(homeWin).orElseThrow().side());

        // «Не ничья» — это не один рынок, а два, поэтому ничья в обратный метод не переходит.
        ScorePicks.Pick draw = new ScorePicks.Pick(MarketParams.MATCH_RESULT, MarketParams.DRAW,
                ScorePicks.BINARY_LINE, null, 1);
        assertTrue(Inverse.flip(draw).isEmpty());
    }

    @Test
    void doubleChanceFlips() {
        ScorePicks.Pick oneX = new ScorePicks.Pick(MarketParams.DOUBLE_CHANCE, MarketParams.HOME,
                ScorePicks.BINARY_LINE, null, 1);

        assertEquals(MarketParams.AWAY, Inverse.flip(oneX).orElseThrow().side());
    }

    /** Главное: обратный метод засчитывает плюс там, где базовая ставка проиграла. */
    @Test
    void inverseWinsWhereTheBaseBetLoses() {
        ScorePicks.Pick over = new ScorePicks.Pick(MarketParams.TOTAL, MarketParams.OVER,
                new BigDecimal("5.50"), null, 5.4);
        ScorePicks.Pick under = Inverse.flip(over).orElseThrow();

        // Матч 3:2 — тотал 5, значит ТБ 5,5 не прошла, а ТМ 5,5 прошла.
        assertEquals(BetEvaluator.Outcome.LOSE, ScorePicks.settle(over, game));
        assertEquals(BetEvaluator.Outcome.WIN, ScorePicks.settle(under, game));
    }

    @Test
    void picksForCoversEveryMarketOfTheScore() {
        // Метод предсказал 3:2 — на все рынки ставка есть, кроме ничьей.
        List<ScorePicks.Pick> picks = Inverse.picksFor("Метод1", 3, 2);

        assertFalse(picks.isEmpty());
        assertTrue(picks.stream().noneMatch(p -> MarketParams.DRAW.equals(p.side())),
                "ничью инвертировать нечего");
        // Каждый исход перевёрнут: если в наборе было ТБ, здесь будет ТМ на той же линии.
        assertTrue(picks.stream().anyMatch(p -> MarketParams.TOTAL.equals(p.market())
                && MarketParams.UNDER.equals(p.side())));
    }

    @Test
    void methodsListGroupsAllThreeVariants() {
        List<String> all = Methods.all();

        // Семь методов × (базовый + две ступени страховки + обратный) = 28 источников.
        assertEquals(28, all.size());
        assertEquals(32, Methods.allSources().size(), "плюс четыре стратегии");
        assertEquals(List.of("Метод1", "Метод1_1", "Метод1_2", "ОМетод1"),
                all.subList(0, 4));
        assertEquals("Метод1", Methods.base("ОМетод1"));
        assertEquals("Метод1", Methods.base("Метод1_2"));
        assertEquals("Метод1", Methods.base("Метод1"));
    }

    /** Обратный и базовый метод дают противоположные ставки на одном и том же счёте. */
    @Test
    void baseAndInverseAreOppositeOnTheSameScore() {
        List<ScorePicks.Pick> base = ScorePicks.forScore(3, 2);
        List<ScorePicks.Pick> inverse = Inverse.picksFor("ОМетод1", 3, 2);

        assertEquals(base.size(), inverse.size());
        for (int i = 0; i < base.size(); i++) {
            ScorePicks.Pick b = base.get(i);
            ScorePicks.Pick o = inverse.get(i);
            assertEquals(b.market(), o.market());
            assertEquals(0, b.line().compareTo(o.line()));
            assertFalse(b.side().equals(o.side()), "сторона должна быть противоположной");
        }
    }

    private static SimpleGame game(int home, int away) {
        return new SimpleGame(java.time.LocalDate.parse("2026-12-01"), 1L, 10L, 20L, "H", "A", home, away);
    }
}