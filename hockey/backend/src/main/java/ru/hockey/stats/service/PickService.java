package ru.hockey.stats.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.calc.Methods;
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

    /**
     * Голос одного метода/стратегии в пользу конкретной ставки.
     *
     * @param currentStreak текущая серия непопаданий по этой ставке: сколько матчей подряд
     *                  метод ошибался до последней победы. Это и есть «просадка» в подборе
     * @param maxStreak худшая серия подряд на истории метода: насколько глубоко он проваливался
     * @param avgStreak средняя длина такой полосы: обычная глубина провала, а не её пик
     * @param currentDrawdown текущая просадка счёта (в единицах ставки): насколько счёт
     *                  ниже своего максимума сейчас
     * @param maxDrawdown худшая просадка за историю — максимум падения счёта от пика
     * @param priced сколько ставок этого рынка имели реальную котировку: 0 означает,
     *               что ROI у голоса выдуманный и на него нельзя полагаться
     */
    public record MethodVote(String method, String reason, int predictedHome, int predictedAway,
                             double hitRate, BigDecimal roi, int samples, String season,
                             int currentStreak, int maxStreak, BigDecimal avgStreak,
                             BigDecimal currentDrawdown, BigDecimal maxDrawdown, int priced) {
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
     *
     * <p>{@code currentStreak} — текущая серия непопаданий: сколько ставок подряд не зашло
     * на этой ставке до последней победы. Это и есть просадка, о которой просят: первая
     * ошибка — 1, вторая подряд — 2, победа обнуляет счётчик.
     *
     * <p>{@code maxStreak} — та же серия, но худшая за всю историю, {@code avgStreak} —
     * средняя её длина. {@code currentDrawdown} и {@code maxDrawdown} — просадка счёта
     * в <b>единицах ставки</b>: насколько счёт ниже своего максимума и каким оно было
     * в худший момент.
     *
     * <p>{@code synthetic} — коэффициента в линии букмекера нет, и в колонке «Коэф»
     * стоит расчётный по нашей линии. Проходимость при этом настоящая: она считается
     * по всем сыгранным матчам рынка, а не только по тем, где была котировка.
     */
    public record PickDto(Long gameId, LocalDate playDate, java.time.LocalDateTime kickoffAt,
                          String league, String home, String away,
                          String market, String side, BigDecimal line, String teamRef,
                          String label, BigDecimal coef, BigDecimal oddsLine,
                          List<MethodVote> methods, int agree,
                          double hitRate, BigDecimal roi, int samples, String season,
                          Double agreeHit, BigDecimal agreeRoi, Integer agreeSamples,
                          int currentStreak, int maxStreak, BigDecimal avgStreak,
                          BigDecimal currentDrawdown, BigDecimal maxDrawdown,
                          boolean synthetic) {
    }

    /**
     * Матч, который начался более этого числа часов назад, в подбор не идёт: к этому
     * моменту игра либо закончена, либо идёт, и ставка на неё уже не ставится.
     */
    private static final long PICK_STALE_HOURS = 2;

    private final GameRepository gameRepo;
    private final GamePeriodRepository periodRepo;
    private final OddsLineRepository oddsRepo;
    private final MarketStatRepository marketStatRepo;
    private final StrategyCalculatorService strategyService;
    private final SelectionService selectionService;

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
                       StrategyCalculatorService strategyService,
                       SelectionService selectionService) {
        this.gameRepo = gameRepo;
        this.periodRepo = periodRepo;
        this.oddsRepo = oddsRepo;
        this.marketStatRepo = marketStatRepo;
        this.strategyService = strategyService;
        this.selectionService = selectionService;
    }

    /** Все источники, которые можно предложить пользователю: методы со страховками, обратным расчётом и четыре стратегии. */
    public List<String> sources() {
        return Methods.allSources();
    }

    /**
     * @param league   код лиги
     * @param from     начало диапазона дат (включительно)
     * @param to       конец диапазона дат (включительно)
     * @param minCoef  нижняя граница коэффициента
     * @param maxCoef  верхняя граница коэффициента
     * @param sources  методы и стратегии; пустой список — все одиннадцать
     * @param betTypes типы ставок (total, total_over, total_under, team_home, team_away,
     *                 handicap, handi_home, handi_away); пустой список — все типы
     * @param minRoiPct минимальный исторический ROI рынка в процентах (как в интерфейсе)
     * @param minHit   минимальная историческая проходимость рынка, %
     * @param seasons  сколько последних сезонов брать для вероятности совпадений
     * @param limit    максимум строк в выдаче
     * @param sort     порядок выдачи: kickoff (умолчание), streak (просадка по возрастанию),
     *                 coef (коэффициент по возрастанию)
     * @param realOnly true — показывать только ставки с реальной котировкой букмекера,
     *                 строки с расчётным коэффициентом скрывать
     */
    @Transactional(readOnly = true)
    public List<PickDto> pick(String league, LocalDate from, LocalDate to,
                              BigDecimal minCoef, BigDecimal maxCoef, List<String> sources,
                              List<String> betTypes,
                              BigDecimal minRoiPct, double minHit, int seasons, int limit,
                              String sort, boolean realOnly) {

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
                .filter(PickService::notStartedTooLongAgo)
                .toList();
        if (upcoming.isEmpty()) {
            return List.of();
        }

        List<String> use = (sources == null || sources.isEmpty()) ? sources() : sources;
        List<String> useMethods = use.stream().filter(Methods.all()::contains).toList();
        List<String> useStrategies = use.stream().filter(StrategyCalculator.STRATEGIES::contains).toList();

        // Отметки «в подбор» из статистики рынков этого чемпионата: метод попадает в подбор
        // только со ставкой, отмеченной чекбоксом в строке его рынка. Отметок нет вовсе —
        // работают все источники (иначе подбор был бы пуст до первой отметки).
        SelectionService.Selection selection = selectionService.selection(league);
        if (selection.isActive()) {
            // Метод без единой отмеченной строки не опрашиваем вовсе: его ставки всё равно
            // отсеются, а история и проходимость по нему только исказили бы выдачу.
            useMethods = useMethods.stream()
                    .filter(m -> selection.keys().stream().anyMatch(k -> k.method().equals(m)))
                    .toList();
        }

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
                TotalPredictor.Prediction p = TotalPredictor.predict(Methods.base(method),
                        formCalc, probe, leagueAvg);
                if (p.isEmpty()) {
                    continue;
                }
                int ph = ScorePicks.goals(p.homeTotal());
                int pa = ScorePicks.goals(p.awayTotal());
                String season = seasonByMethod.get(method);
                // У источника может не быть своих строк в market_stat (например, у
                // обратного метода ОМетод1 статистика ещё не накоплена) — тогда подбор
                // идёт без исторических фильтров, а не падает.
                Map<String, Agg> stats = statsByMethod.getOrDefault(method, Map.of());

                // Вариант берёт те же матчи, что и базовый метод: страховочный (Метод1_1)
                // ставит на линии, сдвинутой в безопасную сторону, обратный (ОМетод1) —
                // на противоположной стороне той же линии.
                for (ScorePicks.Pick pick : Methods.picksFor(method, ph, pa)) {
                    // Не отмеченная чекбоксом строка рынка в подбор не идёт: метод может
                    // давать и другие рынки, но именно эта ставка пользователем не выбрана.
                    if (!selection.allows(method, pick.market(), pick.side(),
                            pick.line(), pick.teamRef())) {
                        continue;
                    }
                    // Фильтр по типу ставки: пользователь мог выбрать только, например,
                    // форы или тоталы — остальные рынки этого счёта в выдачу не берём.
                    if (!betTypeAllowed(pick, betTypes)) {
                        continue;
                    }
                    // Котировка: сначала наша линия, при её отсутствии — соседняя линия
                    // букмекера (у Marathon тоталы и форы бывают целыми). Проходимость и ROI
                    // при этом остаются по нашей .5-линии: их берём из архивной статистики.
                    // Если линии нет вовсе — коэффициент расчётный (см. quoteFor).
                    Quote quote = quoteFor(odds, pick, realOnly);
                    if (quote.quote().coef() == null
                            || !inRange(quote.quote().coef(), minCoef, maxCoef)) {
                        continue;
                    }
                    Agg stat = stats.get(statKey(pick.market(), pick.side(), pick.line(), pick.teamRef()));
                    MethodVote vote = new MethodVote(method, "прогноз счёта " + ph + ":" + pa, ph, pa,
                            stat == null ? 0 : Math.round(stat.hitRate() * 100) / 100.0,
                            stat == null ? BigDecimal.ZERO : stat.roi(),
                            stat == null ? 0 : stat.samples(), season,
                            stat == null ? 0 : stat.currentStreak(),
                            stat == null ? 0 : stat.maxStreak(),
                            stat == null ? BigDecimal.ZERO : stat.avgStreak(),
                            stat == null ? BigDecimal.ZERO : stat.currentDrawdown(),
                            stat == null ? BigDecimal.ZERO : stat.maxDrawdown(),
                            stat == null ? 0 : stat.priced());
                    groups.computeIfAbsent(game.getId() + "|" + statKey(pick.market(), pick.side(),
                                    pick.line(), pick.teamRef()), k -> new Group(game, pick, quote))
                            .votes.add(vote);
                }
            }

            for (StrategyCalculatorService.MatchSignal s
                    : strategyService.signalsFor(formCalc, probe, useStrategies)) {
                ScorePicks.Pick pick = new ScorePicks.Pick(s.market(), s.side(), s.line(), s.teamRef(), 0);
                if (!betTypeAllowed(pick, betTypes)) {
                    continue;
                }
                Quote quote = quoteFor(odds, pick, realOnly);
                if (quote.quote().coef() == null
                        || !inRange(quote.quote().coef(), minCoef, maxCoef)) {
                    continue;
                }
                StrategyCalculatorService.StrategyStat st = strategyStats.get(s.strategy());
                MethodVote vote = new MethodVote(s.strategy(), s.reason(), 0, 0,
                        st == null ? 0 : Math.round(st.hitRate() * 100) / 100.0,
                        st == null ? BigDecimal.ZERO : BigDecimal.valueOf(st.roi()).movePointLeft(2)
                                .setScale(4, RoundingMode.HALF_UP),
                        st == null ? 0 : st.bets(),
                        st == null ? "" : st.season(),
                        st == null ? 0 : st.currentStreak(),
                        st == null ? 0 : st.maxStreak(),
                        st == null ? BigDecimal.ZERO : st.avgStreak(),
                        st == null ? BigDecimal.ZERO
                                : BigDecimal.valueOf(st.currentDrawdown()).setScale(3, RoundingMode.HALF_UP),
                        // У стратегии просадка хранится отрицательной (минимум счёта от пика) —
                        // для колонки нужна положительная величина.
                        st == null ? BigDecimal.ZERO
                                : BigDecimal.valueOf(-st.drawdown()).setScale(3, RoundingMode.HALF_UP),
                        // Стратегия играется только по реальным котировкам (StrategyCalculatorService
                        // берёт линию из odds_line), поэтому все её ставки «с котировкой».
                        st == null ? 0 : st.bets());
                groups.computeIfAbsent(game.getId() + "|" + statKey(pick.market(), pick.side(),
                                pick.line(), pick.teamRef()), k -> new Group(game, pick, quote))
                        .votes.add(vote);
            }
        }
        if (groups.isEmpty()) {
            return List.of();
        }

        // Проходимость при N совпадениях — по истории тех же источников, что реально
        // дают ставки: метод без отмеченных строк в расчёте совпадений не участвует.
        List<String> effective = new ArrayList<>(useMethods);
        effective.addAll(useStrategies);
        Map<Integer, StrategyCalculatorService.Agreement> agreement =
                strategyService.agreement(league, effective, seasons, 50);

        List<PickDto> result = new ArrayList<>(groups.size());
        for (Group g : groups.values()) {
            PickDto dto = toDto(league, g, agreement, minRoiPct, minHit);
            if (dto != null) {
                result.add(dto);
            }
        }

        // Порядок — по выбору пользователя (умолчание — время начала матча): подбор читают
        // как расписание, и строки должны идти в том же порядке, в каком матчи начнутся.
        // Внутри одного матча выше ставим ставку с большим числом совпадений и лучшим ROI.
        result.sort(bySort(sort));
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

    /**
     * Сортировка выдачи по выбору пользователя: «kickoff» — по времени начала (умолчание),
     * «streak» — по текущей просадке по возрастанию (сначала те, кто не в серии),
     * «coef» — по коэффициенту по возрастанию. При равенстве порядок тот же, что по времени.
     */
    public static Comparator<PickDto> bySort(String sort) {
        Comparator<PickDto> kickoff = byKickoff();
        if ("streak".equals(sort)) {
            return Comparator.comparingInt(PickDto::currentStreak).thenComparing(kickoff);
        }
        if ("coef".equals(sort)) {
            return Comparator.comparing(PickDto::coef, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(kickoff);
        }
        return kickoff;
    }

    /**
     * Фильтр по типу ставки. Пустой список — подходят все типы. Иначе ставка проходит,
     * если её ключ есть в списке: тотал матча — total (плюс total_over/total_under по
     * стороне), тотал команды — team_home/team_away, фора — handicap (плюс handi_home/
     * handi_away по стороне). Прочие рынки (обе забьют, исход, двойной шанс) при заданном
     * фильтре не показываются: пользователь выбрал конкретные типы.
     */
    static boolean betTypeAllowed(ScorePicks.Pick pick, List<String> betTypes) {
        if (betTypes == null || betTypes.isEmpty()) {
            return true;
        }
        return switch (pick.market()) {
            case MarketParams.TOTAL -> betTypes.contains("total")
                    || betTypes.contains(MarketParams.OVER.equals(pick.side())
                            ? "total_over" : "total_under");
            case MarketParams.TEAM_TOTAL -> betTypes.contains(
                    MarketParams.AWAY.equals(pick.teamRef()) ? "team_away" : "team_home");
            case MarketParams.HANDICAP -> betTypes.contains("handicap")
                    || betTypes.contains(MarketParams.AWAY.equals(pick.side())
                            ? "handi_away" : "handi_home");
            default -> false;
        };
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
        // Сколько ставок источников имели реальную котировку: 0 означает, что ROI ниже —
        // выдуманный, и требовать от него положительного порога бессмысленно.
        int priced = 0;
        // Худшая серия непопаданий из истории источников, давших ставку: брать максимум,
        // а не среднее — просадку оценивают по тому, как она была длиннее всего.
        int maxStreak = 0;
        // Средняя длина такой полосы — по самому крупному источнику: это его обычный
        // провал, а не сумма чужих выборок.
        BigDecimal avgStreak = BigDecimal.ZERO;
        int avgStreakSamples = 0;
        // Текущая серия непопаданий — «где источник сидит сейчас». Берём из самого свежего
        // сезона среди давших ставку: прошлогодняя серия к текущему положению отношения не имеет.
        int currentStreak = 0;
        String streakSeason = null;
        // Просадка счёта в деньгах: худшая — максимум по источникам, текущая — по самому свежему
        // сезону среди них (у стратегий сезон пустой, поэтому они уступают методам).
        BigDecimal maxDrawdown = BigDecimal.ZERO;
        BigDecimal currentDrawdown = BigDecimal.ZERO;
        String drawdownSeason = null;
        String season = "";
        for (MethodVote v : g.votes) {
            maxStreak = Math.max(maxStreak, v.maxStreak());
            if (streakSeason == null || v.season().compareTo(streakSeason) >= 0) {
                streakSeason = v.season();
                currentStreak = v.currentStreak();
            }
            if (v.maxDrawdown() != null && v.maxDrawdown().compareTo(maxDrawdown) > 0) {
                maxDrawdown = v.maxDrawdown();
            }
            if (v.currentDrawdown() != null
                    && (drawdownSeason == null || v.season().compareTo(drawdownSeason) >= 0)) {
                drawdownSeason = v.season();
                currentDrawdown = v.currentDrawdown();
            }
            if (v.samples() <= 0) {
                continue;
            }
            weight += v.samples();
            priced += v.priced();
            hitSum += v.hitRate() * v.samples();
            roiSum += v.roi().doubleValue() * v.samples();
            if (v.samples() > bestSamples) {
                bestSamples = v.samples();
                season = v.season();
            }
            if (v.samples() > avgStreakSamples) {
                avgStreakSamples = v.samples();
                avgStreak = v.avgStreak() == null ? BigDecimal.ZERO : v.avgStreak();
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
        // Порог по ROI применяем только там, где ROI настоящий. В чемпионате без линии
        // букмекера (SM-liiga, SHL, DEL, Чехия) котировки нет, ROI нулевой по определению,
        // и фильтр «ROI от 5%» отсекал бы подбор целиком — а проходимость по заходам
        // при этом считается и её показывать как раз есть смысл.
        boolean roiKnown = priced > 0;
        if (roiKnown && roi.doubleValue() * 100 < minRoiPct.doubleValue()) {
            return null;
        }
        if (hit < minHit) {
            return null;
        }
        return new PickDto(g.game.getId(), g.game.getPlayDate(), g.game.getKickoffAt(),
                league, g.game.getHomeTeam().getName(), g.game.getAwayTeam().getName(),
                g.pick.market(), g.pick.side(), g.pick.line(), g.pick.teamRef(),
                MarketLabels.label(g.pick.market(), g.pick.side(), g.pick.line(), g.pick.teamRef()),
                g.quote.quote().coef(),
                g.quote.quote().line().compareTo(g.pick.line()) == 0 ? null : g.quote.quote().line(),
                List.copyOf(g.votes), g.votes.size(), hit, roi, bestSamples, season,
                a == null ? null : a.hitRate(),
                a == null ? null : BigDecimal.valueOf(a.roi()).setScale(4, RoundingMode.HALF_UP),
                a == null ? null : a.bets(), currentStreak, maxStreak, avgStreak,
                currentDrawdown, maxDrawdown, g.quote.synthetic());
    }

    /** Котировка ставки: только реальная либо с синтетической подстановкой. */
    private Pricing.Quote quote(List<OddsLine> odds, ScorePicks.Pick pick) {
        return requireRealOdds
                ? Pricing.quoteWithRounding(odds, pick)
                : new Pricing.Quote(Pricing.coef(odds, pick), pick.line());
    }

    /**
     * Котировка для подбора: сначала реальная линия букмекера, а если её нет вовсе —
     * расчётная по нашей линии. Без этой подстановки чемпионаты, которых в архиве
     * и в live-линии нет (SM-liiga, SHL, DEL, Чешская экстралига), давали бы пустой
     * подбор: ставка есть, а коэффициента не за что показать.
     *
     * <p>При {@code realOnly} расчётная подстановка запрещена: если реальной котировки
     * нет, отдаётся котировка с пустым коэффициентом, и ставка отсеивается фильтром
     * {@code coef == null} — пользователь просил убрать строки с пометкой «расчётный».
     *
     * @param realOnly true — показывать только реальные котировки букмекера
     */
    private Quote quoteFor(List<OddsLine> odds, ScorePicks.Pick pick, boolean realOnly) {
        if (requireRealOdds || realOnly) {
            Pricing.Quote real = Pricing.quoteWithRounding(odds, pick);
            if (real != null && real.coef() != null) {
                return new Quote(real, false);
            }
            if (realOnly) {
                return new Quote(new Pricing.Quote(null, pick.line()), true);
            }
        }
        return new Quote(new Pricing.Quote(Pricing.synthetic(pick), pick.line()), true);
    }

    /** Котировка и признак того, что она расчётная. */
    private record Quote(Pricing.Quote quote, boolean synthetic) {
    }

    private boolean inRange(BigDecimal coef, BigDecimal minCoef, BigDecimal maxCoef) {
        return coef.compareTo(minCoef) >= 0 && coef.compareTo(maxCoef) <= 0;
    }

    /**
     * Матчи, на которые вообще есть прогнозы: нужно чтобы понять, есть ли смысл звать API.
     */
    @Transactional(readOnly = true)
    public long upcomingCount(String league) {
        return gameRepo.findUpcoming(league, LocalDate.now().minusDays(1)).size();
    }

    /**
     * Игра ещё не началась? В подбор идут только матчи, которые начались не ранее
     * {@link #PICK_STALE_HOURS} часов назад: вчерашняя вечерняя игра, начавшаяся в 21:00,
     * к полуночи уже сыграна, и ставка на неё бессмысленна.
     *
     * <p>У части матчей (ручной импорт) времени начала нет — тогда смотрим на дату:
     * матч past-дня тоже считаем состоявшимся.
     */
    static boolean notStartedTooLongAgo(Game game) {
        java.time.LocalDateTime kickoff = game.getKickoffAt();
        if (kickoff != null) {
            return !kickoff.isBefore(java.time.LocalDateTime.now(java.time.ZoneOffset.UTC)
                    .minusHours(PICK_STALE_HOURS));
        }
        return !game.getPlayDate().isBefore(LocalDate.now());
    }

    /** Накопитель голосов по одной ставке одного матча. */
    private static final class Group {
        final Game game;
        final ScorePicks.Pick pick;
        final Quote quote;
        final List<MethodVote> votes = new ArrayList<>();

        Group(Game game, ScorePicks.Pick pick, Quote quote) {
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
        /**
         * Серия непопаданий и худшая серия — величины <b>не сезонные</b>: {@code RoiCalculator}
         * считает их по всей хронологии метода на рынке, поэтому строки всех сезонов одного
         * рынка несут одинаковые значения. Здесь берётся максимум — на случай, если в базу
         * попали строки от разных прогонов с разной историей.
         */
        int maxStreak;
        int currentStreak;
        /** Сезон, из которого взята серия: нужен только как подпись «на что это похоже». */
        String streakSeason = "";
        /** Просадка счёта в деньгах — оставлена справочно, в таблице показывается серия. */
        BigDecimal maxDrawdown = BigDecimal.ZERO;
        BigDecimal currentDrawdown = BigDecimal.ZERO;
        String drawdownSeason = "";
        /** Сколько ставок рынка имели реальную котировку: 0 — ROI выдуманный. */
        int priced;
        /** Средняя длина полосы непопаданий; одинакова у всех сезонов рынка. */
        BigDecimal avgStreak = BigDecimal.ZERO;

        void add(MarketStat s) {
            wins += s.getWins();
            losses += s.getLosses();
            profit += s.getRoi().doubleValue() * s.samples();
            maxStreak = Math.max(maxStreak, s.getMaxStreak());
            currentStreak = Math.max(currentStreak, s.getCurrentStreak());
            priced += s.getPriced();
            if (s.getSeason() != null && s.getSeason().compareTo(streakSeason) >= 0) {
                streakSeason = s.getSeason();
                avgStreak = s.getAvgStreak() == null ? BigDecimal.ZERO : s.getAvgStreak();
            }
            if (s.getMaxDrawdown() != null && s.getMaxDrawdown().compareTo(maxDrawdown) > 0) {
                maxDrawdown = s.getMaxDrawdown();
            }
            if (s.getSeason() != null && s.getSeason().compareTo(drawdownSeason) >= 0) {
                drawdownSeason = s.getSeason();
                currentDrawdown = s.getCurrentDrawdown() == null ? BigDecimal.ZERO : s.getCurrentDrawdown();
            }
        }

        int samples() {
            return wins + losses;
        }

        int maxStreak() {
            return maxStreak;
        }

        int currentStreak() {
            return currentStreak;
        }

        int priced() {
            return priced;
        }

        BigDecimal avgStreak() {
            return avgStreak;
        }

        BigDecimal currentDrawdown() {
            return currentDrawdown;
        }

        BigDecimal maxDrawdown() {
            return maxDrawdown;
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
