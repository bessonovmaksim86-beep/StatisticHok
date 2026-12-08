package ru.hockey.stats.calc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.domain.CalcRun;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.MarketStat;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.repo.CalcRunRepository;
import ru.hockey.stats.repo.GamePeriodRepository;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.MarketStatRepository;
import ru.hockey.stats.repo.OddsLineRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Расчёт ROI по всем рынкам и всем методам на историческом массиве матчей лиги.
 *
 * Новая семантика: каждый метод прогнозирует **целочисленный счёт** (например 2:3).
 * Из этого счёта выводятся конкретные ставки на каждый рынок, и для каждой ставки
 * считается реальное попадание (прошло / не прошло) по фактическому результату матча.
 *
 * Статистика разбивается по сезонам: «текущий сезон» и «прошлый сезон» показываются
 * отдельными графами, чтобы видеть смещение динамики.
 */
@Service
public class RoiCalculator {

    private static final Logger log = LoggerFactory.getLogger(RoiCalculator.class);

    /** Минимум матчей в сезоне, чтобы считать статистику осмысленной. */
    private static final int MIN_SEASON_GAMES = 20;

    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;
    private final CalcRunRepository calcRunRepo;
    private final MarketStatRepository marketStatRepo;
    private final GamePeriodRepository periodRepo;
    /**
     * Кэш истории стратегий. Пересчёт означает, что матчей или котировок стало больше,
     * поэтому кэш нужно сбросить — иначе «Обновить» обновило бы статистику рынков, а
     * стратегии и подбор остались бы на старых данных.
     */
    private final org.springframework.beans.factory.ObjectProvider<StrategyCalculatorService> strategies;

    /**
     * Считать только ставки с реальной котировкой на линию. По умолчанию включено:
     * матч без котировки на этот рынок не участвует в историческом анализе —
     * ROI по выдуманному коэффициенту искажал бы картину.
     */
    @org.springframework.beans.factory.annotation.Value("${feed.odds.require-real:true}")
    private boolean requireRealOdds;

    public RoiCalculator(GameRepository gameRepo, OddsLineRepository oddsRepo,
                         CalcRunRepository calcRunRepo, MarketStatRepository marketStatRepo,
                         GamePeriodRepository periodRepo,
                         org.springframework.beans.factory.ObjectProvider<StrategyCalculatorService> strategies) {
        this.gameRepo = gameRepo;
        this.oddsRepo = oddsRepo;
        this.calcRunRepo = calcRunRepo;
        this.marketStatRepo = marketStatRepo;
        this.periodRepo = periodRepo;
        this.strategies = strategies;
    }

    /** Ключ статистики: рынок + сторона + линия + команда (для тоталов). */
    private record Key(String market, String side, BigDecimal line, String teamRef, String season) {
    }

    /** Накопитель исходов по одному рынку. */
    private static final class Accumulator {
        private BigDecimal profit = BigDecimal.ZERO;
        private BigDecimal coefSum = BigDecimal.ZERO;
        private int wins, losses, pushes;

        void add(BetEvaluator.Outcome outcome, BigDecimal coef) {
            switch (outcome) {
                case WIN -> { wins++; profit = profit.add(coef).subtract(BigDecimal.ONE); }
                case LOSE -> { losses++; profit = profit.subtract(BigDecimal.ONE); }
                case PUSH -> pushes++;
            }
            coefSum = coefSum.add(coef);
        }

        Record toResult() {
            int settled = wins + losses;
            BigDecimal roi = settled == 0 ? BigDecimal.ZERO
                    : profit.divide(BigDecimal.valueOf(settled), 6, java.math.RoundingMode.HALF_UP);
            BigDecimal avgCoef = (wins + losses + pushes) == 0 ? BigDecimal.ZERO
                    : coefSum.divide(BigDecimal.valueOf(wins + losses + pushes), 3, java.math.RoundingMode.HALF_UP);
            return new Record(roi, wins, losses, pushes, avgCoef);
        }
    }

    private record Record(BigDecimal roi, int wins, int losses, int pushes, BigDecimal avgCoef) {
    }

    /**
     * Один запуск расчёта по всем методам. Создаёт по CalcRun на метод и заполняет MarketStat
     * с полем {@code season} для каждой лиги.
     */
    @Transactional
    public List<CalcRun> recalculate(String leagueCode) {
        List<Game> games = gameRepo.findFinalByLeague(leagueCode);
        if (games.size() < 20) {
            log.warn("Лига {}: матчей всего {}, расчёт пропущен", leagueCode, games.size());
            return List.of();
        }

        Map<Long, int[]> regulation = regulationScores(leagueCode);
        List<SimpleGame> simple = toSimple(games, regulation);
        TeamFormCalculator formCalc = new TeamFormCalculator(simple);
        double leagueAvgGoals = formCalc.leagueAverageGoals(java.time.LocalDate.MAX);

        List<Long> ids = simple.stream().map(SimpleGame::gameId).toList();
        Map<Long, List<OddsLine>> oddsByGame = oddsRepo.findByGameIdIn(ids).stream()
                .collect(Collectors.groupingBy(o -> o.getGame().getId()));

        List<CalcRun> runs = new ArrayList<>();
        for (String method : TotalPredictor.METHODS) {
            runs.add(runMethod(leagueCode, method, formCalc, simple, oddsByGame, leagueAvgGoals));
        }
        strategies.ifAvailable(StrategyCalculatorService::invalidate);
        return runs;
    }

