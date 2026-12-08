package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Проверка новой семантики: метод предсказывает счёт, счёт превращается в ставки,
 * каждая ставка сверяется с фактом.
 */
class ScorePicksTest {

    private static SimpleGame game(int home, int away) {
        return new SimpleGame(LocalDate.parse("2026-09-13"), 1, 10, 20, "H", "A", home, away);
    }

    /** Тот же пример из задания: 13.09.2026, Метод 4 предсказал 2:3. */
    @Test
    void predictedTwoThreeBecomesConcretePicks() {
        List<ScorePicks.Pick> picks = ScorePicks.forScore(2, 3);

        // Тотал матча 5 шайб: «больше» 4.5, «меньше» 5.5 и 6.5.
        assertTrue(picks.stream().anyMatch(p ->
                p.market().equals(MarketParams.TOTAL) && p.side().equals(MarketParams.OVER)
                        && p.line().signum() > 0 && p.line().doubleValue() == 4.5));
        assertTrue(picks.stream().anyMatch(p ->
                p.market().equals(MarketParams.TOTAL) && p.side().equals(MarketParams.UNDER)
                        && p.line().doubleValue() == 5.5));
        assertTrue(picks.stream().anyMatch(p ->
                p.market().equals(MarketParams.TOTAL) && p.side().equals(MarketParams.UNDER)
                        && p.line().doubleValue() == 6.5));

        // Тотал хозяев 2: больше 1.5, меньше 2.5.
        assertTrue(picks.stream().anyMatch(p ->
                p.market().equals(MarketParams.TEAM_TOTAL) && p.side().equals(MarketParams.OVER)
                        && "HOME".equals(p.teamRef()) && p.line().doubleValue() == 1.5));
        assertTrue(picks.stream().anyMatch(p ->
                p.market().equals(MarketParams.TEAM_TOTAL) && p.side().equals(MarketParams.UNDER)
                        && "HOME".equals(p.teamRef()) && p.line().doubleValue() == 2.5));

        // Разница −1: проходит фора гостей +0.5 и +1.5, фора хозяев −1.5 не проходит.
        assertTrue(picks.stream().anyMatch(p ->
                p.market().equals(MarketParams.HANDICAP) && p.side().equals(MarketParams.AWAY)
                        && p.line().doubleValue() == 0.5));
        assertTrue(picks.stream().anyMatch(p ->
                p.market().equals(MarketParams.HANDICAP) && p.side().equals(MarketParams.HOME)
                        && p.line().doubleValue() == 1.5));

        // Обе забьют — «да», исход — П2.
        assertTrue(picks.stream().anyMatch(p ->
                p.market().equals(MarketParams.BOTH_SCORE) && p.side().equals(MarketParams.OVER)));
        assertTrue(picks.stream().anyMatch(p ->
                p.market().equals(MarketParams.MATCH_RESULT) && p.side().equals(MarketParams.AWAY_WIN)));
    }

    @Test
    void everyPickHasExactlyOneSide() {
        // Половинные линии гарантируют: для каждого рынка выбрана ровно одна сторона,
        // а не обе сразу. Иначе «проходимость» снова превратится в частоту события.
        for (int home = 0; home <= 6; home++) {
            for (int away = 0; away <= 6; away++) {
                List<ScorePicks.Pick> picks = ScorePicks.forScore(home, away);

                assertEquals(1, count(picks, MarketParams.BOTH_SCORE, null),
                        home + ":" + away + " — одна сторона «обе забьют»");
                assertEquals(1, count(picks, MarketParams.MATCH_RESULT, null),
                        home + ":" + away + " — один исход");
                for (double line : new double[]{4.5, 5.5, 6.5}) {
                    assertEquals(1, countTotalLine(picks, line),
                            home + ":" + away + " — одна сторона тотала " + line);
                }
                for (double line : new double[]{-1.5, -0.5, 0.5, 1.5}) {
                    assertEquals(1, countHandicap(picks, line),
                            home + ":" + away + " — одна сторона форы " + line);
                }
            }
        }
    }

