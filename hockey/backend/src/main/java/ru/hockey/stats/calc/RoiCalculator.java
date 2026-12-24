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

    /**
     * Ключ рынка без сезона. Нужен потому, что «просадка сейчас» — величина хронологическая:
     * её определяет последний сыгранный матч метода на этом рынке, а не срез по сезону.
     */
    private record MarketKey(String market, String side, BigDecimal line, String teamRef) {
    }

    /**
     * Серия непопаданий по всей хронологии метода на одном рынке — <b>без разбивки по
     * сезонам</b>.
     *
     * <p>Сезон нужен для ROI и проходимости, но серию им резать нельзя. Пока серия
     * считается внутри сезона, в начале нового сезона «текущей» становится серия конца
     * прошлого: у NHL сезон 2025/2026 закрыт 14 июня, а «текущей просадкой» в подборе
     * показывалась полоса из 13 непопаданий, закончившаяся полгода назад. Хуже того,
     * если по рынку в новом сезоне строки ещё нет (сезон короче {@link #MIN_SEASON_GAMES}),
     * в подбор уходила серия закрытого сезона как «то, что происходит сейчас».
     *
     * <p>Здесь матчи подаются в хронологическом порядке ({@code findFinalByLeague}
     * сортирует по дате), поэтому серия подряд — это счёт подряд идущих поражений.
     * Возврат линии серию ни рвёт, ни продолжает: ставка не разыграна.
     */
    static final class StreakTracker {
        private int streak, maxStreak, streakSum, streakRuns;

        void add(BetEvaluator.Outcome outcome) {
            switch (outcome) {
                case WIN -> {
                    // Завершили полосу поражений — её длина идёт в среднее.
                    if (streak > 0) {
                        streakSum += streak;
                        streakRuns++;
                    }
                    streak = 0;
                }
                case LOSE -> {
                    streak++;
                    maxStreak = Math.max(maxStreak, streak);
                }
                default -> {
                    // Возврат линии счёт не меняет — просадка от него не растёт.
                }
            }
        }

        /** Сколько ставок подряд не зашло до последней победы. */
        int current() {
            return streak;
        }

        /** Худшая такая полоса за всю историю метода на этом рынке. */
        int max() {
            return maxStreak;
        }

        /**
         * Средняя длина <b>завершённых</b> полос непопаданий: пик оптимистичнее не бывает,
         * а обычная глубина провала видна только по среднему. Полоса, которая тянется на
         * конец истории, в среднее не входит — она ещё не закончилась.
         */
        BigDecimal avg() {
            return streakRuns == 0 ? BigDecimal.ZERO
                    : BigDecimal.valueOf((double) streakSum / streakRuns)
                            .setScale(2, java.math.RoundingMode.HALF_UP);
        }
    }

    /** Накопитель исходов по одному рынку. */
    static final class Accumulator {
        private BigDecimal profit = BigDecimal.ZERO;
        private BigDecimal coefSum = BigDecimal.ZERO;
        private int wins, losses, pushes;
        /**
         * Сколько ставок рынка имели реальную котировку. Проходимость (wins/losses)
         * считается по всем сыгранным матчам, а деньги — только по этим: у лиг без
         * букмекерской линии (Финляндия, Швеция, Чехия) иначе не было бы статистики
         * вовсе, а ROI по выдуманному коэффициенту был бы фикцией.
         */
        private int priced, pricedWins, pricedLosses;
        /**
         * Кривая прибыли flat-ставок: пик счёта и просадка от него в единицах ставки.
         *
         * <p>Оставлена справочно рядом с серией непопаданий: она отвечает на другой вопрос —
         * сколько денег съела полоса неудач с учётом коэффициентов. Считается по тем же
         * ставкам, что и прибыль, — без котировки прибыль неизвестна.
         *
         * <p>Серии непопаданий здесь нет намеренно: они живут в {@link StreakTracker} и
         * считаются по всей хронологии, а не по сезону.
         */
        private final Drawdown drawdown = new Drawdown();

        /**
         * @param coef реальная котировка ставки либо {@code null}, если её нет: исход
         *             при этом засчитывается, а прибыль и просадка — нет
         */
        void add(BetEvaluator.Outcome outcome, BigDecimal coef) {
            boolean hasPrice = coef != null && coef.signum() > 0;
            switch (outcome) {
                case WIN -> {
                    wins++;
                    if (hasPrice) {
                        pricedWins++;
                        profit = profit.add(coef).subtract(BigDecimal.ONE);
                    }
                }
                case LOSE -> {
                    losses++;
                    if (hasPrice) {
                        pricedLosses++;
                        profit = profit.subtract(BigDecimal.ONE);
                    }
                }
                // Возврат линии счёт не меняет — просадка от него не растёт.
                default -> pushes++;
            }
            if (!hasPrice) {
                return;
            }
            priced++;
            coefSum = coefSum.add(coef);
            double pnl = outcome == BetEvaluator.Outcome.WIN ? coef.doubleValue() - 1
                    : outcome == BetEvaluator.Outcome.LOSE ? -1 : 0;
            drawdown.add(pnl);
        }

        Record toResult() {
            // ROI — по ставкам с реальной котировкой: возврат линии оборот несёт, но
            // прибыль не меняет, поэтому в знаменателе только разыгранные.
            int pricedSettled = pricedWins + pricedLosses;
            BigDecimal roi = pricedSettled == 0 ? BigDecimal.ZERO
                    : profit.divide(BigDecimal.valueOf(pricedSettled), 6, java.math.RoundingMode.HALF_UP);
            BigDecimal avgCoef = priced == 0 ? BigDecimal.ZERO
                    : coefSum.divide(BigDecimal.valueOf(priced), 3, java.math.RoundingMode.HALF_UP);
            BigDecimal currentDrawdown = BigDecimal.valueOf(drawdown.current())
                    .setScale(3, java.math.RoundingMode.HALF_UP);
            BigDecimal worstDrawdown = BigDecimal.valueOf(drawdown.max())
                    .setScale(3, java.math.RoundingMode.HALF_UP);
            return new Record(roi, wins, losses, pushes, avgCoef,
                    currentDrawdown, worstDrawdown, priced);
        }
    }

    record Record(BigDecimal roi, int wins, int losses, int pushes, BigDecimal avgCoef,
                  BigDecimal currentDrawdown, BigDecimal maxDrawdown, int priced) {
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
        // Считаем не только семь базовых методов, но и их страховочные варианты
        // (Метод1_1, Метод1_2, …) и обратный расчёт (ОМетод1, …): выборка матчей у всех
        // одна и та же, меняется только линия оценки или направление ставки.
        for (String method : Methods.all()) {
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

        // Вариант считается по прогнозу своего базового метода: «Метод1_1» — это те же
        // матчи, что оценил «Метод1», но ставка берётся на линии, сдвинутой на шайбу,
        // а «ОМетод1» — на противоположной стороне той же линии.
        String baseMethod = Methods.base(method);

        Map<Key, Accumulator> accs = new LinkedHashMap<>();
        /** Серия непопаданий по всей хронологии метода: сезон её не разрывает. */
        Map<MarketKey, StreakTracker> streaks = new LinkedHashMap<>();
        int predicted = 0;

        for (SimpleGame g : simple) {
            String season = g.season();
            if (season == null || season.isEmpty()) continue;

            TotalPredictor.Prediction p = TotalPredictor.predict(baseMethod, formCalc, g, leagueAvgGoals);
            if (p.isEmpty()) continue;
            predicted++;

            int ph = ScorePicks.goals(p.homeTotal());
            int pa = ScorePicks.goals(p.awayTotal());
            List<ScorePicks.Pick> picks = Methods.picksFor(method, ph, pa);
            List<OddsLine> odds = oddsByGame.getOrDefault(g.gameId(), List.of());

            for (ScorePicks.Pick pick : picks) {
                // Без живой котировки на линию ROI по ставке не считаем: она выпадает из
                // денежной части анализа, а не подменяется синтетикой (иначе ROI считался бы
                // по выдуманному коэффициенту). Для страховки это особенно важно: линия
                // сдвинута, и цена на неё своя.
                //
                // Но исход (прошло/не прошло) засчитываем всегда: у чемпионатов без
                // букмекерской линии (SM-liiga, SHL, DEL, Чехия) иначе не оставалось бы
                // ни одной строки, и статистику по заходам там было бы не увидеть вовсе.
                BigDecimal coef = requireRealOdds ? Pricing.real(odds, pick) : Pricing.coef(odds, pick);
                BetEvaluator.Outcome outcome = ScorePicks.settle(pick, g);
                Key key = new Key(pick.market(), pick.side(), pick.line(), pick.teamRef(), season);
                accs.computeIfAbsent(key, k -> new Accumulator()).add(outcome, coef);
                // Серия ведётся по всем матчам метода, включая сезоны, которые потом
                // отбрасываются как короткие: «просадка сейчас» — про последние матчи,
                // а не про тот срез, который попал в таблицу.
                streaks.computeIfAbsent(new MarketKey(pick.market(), pick.side(), pick.line(),
                                pick.teamRef()), k -> new StreakTracker()).add(outcome);
            }
        }

        List<MarketStat> stats = new ArrayList<>();
        accs.forEach((key, acc) -> {
            Record r = acc.toResult();
            // Пропускаем сезоны с недостаточным объёмом
            if (r.wins() + r.losses() < MIN_SEASON_GAMES) return;
            StreakTracker st = streaks.get(new MarketKey(key.market(), key.side(), key.line(),
                    key.teamRef()));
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
            s.setPriced(r.priced());
            // Серия и худшая серия — общие для рынка, а не срез сезона: строки разных
            // сезонов одного рынка несут одинаковые current/max/avg. Это не дублирование,
            // а свойство величины: «где метод сейчас» одно для всего рынка.
            s.setMaxStreak(st == null ? 0 : st.max());
            s.setCurrentStreak(st == null ? 0 : st.current());
            s.setAvgStreak(st == null ? BigDecimal.ZERO : st.avg());
            s.setCurrentDrawdown(r.currentDrawdown());
            s.setMaxDrawdown(r.maxDrawdown());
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
