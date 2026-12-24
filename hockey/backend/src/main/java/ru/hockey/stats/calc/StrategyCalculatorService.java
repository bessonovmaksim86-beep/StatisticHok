package ru.hockey.stats.calc;

import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.repo.GamePeriodRepository;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.OddsLineRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Расчёт стратегий на сериях (Март, Заслон, Качели, Трендовая) по истории лиги.
 *
 * <p>Логика ставок перенесена из JavaFX-версии один в один, включая порядок «сначала
 * разыграть активную ставку, потом пересчитать серию» — иначе сигнал использовал бы
 * результат того же матча, на который ставим.
 *
 * <p>Рынок — фора +1.5: ровно как в исходном {@code StaticsBase}, где ставка игралась на
 * {@code f115}/{@code f215}. Проигрыш в овертайме такую фору не ломает (разница = −1),
 * поэтому и серия, и расчёт ставки берутся по итоговому счёту — как {@code rezultat()}
 * и {@code raznica()} в исходном коде.
 */
@org.springframework.stereotype.Service
public class StrategyCalculatorService {

    /**
     * Итог одной стратегии в одном режиме за один сезон.
     *
     * @param side сторона ставки: HOME/AWAY либо пустая строка, если итог по обеим сторонам
     */
    public record StrategyStat(String strategy, String mode, String season, String side,
                               int bets, int wins, int losses,
                               double turnover, double profit, double roi,
                               double profitPerBet, double maxStake, int maxStep,
                               double drawdown, double neededBank,
                               /** Сколько ставок подряд проигрывалось — та же просадка, что в статистике рынков. */
                               int maxStreak,
                               /** Текущая серия непопаданий: сколько ставок подряд не зашло до победы. */
                               int currentStreak,
                               /** Просадка на конец истории (peak − итоговый счёт), в единицах ставки. */
                               double currentDrawdown,
                               /**
                                * Средняя длина завершённых полос непопаданий — та же величина,
                                * что и «ср. просадка» в статистике рынков. Без неё колонка в
                                * подборе у стратегий показывала бы ноль, что читается как
                                * «просадок не было».
                                */
                               BigDecimal avgStreak,
                               /** Сумма длин завершённых полос непопаданий и их число. */
                               int streakSum,
                               int streakRuns,
                               /**
                                * Дата последней сыгранной ставки. По ней, а не по названию сезона,
                                * выбирается «текущая» серия при склейке: у команд лиги последние
                                * матчи сезона бывают в разные дни, и сезон как ярлык тут не годится.
                                */
                               LocalDate lastDate) {

        public double hitRate() {
            return bets == 0 ? 0 : wins * 100.0 / bets;
        }
    }

    /** Сигнал стратегии на конкретный матч. */
    public record MatchSignal(String strategy, String team, boolean onTeam, String reason,
                              String market, String side, BigDecimal line, String teamRef) {
    }

    /** Проходимость ставки при совпадении N источников (методов или стратегий). */
    public record Agreement(int bets, int wins, double hitRate, double roi) {
    }

    /** Фора +1.5 со стороны хозяев и −1.5 со стороны гостей: линия всегда от лица хозяев. */
    private static final BigDecimal HANDICAP_HOME_LINE = new BigDecimal("1.50");
    private static final BigDecimal HANDICAP_AWAY_LINE = new BigDecimal("-1.50");

    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;
    private final GamePeriodRepository periodRepo;

    public StrategyCalculatorService(GameRepository gameRepo, OddsLineRepository oddsRepo,
                                     GamePeriodRepository periodRepo) {
        this.gameRepo = gameRepo;
        this.oddsRepo = oddsRepo;
        this.periodRepo = periodRepo;
    }

    // ===================== история =====================

    /**
     * Прогоняет четыре стратегии по истории лиги.
     *
     * @param seasons сколько последних сезонов вернуть (0 — все, что есть)
     */
    public List<StrategyStat> simulate(String league, int seasons) {
        List<StrategyStat> out = new ArrayList<>();
        eachRun(league, seasons, (season, strategy, mode, runs) -> {
            if (runs.all().bets > 0) {
                out.add(runs.all().toStat(strategy, mode, season));
            }
        });
        return out;
    }