    @Test
    void correctScorePredictionWinsEveryMarket() {
        // Метод сказал 2:3, сыграли 2:3 — каждая ставка должна пройти.
        SimpleGame actual = game(2, 3);
        for (ScorePicks.Pick pick : ScorePicks.forScore(2, 3)) {
            assertEquals(BetEvaluator.Outcome.WIN, ScorePicks.settle(pick, actual),
                    "точное попадание в счёт: " + pick.market() + " " + pick.side() + " " + pick.line());
        }
    }

    @Test
    void wrongTotalPredictionLosesBothSidesOfThatLine() {
        // Предсказали 1:1 (тотал 2), сыграли 5:0 (тотал 5).
        // Тотал 4.5: предсказали «меньше», факт 5 > 4.5 → ставка проиграла.
        SimpleGame actual = game(5, 0);
        ScorePicks.Pick under45 = ScorePicks.forScore(1, 1).stream()
                .filter(p -> p.market().equals(MarketParams.TOTAL) && p.line().doubleValue() == 4.5)
                .findFirst().orElseThrow();

        assertEquals(MarketParams.UNDER, under45.side());
        assertEquals(BetEvaluator.Outcome.LOSE, ScorePicks.settle(under45, actual));
    }

    @Test
    void bothScoreFactsAreNotInverted() {
        // Предсказали 2:0 → «обе забьют: НЕТ». Факт 2:1 — обе забили, ставка проиграла.
        ScorePicks.Pick no = ScorePicks.forScore(2, 0).stream()
                .filter(p -> p.market().equals(MarketParams.BOTH_SCORE)).findFirst().orElseThrow();
        assertEquals(MarketParams.UNDER, no.side());
        assertEquals(BetEvaluator.Outcome.LOSE, ScorePicks.settle(no, game(2, 1)));
        // Факт 3:0 — одна не забила, ставка «нет» прошла.
        assertEquals(BetEvaluator.Outcome.WIN, ScorePicks.settle(no, game(3, 0)));
    }

    @Test
    void matchResultUsesRegulationTime() {
        // Предсказали ничью 2:2. Факт: 2:2 после трёх периодов, 3:2 в овертайме.
        SimpleGame ot = new SimpleGame(LocalDate.parse("2026-09-13"), 1, 10, 20,
                "H", "A", 3, 2, 2, 2, "2026/2027");
        ScorePicks.Pick draw = ScorePicks.forScore(2, 2).stream()
                .filter(p -> p.market().equals(MarketParams.MATCH_RESULT)).findFirst().orElseThrow();

        assertEquals(MarketParams.DRAW, draw.side());
        assertEquals(BetEvaluator.Outcome.WIN, ScorePicks.settle(draw, ot),
                "по основному времени ничья была — ставка прошла, несмотря на победу в ОТ");
    }

    @Test
    void goalsRoundsToNearestInt() {
        assertEquals(0, ScorePicks.goals(0));
        assertEquals(2, ScorePicks.goals(2.4));
        assertEquals(3, ScorePicks.goals(2.5));
        assertEquals(3, ScorePicks.goals(2.6));
    }

    private static int count(List<ScorePicks.Pick> picks, String market, Double unused) {
        return (int) picks.stream().filter(p -> p.market().equals(market)).count();
    }

    private static int countTotalLine(List<ScorePicks.Pick> picks, double line) {
        return (int) picks.stream().filter(p ->
                p.market().equals(MarketParams.TOTAL) && p.line().doubleValue() == line).count();
    }

    private static int countHandicap(List<ScorePicks.Pick> picks, double line) {
        return (int) picks.stream().filter(p ->
                p.market().equals(MarketParams.HANDICAP) && p.line().doubleValue() == line).count();
    }
}
