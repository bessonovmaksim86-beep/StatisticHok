package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TotalPredictorTest {

    private static SimpleGame g(long id, String date, long home, long away, int hg, int ag) {
        return new SimpleGame(LocalDate.parse(date), id, home, away, "Home", "Away", hg, ag);
    }

    /** Команда 10 забивает стабильно много, команда 20 — мало. */
    private static List<SimpleGame> season() {
        List<SimpleGame> games = new ArrayList<>();
        long id = 1;
        for (int i = 1; i <= 8; i++) {
            games.add(g(id++, String.format("2025-09-%02d", i), 10, 20 + (i % 3), 4, 1));
            games.add(g(id++, String.format("2025-09-%02d", i + 10), 20 + (i % 3), 10, 2, 3));
        }
        return games;
    }

    @Test
    void noPredictionWithoutHistory() {
        TeamFormCalculator calc = new TeamFormCalculator(season());
        // Матч в начале сезона: истории до него нет.
        SimpleGame first = g(900, "2025-09-01", 10, 20, 0, 0);

        for (String method : TotalPredictor.METHODS) {
            TotalPredictor.Prediction p = TotalPredictor.predict(method, calc, first, 5.0);
            assertTrue(p.isEmpty(), method + " не должен прогнозировать без истории");
        }
    }

    @Test
    void methodsPredictAfterEnoughHistory() {
        TeamFormCalculator calc = new TeamFormCalculator(season());
        SimpleGame late = g(900, "2025-10-01", 10, 20, 0, 0);

        // Метод2 намеренно молчит на плоской форме — ему нужен рост (см. отдельный тест).
        for (String method : List.of("Метод1", "Метод3", "Метод4", "Метод5", "Метод6", "Метод7")) {
            TotalPredictor.Prediction p = TotalPredictor.predict(method, calc, late, 5.0);
            assertFalse(p.isEmpty(), method + " должен дать прогноз после 16 матчей сезона");
            assertTrue(p.homeTotal() > 0, method + ": тотал хозяев");
            assertTrue(p.awayTotal() > 0, method + ": тотал гостей");
        }
    }

    @Test
    void method2StaysSilentOnFlatForm() {
        // Плоская форма — это одинаковые средние на коротком и длинном окне у ОБОИХ команд.
        // Выборка season() для этого не годится: у второй команды там 1,1,2,2, то есть
        // форма как раз растёт, и метод обязан её подхватить.
        List<SimpleGame> flat = new ArrayList<>();
        flat.add(g(1, "2025-09-01", 10, 20, 3, 2));
        flat.add(g(2, "2025-09-05", 10, 20, 3, 2));
        flat.add(g(3, "2025-09-10", 20, 10, 2, 3));
        flat.add(g(4, "2025-09-15", 20, 10, 2, 3));
        TeamFormCalculator calc = new TeamFormCalculator(flat);

        TotalPredictor.Prediction p = TotalPredictor.predict("Метод2", calc,
                g(900, "2025-10-01", 10, 20, 0, 0), 5.0);

        assertTrue(p.isEmpty(), "на неизменной форме Метод2 не должен выдавать сигнал");
    }

    @Test
    void method2FiresOnRisingForm() {
        List<SimpleGame> games = new ArrayList<>();
        // Первые матчи — мало голов, последние — много: форма растёт.
        games.add(g(1, "2025-09-01", 10, 20, 1, 1));
        games.add(g(2, "2025-09-05", 10, 20, 1, 0));
        games.add(g(3, "2025-09-10", 10, 20, 4, 3));
        games.add(g(4, "2025-09-15", 10, 20, 5, 2));
        TeamFormCalculator calc = new TeamFormCalculator(games);

        TotalPredictor.Prediction p = TotalPredictor.predict("Метод2", calc,
                g(900, "2025-10-01", 10, 20, 0, 0), 5.0);
        assertFalse(p.isEmpty(), "на растущей форме Метод2 обязан сработать");
    }

    @Test
    void strongerTeamGetsHigherTotal() {
        TeamFormCalculator calc = new TeamFormCalculator(season());
        SimpleGame late = g(900, "2025-10-01", 10, 20, 0, 0);

        for (String method : List.of("Метод1", "Метод5", "Метод6")) {
            TotalPredictor.Prediction p = TotalPredictor.predict(method, calc, late, 5.0);
            assertTrue(p.homeTotal() > p.awayTotal(),
                    method + ": команда с 4 шайбами за матч должна получать больший прогноз, "
                            + "получили " + p.homeTotal() + " vs " + p.awayTotal());
        }
    }

    @Test
    void headToHeadMethodUsesOnlyDuels() {
        TeamFormCalculator calc = new TeamFormCalculator(season());
        SimpleGame late = g(900, "2025-10-01", 10, 20, 0, 0);

        TotalPredictor.Prediction p = TotalPredictor.predict("Метод4", calc, late, 5.0);
        // В 4 очных встречах команда 10 забивала 4, 3, 4, 3 → среднее 3.5;
        // разрыв 3.5 - 1.5 = 2, поэтому прогноз сдвигается на +1 (правило Метод4).
        assertEquals(4, calc.headToHead(10, 20, late.date(), 5).size(),
                "в выборке должно быть ровно 4 очные встречи");
        assertEquals(4.5, p.homeTotal(), 0.01);
        assertEquals(0.5, p.awayTotal(), 0.01);
    }

    @Test
    void matchTotalIsSumOfTeams() {
        TeamFormCalculator calc = new TeamFormCalculator(season());
        TotalPredictor.Prediction p = TotalPredictor.predict("Метод3", calc,
                g(900, "2025-10-01", 10, 20, 0, 0), 5.0);

        assertEquals(p.homeTotal() + p.awayTotal(), p.matchTotal(), 0.0001);
    }
}