    /**
     * То же, что {@link #simulate}, но с разрезом по стороне ставки (фору берут хозяева
     * или гости). Нужен сравнению методов: там пользователь выбирает конкретную сторону
     * рынка, и общий ROI стратегии для этой стороны не показателен.
     */
    public List<StrategyStat> simulateSides(String league, int seasons) {
        List<StrategyStat> out = new ArrayList<>();
        eachRun(league, seasons, (season, strategy, mode, runs) -> {
            for (String side : new String[]{MarketParams.HOME, MarketParams.AWAY}) {
                Acc a = MarketParams.HOME.equals(side) ? runs.home() : runs.away();
                if (a.bets > 0) {
                    out.add(a.toStat(strategy, mode, season, side));
                }
            }
        });
        return out;
    }

    /** Прогон всех стратегий по всем командам и сезонам; результат отдаётся в {@code sink}. */
    private void eachRun(String league, int seasons, RunSink sink) {
        LeagueHistory h = history(league);
        if (h.games().size() < 20) {
            return;
        }

        // Сезон → матчи каждой команды в хронологическом порядке.
        Map<String, Map<Long, List<MatchRow>>> bySeason = new TreeMap<>(Comparator.reverseOrder());
        for (MatchRow m : h.games()) {
            bySeason.computeIfAbsent(m.season(), k -> new HashMap<>())
                    .computeIfAbsent(m.homeId(), k -> new ArrayList<>()).add(m);
            bySeason.computeIfAbsent(m.season(), k -> new HashMap<>())
                    .computeIfAbsent(m.awayId(), k -> new ArrayList<>()).add(m);
        }

        List<String> wanted = new ArrayList<>(bySeason.keySet());
        if (seasons > 0 && wanted.size() > seasons) {
            wanted = wanted.subList(0, seasons);
        }

        for (String season : wanted) {
            Map<Long, List<MatchRow>> teams = bySeason.get(season);
            for (Map.Entry<Long, List<MatchRow>> e : teams.entrySet()) {
                List<MatchRow> ms = e.getValue();
                ms.sort(Comparator.comparing(MatchRow::date).thenComparingLong(MatchRow::gameId));
                for (String strategy : StrategyCalculator.STRATEGIES) {
                    for (boolean martingale : new boolean[]{false, true}) {
                        sink.accept(season, strategy, martingale ? "мартингейл" : "флэт",
                                run(ms, e.getKey(), strategy, martingale));
                    }
                }
            }
        }
    }

    /** Приёмник результата одного прогона (сезон × стратегия × режим). */
    private interface RunSink {
        void accept(String season, String strategy, String mode, Runs runs);
    }

    /** Итог прогона: общий и по стороне ставки. */
    private record Runs(Acc all, Acc home, Acc away) {
    }

    /** Итог по всем лигам-сезонам сразу: одна строка на стратегию и режим. */
    public List<StrategyStat> simulateMerged(String league, int seasons) {
        Map<String, Acc> merged = new LinkedHashMap<>();
        for (StrategyStat s : simulate(league, seasons)) {
            String key = s.strategy() + "|" + s.mode();
            Acc a = merged.computeIfAbsent(key, k -> new Acc());
            a.merge(s);
        }
        List<StrategyStat> out = new ArrayList<>();
        merged.forEach((key, a) -> {
            String[] parts = key.split("\\|");
            out.add(a.toStat(parts[0], parts[1], "итого"));
        });
        return out;
    }

