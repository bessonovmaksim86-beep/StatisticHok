package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TeamFormCalculatorTest {

    private static SimpleGame g(long id, String date, long home, long away, int hg, int ag) {
        return new SimpleGame(LocalDate.parse(date), id, home, away, "H" + home, "A" + away, hg, ag);
    }

    @Test
    void countsOnlyMatchesBeforeDate() {
        List<SimpleGame> games = List.of(
                g(1, "2025-10-01", 10, 20, 3, 1),
                g(2, "2025-10-05", 10, 30, 2, 2),
                g(3, "2025-10-20", 10, 20, 0, 4));

        TeamFormCalculator calc = new TeamFormCalculator(games);
        // До 20-го октября у команды 10 два домашних матча: 3:1 и 2:2.
        TeamForm before = calc.form(10, LocalDate.parse("2025-10-20"), 10);

        assertEquals(2, before.games());
        assertEquals(2.5, before.scoredHome(), 0.001);
        assertEquals(1.5, before.concededHome(), 0.001);
        assertEquals(0, before.scoredAway(), 0.001);
    }

    @Test
    void windowLimitsSampleSize() {
        List<SimpleGame> games = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            games.add(g(i, String.format("2025-10-%02d", i), 10, 20, 2, 1));
        }
        TeamFormCalculator calc = new TeamFormCalculator(games);

        assertEquals(3, calc.form(10, LocalDate.parse("2025-11-01"), 3).games());
        assertEquals(10, calc.form(10, LocalDate.parse("2025-11-01"), 10).games(),
                "окно ограничивает выборку сверху");
        assertEquals(12, calc.form(10, LocalDate.parse("2025-11-01"), 20).games(),
                "при окне больше имеющихся матчей берётся всё");
    }

    @Test
    void emptyFormWhenNoHistory() {
        TeamFormCalculator calc = new TeamFormCalculator(List.of(g(1, "2025-10-01", 10, 20, 3, 1)));
        TeamForm form = calc.form(99, LocalDate.parse("2025-12-01"), 10);

        assertFalse(form.hasData());
        assertEquals(0, form.games());
    }

    @Test
    void headToHeadKeepsOnlyDuel() {
        List<SimpleGame> games = List.of(
                g(1, "2025-10-01", 10, 20, 3, 1),
                g(2, "2025-10-04", 10, 30, 2, 2),
                g(3, "2025-10-08", 20, 10, 2, 4));

        TeamFormCalculator calc = new TeamFormCalculator(games);
        List<SimpleGame> h2h = calc.headToHead(10, 20, LocalDate.parse("2025-11-01"), 5);

        assertEquals(2, h2h.size());
        assertEquals(3, h2h.get(0).gameId(), "свежая встреча (08.10) должна быть первой");
        assertEquals(1, h2h.get(1).gameId());
    }

    @Test
    void leagueAverageIgnoresFuture() {
        List<SimpleGame> games = List.of(
                g(1, "2025-10-01", 10, 20, 3, 1),
                g(2, "2025-10-05", 10, 30, 2, 2));
        TeamFormCalculator calc = new TeamFormCalculator(games);

        // До 05.10 сыгран один матч с 4 шайбами.
        assertEquals(4.0, calc.leagueAverageGoals(LocalDate.parse("2025-10-05")), 0.001);
        // Оба матча дают (4 + 4) / 2 = 4.
        assertEquals(4.0, calc.leagueAverageGoals(LocalDate.MAX), 0.001);
        assertEquals(2, calc.matchesBefore(LocalDate.MAX));
    }
}
