package ru.hockey.stats.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.calc.MarketLabels;
import ru.hockey.stats.calc.MarketParams;
import ru.hockey.stats.calc.Pricing;
import ru.hockey.stats.calc.ScorePicks;
import ru.hockey.stats.calc.SimpleGame;
import ru.hockey.stats.calc.StrategyCalculator;
import ru.hockey.stats.calc.StrategyCalculatorService;
import ru.hockey.stats.calc.TeamFormCalculator;
import ru.hockey.stats.calc.TotalPredictor;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.MarketStat;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.repo.GamePeriodRepository;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.MarketStatRepository;
import ru.hockey.stats.repo.OddsLineRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Подбор ставок под диапазон коэффициентов.
 *
 * Идём тем же путём, что и расчёт истории: метод предсказывает счёт матча
 * (например 2:3), из счёта выводятся конкретные ставки, каждой ставке сопоставляется
 * коэффициент. В выдачу попадают только те ставки, чей коэффициент лежит в указанном
 * пользователем диапазоне, — так можно подобрать матчи под конкретную сумму выигрыша.
 *
 * <p>На выборке последних недель ставка показывается <b>одной строкой</b>: если в неё
 * попали несколько методов, это не пять одинаковых матчей, а одна ставка с пятью
 * совпадениями. Для такой строки считается число совпавших источников и проходимость
 * именно при этом числе совпадений — она берётся из истории
 * ({@link StrategyCalculatorService#agreement}), а не перемножением вероятностей.
 *
 * <p>Помимо семи методов прогноза счёта источниками могут быть четыре стратегии на
 * сериях (Март, Заслон, Качели, Трендовая): они дают ставку на форy +1.5.
 */
@Service
public class PickService {

    /** Голос одного метода/стратегии в пользу конкретной ставки. */
    public record MethodVote(String method, String reason, int predictedHome, int predictedAway,
                             double hitRate, BigDecimal roi, int samples, String season) {
    }

    /**
     * Подобранная ставка на конкретный матч — одна строка на одну ставку.
     *
     * <p>{@code oddsLine} — линия, по которой реально взят коэффициент, если она
     * отличается от нашей статистической {@code line}. Букмекер (Marathon) выставляет
     * целые линии (ТБ 2.0, фора +1.0), а наша статистика ведётся по половинным
     * (ТБ 2.5, фора +1.5): коэффициент тогда берётся по соседней целой линии, а
     * проходимость и ROI — по нашей. {@code null} означает «котировка взята по той же
     * линии, что и статистика».
     *
     * <p>{@code agree} — сколько источников указали на эту ставку. {@code hitRate} и
     * {@code roi} — средняя историческая статистика самих методов по этому рынку,
     * {@code agreeHit}/{@code agreeRoi} — проходимость и ROI ставок, в которые попало
     * ровно {@code agree} источников (пусто, если такой выборки в истории нет).
     */
    public record PickDto(Long gameId, LocalDate playDate, java.time.LocalDateTime kickoffAt,
                          String league, String home, String away,
                          String market, String side, BigDecimal line, String teamRef,
                          String label, BigDecimal coef, BigDecimal oddsLine,
                          List<MethodVote> methods, int agree,
                          double hitRate, BigDecimal roi, int samples, String season,
                          Double agreeHit, BigDecimal agreeRoi, Integer agreeSamples) {
    }

    private final GameRepository gameRepo;
    private final GamePeriodRepository periodRepo;
    private final OddsLineRepository oddsRepo;
    private final MarketStatRepository marketStatRepo;
    private final StrategyCalculatorService strategyService;

    /**
     * Показывать в подборе только ставки с реальной котировкой. По умолчанию выключено:
     * будущие матчи в бесплатном архиве line4bet не отдаются (раздел «+5 дней» платный),
     * иначе подбор ставок стал бы пустым. История ROI при этом считается по-настоящему
     * (см. feed.odds.require-real в RoiCalculator).
     */
    @org.springframework.beans.factory.annotation.Value("${feed.odds.require-real-picks:false}")
    private boolean requireRealOdds;

    public PickService(GameRepository gameRepo, GamePeriodRepository periodRepo,
                       OddsLineRepository oddsRepo, MarketStatRepository marketStatRepo,
                       StrategyCalculatorService strategyService) {
        this.gameRepo = gameRepo;
        this.periodRepo = periodRepo;
        this.oddsRepo = oddsRepo;
        this.marketStatRepo = marketStatRepo;
        this.strategyService = strategyService;
    }

    /** Все источники, которые можно предложить пользователю: семь методов + четыре стратегии. */
    public List<String> sources() {
        List<String> all = new ArrayList<>(TotalPredictor.METHODS);
        all.addAll(StrategyCalculator.STRATEGIES);
        return all;
    }

    /**
     * @param league   код лиги
     * @param from     начало диапазона дат (включительно)
     * @param to       конец диапазона дат (включительно)
     * @param minCoef  нижняя граница коэффициента
     * @param maxCoef  верхняя граница коэффициента
     * @param sources  методы и стратегии; пустой список — все одиннадцать
     * @param minRoiPct минимальный исторический ROI рынка в процентах (как в интерфейсе)
     * @param minHit   минимальная историческая проходимость рынка, %
     * @param seasons  сколько последних сезонов брать для вероятности совпадений
     * @param limit    максимум строк в выдаче
     */
    @Transactional(readOnly = true)
    public List<PickDto> pick(String league, LocalDate from, LocalDate to,
                              BigDecimal minCoef, BigDecimal maxCoef, List<String> sources,
                              BigDecimal minRoiPct, double minHit, int seasons, int limit) {

        // История лиги — из неё считается форма и проходимость рынков.
        List<Game> history = gameRepo.findFinalByLeague(league);
        if (history.size() < 20) {
            return List.of();
        }
        List<SimpleGame> simple = ru.hockey.stats.calc.RoiCalculator.toSimple(history, regulation(league));
        TeamFormCalculator formCalc = new TeamFormCalculator(simple);
        double leagueAvg = formCalc.leagueAverageGoals(LocalDate.MAX);

        // Матчи-кандидаты: запланированные матчи в диапазоне дат.
        List<Game> upcoming = gameRepo.findUpcoming(league, from).stream()
                .filter(g -> to == null || !g.getPlayDate().isAfter(to))
                .toList();
        if (upcoming.isEmpty()) {
            return List.of();
        }

        List<String> use = (sources == null || sources.isEmpty()) ? sources() : sources;
        List<String> useMethods = use.stream().filter(TotalPredictor.METHODS::contains).toList();
        List<String> useStrategies = use.stream().filter(StrategyCalculator.STRATEGIES::contains).toList();

        // Своя история у каждого метода. Берём несколько последних сезонов и складываем
        // их по одному рынку: у NHL начало 2026/2027 даёт 3 рынка на весь метод, и выбор
        // «последнего сезона» оставлял подбор без ROI и проходимости вовсе — фильтры
        // тогда отсеивали всё подряд, что выглядело как «фильтры не работают».
        Map<String, Map<String, Agg>> statsByMethod = new HashMap<>();
        Map<String, String> seasonByMethod = new HashMap<>();
        for (String method : useMethods) {
            List<String> available = marketStatRepo.findLatestSeasons(league, method);
            if (available.isEmpty()) {
                continue;
            }
            List<String> wanted = seasons > 0 && available.size() > seasons
                    ? available.subList(0, seasons) : available;
            Map<String, Agg> agg = new HashMap<>();
            for (MarketStat s : marketStatRepo.findLatestFor(league, method, "")) {
                if (!wanted.contains(s.getSeason())) {
                    continue;
                }
                agg.computeIfAbsent(statKey(s.getMarket(), s.getSide(), s.getLine(), s.getTeamRef()),
                        k -> new Agg()).add(s);
            }
            statsByMethod.put(method, agg);
            seasonByMethod.put(method, wanted.get(0)
                    + (wanted.size() > 1 ? " +" + (wanted.size() - 1) : ""));
        }
        // У стратегий нет строк в market_stat: их история — прогон по сериям той же лиги.
        Map<String, StrategyCalculatorService.StrategyStat> strategyStats = new HashMap<>();
        for (StrategyCalculatorService.StrategyStat s : strategyService.simulate(league, seasons)) {
            if ("флэт".equals(s.mode())) {
                strategyStats.put(s.strategy(), s);
            }
        }

        List<Long> ids = upcoming.stream().map(Game::getId).toList();
        Map<Long, List<OddsLine>> oddsByGame = oddsRepo.findByGameIdIn(ids).stream()
                .collect(Collectors.groupingBy(o -> o.getGame().getId()));

        // Ключ ставки → набранные голоса. Одна ставка = одна строка в выдаче.
        Map<String, Group> groups = new LinkedHashMap<>();
        for (Game game : upcoming) {
            SimpleGame probe = new SimpleGame(game.getPlayDate(), game.getId(),
                    game.getHomeTeam().getId(), game.getAwayTeam().getId(),
                    game.getHomeTeam().getName(), game.getAwayTeam().getName(), 0, 0);
            List<OddsLine> odds = oddsByGame.getOrDefault(game.getId(), List.of());

            for (String method : useMethods) {
                TotalPredictor.Prediction p = TotalPredictor.predict(method, formCalc, probe, leagueAvg);
                if (p.isEmpty()) {
                    continue;
                }
                int ph = ScorePicks.goals(p.homeTotal());
                int pa = ScorePicks.goals(p.awayTotal());
                String season = seasonByMethod.get(method);
                Map<String, Agg> stats = statsByMethod.get(method);

                for (ScorePicks.Pick pick : ScorePicks.forScore(ph, pa)) {
                    // Котировка: сначала наша линия, при её отсутствии — соседняя линия
                    // букмекера (у Marathon тоталы и форы бывают целыми). Проходимость и ROI
                    // при этом остаются по нашей .5-линии: их берём из архивной статистики.
                    Pricing.Quote quote = quote(odds, pick);
                    if (quote == null || quote.coef() == null || !inRange(quote.coef(), minCoef, maxCoef)) {
                        continue;
                    }
                    Agg stat = stats.get(statKey(pick.market(), pick.side(), pick.line(), pick.teamRef()));
                    MethodVote vote = new MethodVote(method, "прогноз счёта " + ph + ":" + pa, ph, pa,
                            stat == null ? 0 : Math.round(stat.hitRate() * 100) / 100.0,
                            stat == null ? BigDecimal.ZERO : stat.roi(),
                            stat == null ? 0 : stat.samples(), season);
                    groups.computeIfAbsent(game.getId() + "|" + statKey(pick.market(), pick.side(),
                                    pick.line(), pick.teamRef()), k -> new Group(game, pick, quote))
                            .votes.add(vote);
                }
            }

            for (StrategyCalculatorService.MatchSignal s
                    : strategyService.signalsFor(formCalc, probe, useStrategies)) {
                ScorePicks.Pick pick = new ScorePicks.Pick(s.market(), s.side(), s.line(), s.teamRef(), 0);
                Pricing.Quote quote = quote(odds, pick);
                if (quote == null || quote.coef() == null || !inRange(quote.coef(), minCoef, maxCoef)) {
                    continue;
                }
                StrategyCalculatorService.StrategyStat st = strategyStats.get(s.strategy());
                MethodVote vote = new MethodVote(s.strategy(), s.reason(), 0, 0,
                        st == null ? 0 : Math.round(st.hitRate() * 100) / 100.0,
                        st == null ? BigDecimal.ZERO : BigDecimal.valueOf(st.roi()).movePointLeft(2)
                                .setScale(4, RoundingMode.HALF_UP),
                        st == null ? 0 : st.bets(),
                        st == null ? "" : st.season());
                groups.computeIfAbsent(game.getId() + "|" + statKey(pick.market(), pick.side(),
                                pick.line(), pick.teamRef()), k -> new Group(game, pick, quote))
                        .votes.add(vote);
            }
        }
        if (groups.isEmpty()) {
            return List.of();
        }

        // Проходимость при N совпадениях — по истории тех же источников.
        Map<Integer, StrategyCalculatorService.Agreement> agreement =
                strategyService.agreement(league, use, seasons, 50);

        List<PickDto> result = new ArrayList<>(groups.size());
        for (Group g : groups.values()) {
            PickDto dto = toDto(league, g, agreement, minRoiPct, minHit);
            if (dto != null) {
                result.add(dto);
            }
        }

        // Порядок — по времени начала матча: подбор читают как расписание, и строки
        // должны идти в том же порядке, в каком матчи начнутся. Внутри одного матча
        // выше ставим ставку с большим числом совпадений и лучшим ROI.
        result.sort(byKickoff());
        return result.size() > limit ? new ArrayList<>(result.subList(0, limit)) : result;
    }

    /**
     * Порядок выдачи подбора: по времени начала матча (без времени — в конце),
     * внутри матча — больше совпадений, затем лучший ROI и проходимость.
     *
     * <p>Вынесен в статический метод, чтобы склейка «всех чемпионатов» в контроллере
     * сортировала общий список ровно так же, как отдельная лига.
     */
    public static Comparator<PickDto> byKickoff() {
        return Comparator
                .comparing(PickDto::kickoffAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PickDto::playDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Comparator.comparingInt(PickDto::agree).reversed())
                .thenComparing(Comparator.comparing(PickDto::roi).reversed())
                .thenComparing(Comparator.comparingDouble(PickDto::hitRate).reversed());
    }

    /** Сборка строки выдачи; {@code null}, если ставка не проходит фильтры качества. */
    private PickDto toDto(String league, Group g,
                          Map<Integer, StrategyCalculatorService.Agreement> agreement,
                          BigDecimal minRoiPct, double minHit) {
        // Средние по выборке: метод с 500 матчами важнее метода с 12, поэтому вес — выборка.
        int weight = 0;
        double hitSum = 0;
        double roiSum = 0;
        int bestSamples = 0;
        String season = "";
        for (MethodVote v : g.votes) {
            if (v.samples() <= 0) {
                continue;
            }
            weight += v.samples();
            hitSum += v.hitRate() * v.samples();
            roiSum += v.roi().doubleValue() * v.samples();
            if (v.samples() > bestSamples) {
                bestSamples = v.samples();
                season = v.season();
            }
        }
        double hit = weight == 0 ? 0 : Math.round(hitSum / weight * 100) / 100.0;
        BigDecimal roi = weight == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(roiSum / weight).setScale(4, RoundingMode.HALF_UP);

        // Проходимость при N совпадениях — только справочная подпись под числом совпадений.
        StrategyCalculatorService.Agreement a = agreement.get(g.votes.size());

        // В таблице и в фильтре должны быть одни и те же числа: средние по источникам,
        // которые дали эту ставку (колонка «Кто дал ставку»). Иначе фильтр отсекал по одной
        // статистике, а пользователь видел другую, и строки «не убирались».
        // Строку без единой исторической ставки не показываем вовсе: оценивать нечего.
        if (weight == 0) {
            return null;
        }
        if (roi.doubleValue() * 100 < minRoiPct.doubleValue() || hit < minHit) {
            return null;
        }
        return new PickDto(g.game.getId(), g.game.getPlayDate(), g.game.getKickoffAt(),
                league, g.game.getHomeTeam().getName(), g.game.getAwayTeam().getName(),
                g.pick.market(), g.pick.side(), g.pick.line(), g.pick.teamRef(),
                MarketLabels.label(g.pick.market(), g.pick.side(), g.pick.line(), g.pick.teamRef()),
                g.quote.coef(), g.quote.line().compareTo(g.pick.line()) == 0 ? null : g.quote.line(),
                List.copyOf(g.votes), g.votes.size(), hit, roi, bestSamples, season,
                a == null ? null : a.hitRate(),
                a == null ? null : BigDecimal.valueOf(a.roi()).setScale(4, RoundingMode.HALF_UP),
                a == null ? null : a.bets());
    }

    /** Котировка ставки: только реальная либо с синтетической подстановкой. */
    private Pricing.Quote quote(List<OddsLine> odds, ScorePicks.Pick pick) {
        return requireRealOdds
                ? Pricing.quoteWithRounding(odds, pick)
                : new Pricing.Quote(Pricing.coef(odds, pick), pick.line());
    }

    private boolean inRange(BigDecimal coef, BigDecimal minCoef, BigDecimal maxCoef) {
        return coef.compareTo(minCoef) >= 0 && coef.compareTo(maxCoef) <= 0;
    }

    /** Матчи, на которые вообще есть прогнозы: нужно чтобы понять, есть ли смысл звать API. */
    @Transactional(readOnly = true)
    public long upcomingCount(String league) {
        return gameRepo.findUpcoming(league, LocalDate.now().minusDays(1)).size();
    }

    /** Накопитель голосов по одной ставке одного матча. */
    private static final class Group {
        final Game game;
        final ScorePicks.Pick pick;
        final Pricing.Quote quote;
        final List<MethodVote> votes = new ArrayList<>();

        Group(Game game, ScorePicks.Pick pick, Pricing.Quote quote) {
            this.game = game;
            this.pick = pick;
            this.quote = quote;
        }
    }

    /**
     * Историческая статистика одного рынка, свёрнутая из нескольких сезонов.
     *
     * <p>Складываем по числу ставок: прибыль строки равна {@code roi × выборка}, поэтому
     * итоговый ROI — это прибыль по всем ставкам делённая на их число. Среднее арифметическое
     * ROI по сезонам было бы неверным: сезон с 20 ставками весит меньше сезона с 400.
     */
    private static final class Agg {
        int wins;
        int losses;
        double profit;

        void add(MarketStat s) {
            wins += s.getWins();
            losses += s.getLosses();
            profit += s.getRoi().doubleValue() * s.samples();
        }

        int samples() {
            return wins + losses;
        }

        double hitRate() {
            int total = samples();
            return total == 0 ? 0d : wins * 100d / total;
        }

        BigDecimal roi() {
            int total = samples();
            return total == 0 ? BigDecimal.ZERO
                    : BigDecimal.valueOf(profit / total).setScale(4, RoundingMode.HALF_UP);
        }
    }

    private String statKey(String market, String side, BigDecimal line, String teamRef) {
        return market + "|" + side + "|" + line.stripTrailingZeros().toPlainString()
                + "|" + (teamRef == null ? "" : teamRef);
    }

    private Map<Long, int[]> regulation(String league) {
        Map<Long, int[]> result = new HashMap<>();
        for (GamePeriodRepository.RegulationScore row : periodRepo.findRegulationScores(league)) {
            if (row.getGameId() == null) {
                continue;
            }
            result.put(row.getGameId(), new int[]{
                    row.getHomeReg() == null ? 0 : row.getHomeReg().intValue(),
                    row.getAwayReg() == null ? 0 : row.getAwayReg().intValue()});
        }
        return result;
    }
}
