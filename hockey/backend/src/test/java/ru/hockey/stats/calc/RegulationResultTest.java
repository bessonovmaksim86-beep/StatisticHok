package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.Team;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Рынок исхода (П1/Х/П2) играется по основным трём периодам.
 * В NHL итоговый счёт включает овертайм, и по нему ничьих не бывает вовсе.
 */
class RegulationResultTest {

    private static Game overtimeGame(long id, int[] p1, int[] p2, int[] p3, int[] ot,
                                     Team home, Team away) {
        Game g = new Game();
        g.setId(id);
        g.setPlayDate(LocalDate.parse("2026-01-10").plusDays(id));
        g.setHomeTeam(home);
        g.setAwayTeam(away);
        g.setHomeScore(p1[0] + p2[0] + p3[0] + ot[0]);
        g.setAwayScore(p1[1] + p2[1] + p3[1] + ot[1]);
        g.setStatus(Game.FINAL);
        g.addPeriod(1, p1[0], p1[1]);
        g.addPeriod(2, p2[0], p2[1]);
        g.addPeriod(3, p3[0], p3[1]);
        g.addPeriod(4, ot[0], ot[1]);
        return g;
    }

    @Test
    void drawAfterThreePeriodsIsADrawEvenThoughFinalScoreDiffers() {
        League league = new League();
        league.setCode("NHL");
        Team home = new Team(league, "Boston", "BOS", null);
        home.setId(1L);
        Team away = new Team(league, "Toronto", "TOR", null);
        away.setId(2L);

        // 2:2 после трёх периодов, 3:2 в итоге — матч решён в овертайме.
        Game g = overtimeGame(10L, new int[]{1, 0}, new int[]{0, 2}, new int[]{1, 0},
                new int[]{1, 0}, home, away);

        List<SimpleGame> simple = RoiCalculator.toSimple(List.of(g), Map.of(10L, new int[]{2, 2}));
        SimpleGame s = simple.get(0);

        assertEquals(3, s.scoredByHome(), "тоталы и форы считаются по итоговому счёту");
        assertEquals(2, s.scoredByAway());
        assertEquals(2, s.homeGoalsReg(), "исход считается по счёту после трёх периодов");
        assertEquals(2, s.awayGoalsReg());
        assertTrue(s.decidedInOvertime());
        // Ровно один из трёх исходов должен быть фактом: ничья, а не победа.
        assertEquals(1L, s.homeGoalsReg() == s.awayGoalsReg() ? 1L : 0L);
    }

    @Test
    void gameWithoutPeriodsFallsBackToFinalScore() {
        League league = new League();
        league.setCode("KHL");
        Team home = new Team(league, "СКА", "SKA", null);
        home.setId(3L);
        Team away = new Team(league, "ЦСКА", "CSKA", null);
        away.setId(4L);

        Game g = new Game();
        g.setId(77L);
        g.setPlayDate(LocalDate.parse("2026-02-01"));
        g.setHomeTeam(home);
        g.setAwayTeam(away);
        g.setHomeScore(4);
        g.setAwayScore(1);
        g.setStatus(Game.FINAL);

        SimpleGame s = RoiCalculator.toSimple(List.of(g)).get(0);
        assertEquals(4, s.homeGoalsReg());
        assertEquals(1, s.awayGoalsReg());
        assertFalse(s.decidedInOvertime());
    }

    @Test
    void regulationScoreOfAwayWinIsNotFlipped() {
        League league = new League();
        league.setCode("NHL");
        Team home = new Team(league, "Utah", "UTA", null);
        home.setId(5L);
        Team away = new Team(league, "Seattle", "SEA", null);
        away.setId(6L);

        // 1:3 после трёх периодов — победа гостей и в основном времени, и в итоге.
        Game g = overtimeGame(20, new int[]{0, 1}, new int[]{1, 1}, new int[]{0, 1},
                new int[]{0, 0}, home, away);

        SimpleGame s = RoiCalculator.toSimple(List.of(g), Map.of(20L, new int[]{1, 3})).get(0);
        assertEquals(1, s.homeGoalsReg() < s.awayGoalsReg() ? 1 : 0, "факт — победа гостей");
    }
}