    /**
     * Одна стратегия на истории одной команды.
     *
     * <p>Порядок внутри матча строго такой: (1) разыграть ставку, поставленную по сигналу
     * из прошлых матчей; (2) пересчитать серию; (3) при необходимости выдать новый сигнал.
     * Пока ставка активна, новых сигналов не появляется — как в исходной реализации.
     */
    private Runs run(List<MatchRow> ms, long teamId, String strategy, boolean martingale) {
        Acc all = new Acc();
        Acc home = new Acc();
        Acc away = new Acc();
        List<String> results = new ArrayList<>();
        Pending pending = null;

        for (MatchRow m : ms) {
            if (pending != null) {
                // Площадка матча на момент сигнала неизвестна, поэтому сторону форы
                // определяем здесь: ставим на команду серии (onTeam) или на её соперника.
                boolean betHome = pending.signal().onTeam() == m.isHome(teamId);
                String side = betHome ? MarketParams.HOME : MarketParams.AWAY;
                BigDecimal line = betHome ? HANDICAP_HOME_LINE : HANDICAP_AWAY_LINE;
                BigDecimal coef = m.odds().coef(MarketParams.HANDICAP, side, line, null);
                if (coef != null && coef.doubleValue() > 1) {
                    double stake = martingale ? pending.stake() : StrategyCalculator.BASE_STAKE;
                    BetEvaluator.Outcome outcome = BetEvaluator.settle(MarketParams.HANDICAP, side,
                            line, 0, m.totalDiff());
                    if (outcome != BetEvaluator.Outcome.PUSH) {
                        boolean win = outcome == BetEvaluator.Outcome.WIN;
                        double pnl = win ? stake * (coef.doubleValue() - 1) : -stake;
                        all.add(m.date(), stake, pnl, win, pending.step());
                        (betHome ? home : away).add(m.date(), stake, pnl, win, pending.step());
                        if (win) {
                            pending = null;
                        } else if (martingale) {
                            pending = pending.lost(coef.doubleValue(), stake);
                        } else {
                            pending = null;
                        }
                    }
                }
            }

            results.add(m.resultFor(teamId));
            if (pending == null) {
                pending = StrategyCalculator.signal(strategy, results)
                        .map(s -> new Pending(s, 1, StrategyCalculator.BASE_STAKE, 0))
                        .orElse(null);
            }
        }
        return new Runs(all, home, away);
    }

    /** Активная ставка стратегии: на какую команду сигнал, шаг, ставка и сумма проигрышей. */
    private record Pending(StrategyCalculator.Signal signal, int step,
                           double stake, double lost) {

        /** После проигрыша: новая ставка по мартингейлу и увеличенный шаг. */
        Pending lost(double coef, double staked) {
            double newLost = lost + staked;
            double next = StrategyCalculator.nextStake(newLost, coef);
            return new Pending(signal, step + 1,
                    Double.isNaN(next) ? StrategyCalculator.BASE_STAKE : next, newLost);
        }
    }

    // ===================== сигналы на будущие матчи =====================

    /**
     * Сигналы стратегий на матч по истории, завершившейся до его даты.
     *
     * @param calc       форма команд и исходы по состоянию «до матча»
     * @param game       матч, на который ищем сигнал (его счёт не используется)
     * @param strategies какие стратегии опросить; пусто — все четыре
     */
    public List<MatchSignal> signalsFor(TeamFormCalculator calc, SimpleGame game,
                                        List<String> strategies) {
        List<String> wanted = (strategies == null || strategies.isEmpty())
                ? StrategyCalculator.STRATEGIES : strategies;
        List<MatchSignal> out = new ArrayList<>();
        for (long teamId : new long[]{game.homeId(), game.awayId()}) {
            List<String> results = calc.results(teamId, game.date(), StrategyCalculator.TREND_WINDOW);
            for (String strategy : wanted) {
                Optional<StrategyCalculator.Signal> s = StrategyCalculator.signal(strategy, results);
                if (s.isEmpty()) {
                    continue;
                }
                // Ставим на команду (s.onTeam) или на её соперника; фора +1.5 с выбранной стороны.
                boolean betHome = s.get().onTeam() == (teamId == game.homeId());
                out.add(new MatchSignal(strategy,
                        s.get().onTeam() ? teamName(game, teamId) : opponentName(game, teamId),
                        s.get().onTeam(), s.get().reason(),
                        MarketParams.HANDICAP,
                        betHome ? MarketParams.HOME : MarketParams.AWAY,
                        betHome ? HANDICAP_HOME_LINE : HANDICAP_AWAY_LINE,
                        null));
            }
        }
        return out;
    }

