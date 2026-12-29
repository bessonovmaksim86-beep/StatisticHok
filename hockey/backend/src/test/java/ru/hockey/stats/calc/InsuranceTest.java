package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InsuranceTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    private static ScorePicks.Pick pick(String market, String side, String line, String teamRef) {
        return new ScorePicks.Pick(market, side, d(line), teamRef, 0);
    }

    @Test
    void namesAndLevelsRoundTrip() {
        assertEquals("Метод1", Insurance.name("Метод1", 0));
        assertEquals("Метод1_1", Insurance.name("Метод1", 1));
        assertEquals("Метод1_2", Insurance.name("Метод1", 2));

        assertEquals(0, Insurance.levelOf("Метод1"));
        assertEquals(1, Insurance.levelOf("Метод1_1"));
        assertEquals(2, Insurance.levelOf("Метод1_2"));
        assertEquals("Метод1", Insurance.base("Метод1_2"));
        assertEquals("Метод7", Insurance.base("Метод7"));
    }

    @Test
    void allMethodsHasSevenBaseAndFourteenInsured() {
        List<String> all = Insurance.allMethods();
        assertEquals(21, all.size());
        assertTrue(all.contains("Метод1"));
        assertTrue(all.contains("Метод1_1"));
        assertTrue(all.contains("Метод7_2"));
    }

    @Test
    void overTotalShiftsDownAndUnderShiftsUp() {
        // «Метод показал ТБ 5,5» → страховка ТБ 4,5, затем ТБ 3,5.
        assertEquals(0, Insurance.shift(pick(MarketParams.TOTAL, MarketParams.OVER, "5.50", null), 1)
                .orElseThrow().line().compareTo(d("4.50")));
        assertEquals(0, Insurance.shift(pick(MarketParams.TOTAL, MarketParams.OVER, "5.50", null), 2)
                .orElseThrow().line().compareTo(d("3.50")));

        // «Метод показал ТМ 5,5» → страховка ТМ 6,5, затем ТМ 7,5.
        assertEquals(0, Insurance.shift(pick(MarketParams.TOTAL, MarketParams.UNDER, "5.50", null), 1)
                .orElseThrow().line().compareTo(d("6.50")));
        assertEquals(0, Insurance.shift(pick(MarketParams.TOTAL, MarketParams.UNDER, "5.50", null), 2)
                .orElseThrow().line().compareTo(d("7.50")));
    }

    @Test
    void teamTotalIsNotInsured() {
        // Страховка живёт только на общем тотале матча: индивидуальный тотал диктуется
        // счётом самой команды, а не его суммой, поэтому на нём ступени «_1»/«_2» не строятся.
        assertTrue(Insurance.shift(pick(MarketParams.TEAM_TOTAL, MarketParams.OVER, "2.50",
                MarketParams.HOME), 1).isEmpty());
        assertTrue(Insurance.shift(pick(MarketParams.TEAM_TOTAL, MarketParams.UNDER, "2.50",
                MarketParams.AWAY), 2).isEmpty());
    }

    @Test
    void handicapIsNotInsured() {
        // Фора выводится из разности счёта, а не из его суммы — страховки на ней нет.
        assertTrue(Insurance.shift(pick(MarketParams.HANDICAP, MarketParams.HOME, "-1.50", null), 1)
                .isEmpty());
        assertTrue(Insurance.shift(pick(MarketParams.HANDICAP, MarketParams.HOME, "-1.50", null), 2)
                .isEmpty());
        assertTrue(Insurance.shift(pick(MarketParams.HANDICAP, MarketParams.AWAY, "1.50", null), 1)
                .isEmpty());
    }

    @Test
    void matchResultAndBinaryMarketsAreNotInsured() {
        // Исход и «обе забьют» — бинарные события: сдвигать линию не на что.
        assertTrue(Insurance.shift(
                pick(MarketParams.MATCH_RESULT, MarketParams.HOME_WIN, "0.50", null), 1).isEmpty());
        assertTrue(Insurance.shift(
                pick(MarketParams.MATCH_RESULT, MarketParams.DRAW, "0.50", null), 1).isEmpty());
        assertTrue(Insurance.shift(
                pick(MarketParams.BOTH_SCORE, MarketParams.OVER, "0.50", null), 1).isEmpty());
    }

    @Test
    void handicapSettlesByAdjustedDifference() {
        // Расчёт форы: линия хранится от лица хозяев, actual — фактическая разница шайб.
        assertEquals(BetEvaluator.Outcome.LOSE, BetEvaluator.settle(
                MarketParams.HANDICAP, MarketParams.HOME, d("-1.50"), 0, 1));
        assertEquals(BetEvaluator.Outcome.WIN, BetEvaluator.settle(
                MarketParams.HANDICAP, MarketParams.HOME, d("-0.50"), 0, 1));
        assertEquals(BetEvaluator.Outcome.LOSE, BetEvaluator.settle(
                MarketParams.HANDICAP, MarketParams.AWAY, d("1.50"), 0, -1));
        assertEquals(BetEvaluator.Outcome.WIN, BetEvaluator.settle(
                MarketParams.HANDICAP, MarketParams.AWAY, d("-0.50"), 0, -1));
    }

    @Test
    void doubleChanceSettlesAsNotLosing() {
        // «1X»: хозяева не проиграли — выигрыш, включая ничью.
        assertEquals(BetEvaluator.Outcome.WIN, BetEvaluator.settle(
                MarketParams.DOUBLE_CHANCE, MarketParams.HOME, d("0.50"), 0, 0));
        assertEquals(BetEvaluator.Outcome.WIN, BetEvaluator.settle(
                MarketParams.DOUBLE_CHANCE, MarketParams.HOME, d("0.50"), 0, 2));
        assertEquals(BetEvaluator.Outcome.LOSE, BetEvaluator.settle(
                MarketParams.DOUBLE_CHANCE, MarketParams.HOME, d("0.50"), 0, -1));

        // «2X»: гости не проиграли.
        assertEquals(BetEvaluator.Outcome.WIN, BetEvaluator.settle(
                MarketParams.DOUBLE_CHANCE, MarketParams.AWAY, d("0.50"), 0, 0));
        assertEquals(BetEvaluator.Outcome.WIN, BetEvaluator.settle(
                MarketParams.DOUBLE_CHANCE, MarketParams.AWAY, d("0.50"), 0, -1));
        assertEquals(BetEvaluator.Outcome.LOSE, BetEvaluator.settle(
                MarketParams.DOUBLE_CHANCE, MarketParams.AWAY, d("0.50"), 0, 2));
    }

    @Test
    void baseLevelReturnsTheSamePick() {
        ScorePicks.Pick original = pick(MarketParams.TOTAL, MarketParams.OVER, "5.50", null);
        assertEquals(original, Insurance.shift(original, 0).orElseThrow());
        assertNull(Insurance.shift(original, 0).orElseThrow().teamRef());
    }

    @Test
    void picksForLevelZeroMatchesScorePicks() {
        assertEquals(ScorePicks.forScore(2, 3).size(), Insurance.picksFor("Метод1", 2, 3).size());
    }

    @Test
    void insuredLevelKeepsOnlyMatchTotals() {
        // «Метод1_1» даёт только общий тотал матча — на остальных рынках ставок нет вовсе.
        List<ScorePicks.Pick> picks = Insurance.picksFor("Метод1_1", 2, 3);
        assertTrue(!picks.isEmpty());
        assertTrue(picks.stream().allMatch(p -> MarketParams.TOTAL.equals(p.market())));
        // Базовый счёт 2:3 — пять шайб, значит базовые ставки: ТБ 4,5, ТМ 5,5, ТМ 6,5.
        // Ступень «_1» сдвигает каждую на шаг в безопасную сторону: ТБ 3,5, ТМ 6,5, ТМ 7,5.
        List<String> lines = picks.stream()
                .map(p -> p.side() + " " + p.line().toPlainString())
                .sorted().toList();
        assertEquals(List.of("OVER 3.50", "UNDER 6.50", "UNDER 7.50"), lines);
    }
}