package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Новые ситуационные стратегии НБА: выездная серия, летдаун, ответ после разгрома,
 * «против серии» и командный тотал. Контекст собирается вручную — как его собрал бы
 * {@code NbaStrategyService.History} по матчам строго до текущего.
 */
class NbaStrategiesTest {

    /** Контекст по умолчанию: все условия новых стратегий выключены. */
    private static ContextBuilder base() {
        return new ContextBuilder();
    }

    /** Обёртка над рекордом: поля по умолчанию — «нейтральный матч». */
    private static final class ContextBuilder {
        private int homeRestDays = 2;
        private int awayRestDays = 2;
        private List<String> homeResults = List.of("W", "L");
        private List<String> awayResults = List.of("W", "L");
        private double homeAvgTotal = 220;
        private double awayAvgTotal = 220;
        private int homeGames = 6;
        private int awayGames = 6;
        private int homeGames4 = 1;
        private int awayGames4 = 1;
        private int homeTripGames = 0;
        private int awayTripGames = 0;
        private boolean homeLetdown;
        private boolean awayLetdown;
        private boolean homeBounce;
        private boolean awayBounce;
        private double homeAvgPoints = 110;
        private double awayAvgPoints = 110;
        private Double homeTtLine;
        private Double awayTtLine;

        ContextBuilder homeTrip(int n) { homeTripGames = n; return this; }
        ContextBuilder awayTrip(int n) { awayTripGames = n; return this; }
        ContextBuilder homeLetdown(boolean v) { homeLetdown = v; return this; }
        ContextBuilder awayLetdown(boolean v) { awayLetdown = v; return this; }
        ContextBuilder homeBounce(boolean v) { homeBounce = v; return this; }
        ContextBuilder awayBounce(boolean v) { awayBounce = v; return this; }
        ContextBuilder homeResults(List<String> v) { homeResults = v; return this; }
        ContextBuilder awayResults(List<String> v) { awayResults = v; return this; }
        ContextBuilder homeAvgPoints(double v) { homeAvgPoints = v; return this; }
        ContextBuilder awayAvgPoints(double v) { awayAvgPoints = v; return this; }
        ContextBuilder homeTtLine(Double v) { homeTtLine = v; return this; }
        ContextBuilder awayTtLine(Double v) { awayTtLine = v; return this; }
        ContextBuilder homeGames(int v) { homeGames = v; return this; }
        ContextBuilder awayGames(int v) { awayGames = v; return this; }

        NbaStrategies.Context build() {
            return new NbaStrategies.Context(true,
                    homeRestDays, awayRestDays, homeResults, awayResults,
                    homeAvgTotal, awayAvgTotal, homeGames, awayGames,
                    homeGames4, awayGames4, false, false,
                    homeTripGames, awayTripGames,
                    homeLetdown, awayLetdown, homeBounce, awayBounce,
                    homeAvgPoints, awayAvgPoints, homeTtLine, awayTtLine);
        }
    }

    // ===================== Выездная серия =====================

    @Test
    void roadTripFiresFromThirdGame() {
        // Гости в третьей игре выездной серии: два гостевых матча позади.
        Optional<NbaStrategies.Signal> sig = NbaStrategies.signal("Выездная серия",
                base().awayTrip(2).build());
        assertTrue(sig.isPresent());
        assertEquals(MarketParams.HOME, sig.get().side());
        assertEquals(MarketParams.MATCH_RESULT, sig.get().market());
    }

    @Test
    void roadTripSilentOnFirstTwoGames() {
        assertTrue(NbaStrategies.signal("Выездная серия", base().awayTrip(1).build()).isEmpty());
        assertTrue(NbaStrategies.signal("Выездная серия", base().awayTrip(0).build()).isEmpty());
    }

    // ===================== Летдаун и ответ после разгрома =====================

    @Test
    void letdownBetsAgainstBlowoutWinner() {
        Optional<NbaStrategies.Signal> sig = NbaStrategies.signal("Летдаун",
                base().homeLetdown(true).build());
        assertTrue(sig.isPresent());
        assertEquals(MarketParams.AWAY, sig.get().side());
    }

    @Test
    void letdownSilentWhenBothOrNeither() {
        assertTrue(NbaStrategies.signal("Летдаун",
                base().homeLetdown(true).awayLetdown(true).build()).isEmpty());
        assertTrue(NbaStrategies.signal("Летдаун", base().build()).isEmpty());
    }

    @Test
    void bouncebackBetsOnBlowoutLoser() {
        Optional<NbaStrategies.Signal> sig = NbaStrategies.signal("Ответ после разгрома",
                base().awayBounce(true).build());
        assertTrue(sig.isPresent());
        assertEquals(MarketParams.AWAY, sig.get().side());
    }