    private CalcRun runMethod(String leagueCode, String method, TeamFormCalculator formCalc,
                              List<SimpleGame> simple, Map<Long, List<OddsLine>> oddsByGame,
                              double leagueAvgGoals) {
        CalcRun run = new CalcRun();
        run.setLeagueCode(leagueCode);
        run.setMethod(method);
        run.setWindowSize(10);
        run.setStartedAt(LocalDateTime.now());
        run.setStatus(CalcRun.RUNNING);
        calcRunRepo.save(run);

        Map<Key, Accumulator> accs = new LinkedHashMap<>();
        int predicted = 0;

        for (SimpleGame g : simple) {
            String season = g.season();
            if (season == null || season.isEmpty()) continue;

            TotalPredictor.Prediction p = TotalPredictor.predict(method, formCalc, g, leagueAvgGoals);
            if (p.isEmpty()) continue;
            predicted++;

            int ph = ScorePicks.goals(p.homeTotal());
            int pa = ScorePicks.goals(p.awayTotal());
            List<ScorePicks.Pick> picks = ScorePicks.forScore(ph, pa);
            List<OddsLine> odds = oddsByGame.getOrDefault(g.gameId(), List.of());

            for (ScorePicks.Pick pick : picks) {
                // Без живой котировки на линию ставку считать нельзя: она выпадает из анализа,
                // а не подменяется синтетикой (иначе ROI считался бы по выдуманному коэффициенту).
                BigDecimal coef = requireRealOdds ? Pricing.real(odds, pick) : Pricing.coef(odds, pick);
                if (coef == null) continue;
                BetEvaluator.Outcome outcome = ScorePicks.settle(pick, g);
                Key key = new Key(pick.market(), pick.side(), pick.line(), pick.teamRef(), season);
                accs.computeIfAbsent(key, k -> new Accumulator()).add(outcome, coef);
            }
        }

        List<MarketStat> stats = new ArrayList<>();
        accs.forEach((key, acc) -> {
            Record r = acc.toResult();
            // Пропускаем сезоны с недостаточным объёмом
            if (r.wins() + r.losses() < MIN_SEASON_GAMES) return;
            MarketStat s = new MarketStat();
            s.setCalcRun(run);
            s.setLeagueCode(leagueCode);
            s.setMethod(method);
            s.setMarket(key.market());
            s.setSide(key.side());
            s.setLine(key.line());
            s.setTeamRef(key.teamRef());
            s.setSeason(key.season());
            s.setWins(r.wins());
            s.setLosses(r.losses());
            s.setPushes(r.pushes());
            s.setRoi(r.roi());
            s.setAvgCoef(r.avgCoef());
            stats.add(s);
        });
        marketStatRepo.saveAll(stats);

        run.setGamesTotal(predicted);
        run.setFinishedAt(LocalDateTime.now());
        run.setStatus(CalcRun.DONE);
        run.setMessage("рынков: " + stats.size());
        calcRunRepo.save(run);
        log.info("{} / {}: сыграно матчей {}, рынков {}", leagueCode, method, predicted, stats.size());
        return run;
    }

    /** Счёт после основных трёх периодов по match id. */
    private Map<Long, int[]> regulationScores(String leagueCode) {
        Map<Long, int[]> result = new HashMap<>();
        for (GamePeriodRepository.RegulationScore row : periodRepo.findRegulationScores(leagueCode)) {
            if (row.getGameId() == null) continue;
            result.put(row.getGameId(), new int[]{
                    row.getHomeReg() == null ? 0 : row.getHomeReg().intValue(),
                    row.getAwayReg() == null ? 0 : row.getAwayReg().intValue()});
        }
        return result;
    }

    public static List<SimpleGame> toSimple(List<Game> games) {
        return toSimple(games, Map.of());
    }

    public static List<SimpleGame> toSimple(List<Game> games, Map<Long, int[]> regulation) {
        List<SimpleGame> result = new ArrayList<>(games.size());
        for (Game g : games) {
            int[] reg = regulation.get(g.getId());
            int homeReg = reg != null ? reg[0] : g.totalHome();
            int awayReg = reg != null ? reg[1] : g.totalAway();
            result.add(new SimpleGame(g.getPlayDate(), g.getId(),
                    g.getHomeTeam().getId(), g.getAwayTeam().getId(),
                    g.getHomeTeam().getName(), g.getAwayTeam().getName(),
                    g.totalHome(), g.totalAway(), homeReg, awayReg,
                    g.getSeason()));
        }
        return result;
    }
}