    private String teamName(SimpleGame game, long teamId) {
        return teamId == game.homeId() ? game.homeName() : game.awayName();
    }

    private String opponentName(SimpleGame game, long teamId) {
        return teamId == game.homeId() ? game.awayName() : game.homeName();
    }

    /** Сигналы стратегий на один будущий матч. */
    public record GameSignals(long gameId, LocalDate date, String home, String away,
                              List<MatchSignal> signals) {
    }

    /**
     * Сигналы стратегий на ближайшие матчи лиги — для отдельной вкладки интерфейса.
     *
     * <p>Форма команд берётся из кэшированной истории, поэтому запрос не трогает БД
     * кроме выбора самих будущих матчей.
     */
    public List<GameSignals> upcomingSignals(String league, LocalDate from, LocalDate to, int limit) {
        LeagueHistory h = history(league);
        if (h.games().size() < 20) {
            return List.of();
        }
        TeamFormCalculator calc = form(league);
        List<GameSignals> out = new ArrayList<>();
        for (Game g : gameRepo.findUpcoming(league, from)) {
            if (to != null && g.getPlayDate().isAfter(to)) {
                continue;
            }
            SimpleGame probe = new SimpleGame(g.getPlayDate(), g.getId(),
                    g.getHomeTeam().getId(), g.getAwayTeam().getId(),
                    g.getHomeTeam().getName(), g.getAwayTeam().getName(), 0, 0);
            List<MatchSignal> signals = signalsFor(calc, probe, StrategyCalculator.STRATEGIES);
            if (signals.isEmpty()) {
                continue;
            }
            out.add(new GameSignals(g.getId(), g.getPlayDate(),
                    g.getHomeTeam().getName(), g.getAwayTeam().getName(), signals));
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    // ===================== совпадение методов =====================

    /**
     * Насколько надёжнее ставка, когда в неё попадают сразу несколько источников.
     *
     * <p>Прогоняем историю: для каждого сыгранного матча собираем множество ставок, которые в
     * него сделали выбранные методы и стратегии, и результат каждой. Затем группируем по числу
     * источников, указавших на одну и ту же ставку: «при 3 совпадениях проходимость X%».
     * Это честнее, чем перемножать вероятности независимых методов — методы скоррелированы.
     *
     * <p>Учитываются только переданные источники: в интерфейсе число совпадений в строке
     * считается по выбранным пользователем методам, и опираться нужно на ту же выборку.
     *
     * @param sources названия семи методов и/или четырёх стратегий
     * @param seasons сколько последних сезонов взять (0 — все)
     * @return число совпадений → статистика; ключ 1 означает «сработал ровно один источник»
     */
    public Map<Integer, Agreement> agreement(String league, Collection<String> sources,
                                             int seasons, int minGames) {
        LeagueHistory h = history(league);
        if (h.games().size() < minGames || sources == null || sources.isEmpty()) {
            return Map.of();
        }
        TeamFormCalculator calc = form(league);
        double leagueAvg = leagueAverage(league);

        Set<String> wantedSeasons = recentSeasons(h, seasons);
        // Источники — семь методов, их страховочные варианты (Метод1_1, Метод1_2, …)
        // и обратный расчёт (ОМетод1, …).
        List<String> methods = sources.stream().filter(Methods.all()::contains).toList();
        List<String> strategies = sources.stream().filter(StrategyCalculator.STRATEGIES::contains).toList();

        Map<Integer, int[]> buckets = new TreeMap<>();   // совпадений → {проходов, ставок}
        Map<Integer, double[]> profit = new TreeMap<>(); // совпадений → {прибыль, оборот}

        for (MatchRow m : h.games()) {
            if (!wantedSeasons.isEmpty() && !wantedSeasons.contains(m.season())) {
                continue;
            }
            SimpleGame probe = new SimpleGame(m.date(), m.gameId(), m.homeId(), m.awayId(),
                    m.homeName(), m.awayName(), 0, 0, m.homeReg(), m.awayReg(), m.season());
            Map<String, Integer> hits = new LinkedHashMap<>();

            for (String strategy : strategies) {
                for (MatchSignal s : signalsFor(calc, probe, List.of(strategy))) {
                    hits.merge(key(s.market(), s.side(), s.line(), s.teamRef()), 1, Integer::sum);
                }
            }
            for (String method : methods) {
                TotalPredictor.Prediction p = TotalPredictor.predict(Methods.base(method), calc, probe, leagueAvg);
                if (p.isEmpty()) {
                    continue;
                }
                for (ScorePicks.Pick pick : Methods.picksFor(method,
                        ScorePicks.goals(p.homeTotal()), ScorePicks.goals(p.awayTotal()))) {
                    hits.merge(key(pick.market(), pick.side(), pick.line(), pick.teamRef()), 1, Integer::sum);
                }
            }

            for (Map.Entry<String, Integer> e : hits.entrySet()) {
                String[] parts = e.getKey().split("\\|", -1);
                BigDecimal line = new BigDecimal(parts[2]);
                String teamRef = parts[3].isEmpty() ? null : parts[3];
                BetEvaluator.Outcome outcome = BetEvaluator.settle(parts[0], parts[1], line, 0,
                        actualFor(parts[0], parts[1], m, teamRef));
                if (outcome == BetEvaluator.Outcome.PUSH) {
                    continue;
                }
                BigDecimal coef = m.odds().coef(parts[0], parts[1], line, teamRef);
                if (coef == null || coef.doubleValue() <= 1) {
                    continue;
                }
                boolean win = outcome == BetEvaluator.Outcome.WIN;
                int[] cell = buckets.computeIfAbsent(e.getValue(), k -> new int[2]);
                cell[1]++;
                if (win) {
                    cell[0]++;
                }
                double[] p = profit.computeIfAbsent(e.getValue(), k -> new double[2]);
                p[0] += win ? coef.doubleValue() - 1 : -1;
                p[1] += 1;
            }
        }

        Map<Integer, Agreement> out = new LinkedHashMap<>();
        buckets.forEach((k, cell) -> {
            double[] p = profit.getOrDefault(k, new double[2]);
            out.put(k, new Agreement(cell[1], cell[0],
                    cell[1] == 0 ? 0 : Math.round(cell[0] * 10000.0 / cell[1]) / 100.0,
                    p[1] == 0 ? 0 : Math.round(p[0] * 10000 / p[1]) / 10000.0));
        });
        return out;
    }

    /** Последние {@code seasons} сезонов лиги; {@code 0} — пустое множество, то есть «все». */
    private Set<String> recentSeasons(LeagueHistory h, int seasons) {
        if (seasons <= 0) {
            return Set.of();
        }
        List<String> all = h.games().stream().map(MatchRow::season)
                .filter(s -> s != null && !s.isEmpty())
                .distinct().sorted(Comparator.reverseOrder()).toList();
        return new java.util.HashSet<>(all.size() > seasons ? all.subList(0, seasons) : all);
    }

    /** Фактическое значение показателя рынка по матчу — то, с чем сравнивается линия. */
    private double actualFor(String market, String side, MatchRow m, String teamRef) {
        return switch (market) {
            case MarketParams.TEAM_TOTAL -> MarketParams.HOME.equals(teamRef) ? m.homeGoals() : m.awayGoals();
            case MarketParams.TOTAL -> m.homeGoals() + m.awayGoals();
            case MarketParams.HANDICAP -> m.totalDiff();
            case MarketParams.BOTH_SCORE -> m.homeGoals() >= 1 && m.awayGoals() >= 1 ? 1 : 0;
            // Для MATCH_RESULT settle() читает «прошла ставка или нет», поэтому исход
            // сравниваем со стороной прямо здесь (как в ScorePicks.settle).
            case MarketParams.MATCH_RESULT -> {
                int h = m.homeReg();
                int a = m.awayReg();
                boolean hit = switch (side) {
                    case MarketParams.HOME_WIN -> h > a;
                    case MarketParams.AWAY_WIN -> h < a;
                    default -> h == a;
                };
                yield hit ? 1 : 0;
            }
            default -> 0;
        };
    }

    private String key(String market, String side, BigDecimal line, String teamRef) {
        return market + "|" + side + "|" + line.stripTrailingZeros().toPlainString()
                + "|" + (teamRef == null ? "" : teamRef);
    }

    // ===================== данные =====================

    /** Матч истории в компактном виде, с котировками на этот матч. */
    public record MatchRow(LocalDate date, long gameId, long homeId, long awayId,
                           String homeName, String awayName,
                           int homeGoals, int awayGoals, int homeReg, int awayReg,
                           String season, OddsSnapshot odds) {

        /** Разница шайб по итоговому счёту — на ней играется фора и считаются серии. */
        public int totalDiff() {
            return homeGoals - awayGoals;
        }

        /** Команда играла в этом матче дома? */
        public boolean isHome(long teamId) {
            return homeId == teamId;
        }

        /**
         * Исход команды: W/L/D. Считается по итоговому счёту, как {@code rezultat()}
         * в исходном {@code StaticsBase}: поражение в овертайме — это поражение,
         * а не ничья, иначе серия побед рвалась бы от каждого овертайма.
         */
        public String resultFor(long teamId) {
            boolean atHome = isHome(teamId);
            int scored = atHome ? homeGoals : awayGoals;
            int conceded = atHome ? awayGoals : homeGoals;
            return scored > conceded ? "W" : scored < conceded ? "L" : "D";
        }
    }

    /** Котировки одного матча, доступные по (рынок, сторона, линия, команда). */
    public record OddsSnapshot(List<OddsLine> lines) {

        public BigDecimal coef(String market, String side, BigDecimal line, String teamRef) {
            BigDecimal best = null;
            for (OddsLine o : lines) {
                if (!o.getMarket().equals(market) || !o.getSide().equals(side)
                        || o.getLine().compareTo(line) != 0
                        || !java.util.Objects.equals(o.getTeamRef(), teamRef)) {
                    continue;
                }
                BigDecimal c = o.getCoef();
                if (c == null || c.doubleValue() <= 1) {
                    continue;
                }
                // Как в Pricing: из нескольких котировок одной линии берём наименьшую.
                if (best == null || c.compareTo(best) < 0) {
                    best = c;
                }
            }
            return best;
        }
    }

    /** История лиги: сыгранные матчи с периодами и котировками. */
    public record LeagueHistory(List<MatchRow> games) {
    }

    /**
     * Кэш истории лиги: подбор и стратегии вызываются часто, а выборка за сезон
     * от запроса к запросу не меняется.
     *
     * <p>Живёт он ограниченное время: линия Marathon и результаты матчей догружаются
     * фоном, без явного сброса. Десять минут — компромисс между «не перечитывать
     * тысячи строк на каждый клик» и «показать свежие матчи без перезапуска сервера».
     */
    private final Map<String, LeagueHistory> cache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Long> cachedAt = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long CACHE_TTL_MS = 10 * 60 * 1000L;

    public LeagueHistory history(String league) {
        Long at = cachedAt.get(league);
        LeagueHistory cached = cache.get(league);
        if (cached != null && at != null && System.currentTimeMillis() - at < CACHE_TTL_MS) {
            return cached;
        }
        List<Game> games = gameRepo.findFinalByLeague(league);
        Map<Long, int[]> regulation = new HashMap<>();
        for (GamePeriodRepository.RegulationScore row : periodRepo.findRegulationScores(league)) {
            if (row.getGameId() == null) {
                continue;
            }
            regulation.put(row.getGameId(), new int[]{
                    row.getHomeReg() == null ? 0 : row.getHomeReg().intValue(),
                    row.getAwayReg() == null ? 0 : row.getAwayReg().intValue()});
        }
        List<Long> ids = games.stream().map(Game::getId).toList();
        Map<Long, List<OddsLine>> odds = ids.isEmpty() ? Map.of()
                : oddsRepo.findByGameIdIn(ids).stream()
                .collect(Collectors.groupingBy(o -> o.getGame().getId()));

        List<MatchRow> rows = new ArrayList<>(games.size());
        for (Game g : games) {
            int[] reg = regulation.get(g.getId());
            rows.add(new MatchRow(g.getPlayDate(), g.getId(),
                    g.getHomeTeam().getId(), g.getAwayTeam().getId(),
                    g.getHomeTeam().getName(), g.getAwayTeam().getName(),
                    g.totalHome(), g.totalAway(),
                    reg != null ? reg[0] : g.totalHome(),
                    reg != null ? reg[1] : g.totalAway(),
                    g.getSeason(),
                    new OddsSnapshot(odds.getOrDefault(g.getId(), List.of()))));
        }
        LeagueHistory h = new LeagueHistory(rows);
        cache.put(league, h);
        cachedAt.put(league, System.currentTimeMillis());
        // Калькулятор формы построен на этой истории — после её обновления он тоже негоден.
        forms.remove(league);
        return h;
    }

    /** Матчи истории в виде, пригодном для {@link TeamFormCalculator}. */
    private List<SimpleGame> simple(LeagueHistory h) {
        return h.games().stream()
                .map(m -> new SimpleGame(m.date(), m.gameId(), m.homeId(), m.awayId(),
                        m.homeName(), m.awayName(), m.homeGoals(), m.awayGoals(),
                        m.homeReg(), m.awayReg(), m.season()))
                .toList();
    }

    /** Кэш калькуляторов формы: пересобирать его на каждый запрос подборa — секунды впустую. */
    private final Map<String, TeamFormCalculator> forms = new java.util.concurrent.ConcurrentHashMap<>();

    /** Калькулятор формы команд лиги по всей истории (кэшируется вместе с историей). */
    public TeamFormCalculator form(String league) {
        return forms.computeIfAbsent(league, l -> new TeamFormCalculator(simple(history(l))));
    }

    /** Средняя результативность лиги — знаменатель для «штрафа» за силу соперника. */
    public double leagueAverage(String league) {
        return form(league).leagueAverageGoals(LocalDate.MAX);
    }

    /** Сброс кэша после загрузки новых матчей или котировок. */
    public void invalidate() {
        cache.clear();
        cachedAt.clear();
        forms.clear();
    }

    // ===================== накопитель =====================

    /** Накопитель ставок одной стратегии: прибыль, просадка, максимальная ставка. */
    static final class Acc {
        int bets, wins, losses, maxStep;
        int streak, maxStreak;
        /** Сумма длин завершённых полос непопаданий и их число — для средней просадки. */
        int streakSum, streakRuns;
        /** Дата последней сыгранной ставки: по ней, а не по ярлыку сезона, выбирается текущая серия. */
        LocalDate lastDate;
        double turnover, profit, peak, drawdown, maxStake, bankNeed;

        void add(LocalDate date, double stake, double pnl, boolean win, int step) {
            bets++;
            turnover += stake;
            profit += pnl;
            if (win) {
                wins++;
                // Завершили полосу поражений — её длина идёт в среднее.
                if (streak > 0) {
                    streakSum += streak;
                    streakRuns++;
                }
                streak = 0;
            } else {
                losses++;
                maxStreak = Math.max(maxStreak, ++streak);
            }
            lastDate = lastDate == null || date.isAfter(lastDate) ? date : lastDate;
            maxStep = Math.max(maxStep, step);
            maxStake = Math.max(maxStake, stake);
            // Нужный банк: максимум, которого достигала бы «дыра» в счёте.
            bankNeed = Math.max(bankNeed, -Math.min(0, profit) + stake);
            peak = Math.max(peak, profit);
            drawdown = Math.min(drawdown, profit - peak);
        }

        /** Склейка итогов нескольких сезонов: просадка считается по сквозному счёту. */
        void merge(StrategyStat s) {
            // Текущая серия — из той строки, чья последняя ставка сыграна позже всех:
            // серия, закончившаяся в закрытом сезоне, к тому, где стратегия находится
            // сейчас, отношения не имеет. Сезон как ярлык тут не годится — у разных
            // команд он закрывается в разные дни.
            LocalDate d = s.lastDate();
            if (d != null && (lastDate == null || d.isAfter(lastDate))) {
                lastDate = d;
                streak = s.currentStreak();
            }
            // Средняя полоса — величина накопительная: в склейку идут обе половины.
            streakSum += s.streakSum();
            streakRuns += s.streakRuns();
            double before = profit;
            bets += s.bets();
            wins += s.wins();
            losses += s.losses();
            turnover += s.turnover();
            profit = before + s.profit();
            maxStep = Math.max(maxStep, s.maxStep());
            maxStake = Math.max(maxStake, s.maxStake());
            maxStreak = Math.max(maxStreak, s.maxStreak());
            bankNeed = Math.max(bankNeed, s.neededBank());
            peak = Math.max(peak, before + Math.max(0, s.profit()));
            drawdown = Math.min(drawdown, before + s.drawdown());
        }

        StrategyStat toStat(String strategy, String mode, String season) {
            return toStat(strategy, mode, season, "");
        }

        StrategyStat toStat(String strategy, String mode, String season, String side) {
            BigDecimal roi = turnover == 0 ? BigDecimal.ZERO
                    : BigDecimal.valueOf(profit).divide(BigDecimal.valueOf(turnover), 6, RoundingMode.HALF_UP);
            BigDecimal avg = streakRuns == 0 ? BigDecimal.ZERO
                    : BigDecimal.valueOf((double) streakSum / streakRuns).setScale(2, RoundingMode.HALF_UP);
            return new StrategyStat(strategy, mode, season, side, bets, wins, losses,
                    Math.round(turnover * 100) / 100.0, Math.round(profit * 100) / 100.0,
                    roi.doubleValue() * 100,
                    bets == 0 ? 0 : Math.round(profit * 1000 / bets) / 1000.0,
                    Math.round(maxStake * 10) / 10.0, maxStep,
                    Math.round(drawdown * 100) / 100.0, Math.round(maxStake * 2), maxStreak,
                    streak, Math.round(Math.max(0, peak - profit) * 100) / 100.0,
                    avg, streakSum, streakRuns, lastDate);
        }
    }

    /** Строки для таблицы сравнения: стратегии плюс подписанные методы, отсортированные по ROI. */
    public List<StrategyStat> ranked(String league, int seasons) {
        List<StrategyStat> all = new ArrayList<>(simulateMerged(league, seasons));
        all.sort(Comparator.comparingDouble(StrategyStat::roi).reversed());
        return all;
    }

    /** Строки для сравнения с методами: стратегии по стороне ставки, сведённые по сезонам. */
    public List<StrategyStat> rankedSides(String league, int seasons) {
        Map<String, Acc> merged = new LinkedHashMap<>();
        for (StrategyStat s : simulateSides(league, seasons)) {
            merged.computeIfAbsent(s.strategy() + "|" + s.mode() + "|" + s.side(), k -> new Acc()).merge(s);
        }
        List<StrategyStat> out = new ArrayList<>();
        merged.forEach((key, a) -> {
            String[] parts = key.split("\\|");
            out.add(a.toStat(parts[0], parts[1], "итого", parts[2]));
        });
        return out;
    }

    /** Список строк для человекочитаемого отчёта. */
    public String report(String league, List<StrategyStat> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("Лига ").append(league).append('\n');
        sb.append(String.format("%-11s %-11s %5s %4s %4s %6s %9s %9s %8s %8s %5s %8s%n",
                "СТРАТЕГИЯ", "РЕЖИМ", "став.", "В", "П", "%В", "оборот", "прибыль", "ROI",
                "макс.ст", "шаг", "просадка"));
        rows.forEach(r -> sb.append(String.format(
                "%-11s %-11s %5d %4d %4d %5.0f%% %9.1f %+9.1f %+7.1f%% %8.1f %5d %+8.1f%n",
                r.strategy(), r.mode(), r.bets(), r.wins(), r.losses(), r.hitRate(),
                r.turnover(), r.profit(), r.roi(), r.maxStake(), r.maxStep(), r.drawdown())));
        return sb.toString();
    }

    /** Набор рынков, на которые указали стратегии — используется подбором ставок. */
    public Set<String> marketsOf(List<MatchSignal> signals) {
        Set<String> out = new LinkedHashSet<>();
        signals.forEach(s -> out.add(key(s.market(), s.side(), s.line(), s.teamRef())));
        return out;
    }
}