    @Test
    void letdownAndBouncebackAreMutuallyExclusiveSignals() {
        // Одна и та же игра не может быть и летдауном, и ответом для одной команды.
        NbaStrategies.Context ctx = base().homeLetdown(true).build();
        assertTrue(NbaStrategies.signal("Летдаун", ctx).isPresent());
        assertTrue(NbaStrategies.signal("Ответ после разгрома", ctx).isEmpty());
    }

    // ===================== Против серии =====================

    @Test
    void fadeStreakBetsAgainstHotTeam() {
        Optional<NbaStrategies.Signal> sig = NbaStrategies.signal("Против серии",
                base().homeResults(List.of("W", "W", "W")).build());
        assertTrue(sig.isPresent());
        assertEquals(MarketParams.AWAY, sig.get().side());
    }

    @Test
    void fadeStreakSilentWhenBothHot() {
        assertTrue(NbaStrategies.signal("Против серии",
                base().homeResults(List.of("W", "W", "W"))
                        .awayResults(List.of("W", "W", "W")).build()).isEmpty());
    }

    @Test
    void hotHandAndFadeAreMirrorImages() {
        NbaStrategies.Context ctx = base().awayResults(List.of("L", "W", "W", "W")).build();
        assertEquals(MarketParams.AWAY, NbaStrategies.signal("Горячая рука", ctx).orElseThrow().side());
        assertEquals(MarketParams.HOME, NbaStrategies.signal("Против серии", ctx).orElseThrow().side());
    }

    // ===================== Командный тотал =====================

    @Test
    void teamTotalBetsOverWhenFormAboveLine() {
        // Хозяева в среднем 118 очков при линии 112.5 — отклонение 5.5 ≥ порога.
        Optional<NbaStrategies.Signal> sig = NbaStrategies.signal("Командный тотал",
                base().homeAvgPoints(118).homeTtLine(112.5).build());
        assertTrue(sig.isPresent());
        assertEquals(MarketParams.TEAM_TOTAL, sig.get().market());
        assertEquals(MarketParams.OVER, sig.get().side());
        assertEquals(MarketParams.HOME, sig.get().teamRef());
        assertEquals(118.0, sig.get().expectedTotal());
    }

    @Test
    void teamTotalBetsUnderWhenFormBelowLine() {
        Optional<NbaStrategies.Signal> sig = NbaStrategies.signal("Командный тотал",
                base().awayAvgPoints(104).awayTtLine(110.5).build());
        assertTrue(sig.isPresent());
        assertEquals(MarketParams.UNDER, sig.get().side());
        assertEquals(MarketParams.AWAY, sig.get().teamRef());
    }

    @Test
    void teamTotalPicksBiggerDeviation() {
        // У хозяев отклонение 3.5, у гостей 6 — ставим по гостям.
        Optional<NbaStrategies.Signal> sig = NbaStrategies.signal("Командный тотал",
                base().homeAvgPoints(116).homeTtLine(112.5)
                        .awayAvgPoints(104).awayTtLine(110.0).build());
        assertTrue(sig.isPresent());
        assertEquals(MarketParams.AWAY, sig.get().teamRef());
        assertEquals(MarketParams.UNDER, sig.get().side());
    }

    @Test
    void teamTotalSilentOnNoiseAndNoLines() {
        // Отклонение меньше порога — шум.
        assertTrue(NbaStrategies.signal("Командный тотал",
                base().homeAvgPoints(113).homeTtLine(112.5).build()).isEmpty());
        // Линий нет вовсе.
        assertTrue(NbaStrategies.signal("Командный тотал", base().build()).isEmpty());
        // Мало матчей в окне.
        assertTrue(NbaStrategies.signal("Командный тотал",
                base().homeGames(3).homeAvgPoints(118).homeTtLine(112.5).build()).isEmpty());
    }

    // ===================== Регрессия старых стратегий =====================

    @Test
    void oldStrategiesStillWork() {
        // Отдых: разрыв в два дня.
        NbaStrategies.Context restCtx = new NbaStrategies.Context(true,
                4, 1, List.of("W"), List.of("L"), 220, 220, 6, 6, 1, 1,
                false, false, 0, 0, false, false, false, false,
                110, 110, null, null);
        assertEquals(MarketParams.HOME,
                NbaStrategies.signal("Отдых", restCtx).orElseThrow().side());
        // Базовая «Дом»-стратегия срабатывает на любом контексте.
        assertTrue(NbaStrategies.signal("Дом", restCtx).isPresent());
    }

    @Test
    void allStrategiesHaveSignalOrEmpty() {
        // Ни одна стратегия не должна падать на нейтральном контексте.
        NbaStrategies.Context ctx = base().build();
        for (String strategy : NbaStrategies.STRATEGIES) {
            assertDoesNotThrow(() -> NbaStrategies.signal(strategy, ctx), strategy);
        }
    }
}