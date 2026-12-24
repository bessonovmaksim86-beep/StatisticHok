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
    void teamTotalKeepsTeamRef() {
        ScorePicks.Pick shifted = Insurance.shift(
                pick(MarketParams.TEAM_TOTAL, MarketParams.OVER, "2.50", MarketParams.HOME), 1).orElseThrow();
        assertEquals(0, shifted.line().compareTo(d("1.50")));
        assertEquals(MarketParams.HOME, shifted.teamRef());
    }

    @Test
    void handicapShiftsTowardsTheBettingSide() {
        // Хозяева с форой −1,5 → страховка −0,5, затем +0,5.
        assertEquals(0, Insurance.shift(pick(MarketParams.HANDICAP, MarketParams.HOME, "-1.50", null), 1)
                .orElseThrow().line().compareTo(d("-0.50")));
        assertEquals(0, Insurance.shift(pick(MarketParams.HANDICAP, MarketParams.HOME, "-1.50", null), 2)
                .orElseThrow().line().compareTo(d("0.50")));
        // Линия хранится от лица хозяев. Значение +1,5 — это «гости −1,5» (жёсткая ставка),
        // страховка для неё — «гости −0,5» (линия хозяев +0,5), затем «гости 0» (линия −0,5).
        assertEquals(0, Insurance.shift(pick(MarketParams.HANDICAP, MarketParams.AWAY, "1.50", null), 1)
                .orElseThrow().line().compareTo(d("0.50")));
        assertEquals(0, Insurance.shift(pick(MarketParams.HANDICAP, MarketParams.AWAY, "1.50", null), 2)
                .orElseThrow().line().compareTo(d("-0.50")));
    }

    @Test
    void handicapShiftMakesTheBetEasierToPass() {
        // Страховка обязана быть мягче базовой ставки: линия сдвигается так, чтобы ставка
        // проходила чаще. Проверка на том же фактическом результате (разница +1):
        // хозяева −1,5 не проходят, −0,5 проходят.
        assertEquals(BetEvaluator.Outcome.LOSE, BetEvaluator.settle(
                MarketParams.HANDICAP, MarketParams.HOME, d("-1.50"), 0, 1));
        assertEquals(BetEvaluator.Outcome.WIN, BetEvaluator.settle(
                MarketParams.HANDICAP, MarketParams.HOME, d("-0.50"), 0, 1));
        // Гости −1,5 (линия хозяев +1,5) при разнице +1 не проходят, а страховка
        // «гости −0,5» (линия хозяев +0,5) — проходит. Проверка на разнице −1:
        // «гости −1,5» не проходят, «гости +0,5» (линия −0,5) — проходят.
        assertEquals(BetEvaluator.Outcome.LOSE, BetEvaluator.settle(
                MarketParams.HANDICAP, MarketParams.AWAY, d("1.50"), 0, -1));
        assertEquals(BetEvaluator.Outcome.WIN, BetEvaluator.settle(
                MarketParams.HANDICAP, MarketParams.AWAY, d("-0.50"), 0, -1));
    }

    @Test
    void homeWinInsuresIntoDoubleChanceOnlyOnFirstLevel() {
        ScorePicks.Pick insured = Insurance.shift(
                pick(MarketParams.MATCH_RESULT, MarketParams.HOME_WIN, "0.50", null), 1).orElseThrow();
        assertEquals(MarketParams.DOUBLE_CHANCE, insured.market());
        assertEquals(MarketParams.HOME, insured.side());

        // Второй ступени у исхода нет: «не проиграет» — уже самая мягкая линия.
        assertTrue(Insurance.shift(
                pick(MarketParams.MATCH_RESULT, MarketParams.HOME_WIN, "0.50", null), 2).isEmpty());
        // Ничью страховать нечем.
        assertTrue(Insurance.shift(
                pick(MarketParams.MATCH_RESULT, MarketParams.DRAW, "0.50", null), 1).isEmpty());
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
}