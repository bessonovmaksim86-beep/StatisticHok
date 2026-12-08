package ru.hockey.stats.calc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Считает форму команд по историческим матчам.
 *
 * В исходном StaticsBase форма считалась двумя SQL-запросами на каждое окно для каждого матча
 * (df4 -> df5 -> searchB x2, окон пять) — то есть около десяти запросов на одну команду в одном матче.
 * Здесь весь массив финальных матчей лиги выгружается один раз и форма считается из памяти,
 * поэтому пересчёт всей лиги занимает секунды, а не десятки минут.
 */
public class TeamFormCalculator {

    private final List<SimpleGame> chronological;
    private final Map<Long, List<SimpleGame>> byTeam = new HashMap<>();

    public TeamFormCalculator(List<SimpleGame> games) {
        this.chronological = new ArrayList<>(games);
        this.chronological.sort(Comparator.comparing(SimpleGame::date).thenComparingLong(SimpleGame::gameId));
        for (SimpleGame g : this.chronological) {
            byTeam.computeIfAbsent(g.homeId(), k -> new ArrayList<>()).add(g);
            byTeam.computeIfAbsent(g.awayId(), k -> new ArrayList<>()).add(g);
        }
    }

    public List<SimpleGame> games() {
        return chronological;
    }

    /**
     * Форма команды по последним {@code window} матчам, сыгранным строго до даты {@code before}.
     * Матчи после {@code before} не участвуют — иначе расчёт подглядывает в будущее.
     */
    public TeamForm form(long teamId, LocalDate before, int window) {
        List<SimpleGame> recent = lastBefore(teamId, before, window);
        if (recent.isEmpty()) {
            return TeamForm.empty();
        }

        int homeGames = 0;
        int awayGames = 0;
        int scored = 0;
        int conceded = 0;
        int scoredHome = 0;
        int concededHome = 0;
        int scoredAway = 0;
        int concededAway = 0;
        int minScored = Integer.MAX_VALUE;
        int maxScored = 0;
        int minConceded = Integer.MAX_VALUE;
        int maxConceded = 0;

        for (SimpleGame g : recent) {
            boolean atHome = g.isHome(teamId);
            int scoredHere = atHome ? g.scoredByHome() : g.scoredByAway();
            int concededHere = atHome ? g.scoredByAway() : g.scoredByHome();
            scored += scoredHere;
            conceded += concededHere;

            if (atHome) {
                homeGames++;
                scoredHome += scoredHere;
                concededHome += concededHere;
            } else {
                awayGames++;
                scoredAway += scoredHere;
                concededAway += concededHere;
            }

            minScored = Math.min(minScored, scoredHere);
            maxScored = Math.max(maxScored, scoredHere);
            minConceded = Math.min(minConceded, concededHere);
            maxConceded = Math.max(maxConceded, concededHere);
        }

        int n = recent.size();
        return new TeamForm(
                n,
                homeGames,
                awayGames,
                (double) scored / n,
                (double) conceded / n,
                homeGames == 0 ? 0 : (double) scoredHome / homeGames,
                homeGames == 0 ? 0 : (double) concededHome / homeGames,
                awayGames == 0 ? 0 : (double) scoredAway / awayGames,
                awayGames == 0 ? 0 : (double) concededAway / awayGames,
                minScored == Integer.MAX_VALUE ? 0 : minScored,
                maxScored,
                minConceded == Integer.MAX_VALUE ? 0 : minConceded,
                maxConceded);
    }

    /**
     * Последовательность исходов команды «W»/«L»/«D» по последним {@code window} матчам
     * строго до даты {@code before}, от старых к новым. Нужна стратегиям на сериях
     * (Март, Заслон, Качели, Трендовая): им важен порядок результатов, а не средние.
     *
     * <p>Исход берётся по итоговому счёту — как {@code rezultat()} в исходном
     * {@code StaticsBase}: поражение в овертайме остаётся поражением. Если считать по
     * основным периодам, каждый овертайм давал бы «D» и рвал серию, из-за чего
     * сигналы в NHL почти не появлялись бы.
     */
    public List<String> results(long teamId, LocalDate before, int window) {
        List<SimpleGame> recent = lastBefore(teamId, before, window);
        List<String> out = new ArrayList<>(recent.size());
        for (int i = recent.size() - 1; i >= 0; i--) {
            SimpleGame g = recent.get(i);
            boolean atHome = g.isHome(teamId);
            int scored = atHome ? g.scoredByHome() : g.scoredByAway();
            int conceded = atHome ? g.scoredByAway() : g.scoredByHome();
            out.add(scored > conceded ? "W" : scored < conceded ? "L" : "D");
        }
        return out;
    }

    /** Матчи одной команды против другой (head-to-head) до даты {@code before}. */
    public List<SimpleGame> headToHead(long teamA, long teamB, LocalDate before, int window) {
        List<SimpleGame> result = new ArrayList<>();
        for (SimpleGame g : byTeam.getOrDefault(teamA, List.of())) {
            if (g.date().isBefore(before) && (g.homeId() == teamB || g.awayId() == teamB)) {
                result.add(g);
            }
        }
        result.sort(Comparator.comparing(SimpleGame::date).thenComparingLong(SimpleGame::gameId).reversed());
        return result.size() > window ? new ArrayList<>(result.subList(0, window)) : result;
    }

    /** Средняя результативность матча в лиге до даты — коэффициент «штрафа» за силу соперника (аналог shg/seg). */
    public double leagueAverageGoals(LocalDate before) {
        int total = 0;
        int count = 0;
        for (SimpleGame g : chronological) {
            if (g.date().isBefore(before)) {
                total += g.total();
                count++;
            }
        }
        return count == 0 ? 0 : (double) total / count;
    }

    public int matchesBefore(LocalDate before) {
        int count = 0;
        for (SimpleGame g : chronological) {
            if (g.date().isBefore(before)) {
                count++;
            }
        }
        return count;
    }

    private List<SimpleGame> lastBefore(long teamId, LocalDate before, int window) {
        List<SimpleGame> all = byTeam.getOrDefault(teamId, List.of());
        List<SimpleGame> picked = new ArrayList<>(Math.min(window, all.size()));
        for (int i = all.size() - 1; i >= 0 && picked.size() < window; i--) {
            SimpleGame g = all.get(i);
            if (g.date().isBefore(before)) {
                picked.add(g);
            }
        }
        return picked;
    }
}
