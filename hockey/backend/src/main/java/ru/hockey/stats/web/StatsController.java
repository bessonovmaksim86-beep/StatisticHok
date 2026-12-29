package ru.hockey.stats.web;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ru.hockey.stats.calc.MethodCatalog;
import ru.hockey.stats.calc.Methods;
import ru.hockey.stats.calc.MarketParams;
import ru.hockey.stats.calc.StrategyCalculatorService;
import ru.hockey.stats.calc.TotalPredictor;
import ru.hockey.stats.service.PickService;
import ru.hockey.stats.service.SelectionService;
import ru.hockey.stats.domain.CalcRun;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.repo.*;
import ru.hockey.stats.web.dto.Dtos.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Читающие эндпоинты для веб-интерфейса.
 *
 * Транзакция на уровне контроллера нужна потому, что open-in-view выключен: DTO строится
 * за пределами сессии Hibernate и упёрся бы в LazyInitializationException на league/periods.
 */
@RestController
@RequestMapping("/api")
@Transactional(readOnly = true)
@CrossOrigin(origins = {"http://localhost:5173", "http://127.0.0.1:5173"})
public class StatsController {

    private final GameRepository gameRepo;
    private final TeamRepository teamRepo;
    private final LeagueRepository leagueRepo;
    private final MarketStatRepository marketStatRepo;
    private final PredictionRepository predictionRepo;
    private final CalcRunRepository calcRunRepo;
    private final PickService pickService;
    private final StrategyCalculatorService strategyService;
    private final SelectionService selectionService;

    public StatsController(GameRepository gameRepo, TeamRepository teamRepo,
                           LeagueRepository leagueRepo, MarketStatRepository marketStatRepo,
                           PredictionRepository predictionRepo, CalcRunRepository calcRunRepo,
                           PickService pickService, StrategyCalculatorService strategyService,
                           SelectionService selectionService) {
        this.gameRepo = gameRepo;
        this.teamRepo = teamRepo;
        this.leagueRepo = leagueRepo;
        this.marketStatRepo = marketStatRepo;
        this.predictionRepo = predictionRepo;
        this.calcRunRepo = calcRunRepo;
        this.pickService = pickService;
        this.strategyService = strategyService;
        this.selectionService = selectionService;
    }

    @GetMapping("/health")
    public MessageDto health() {
        return new MessageDto("hockey-stats ok");
    }

    /** Семь методов прогноза счёта: базовые, страховочные (Метод1_1) и обратные (ОМетод1). */
    @GetMapping("/methods")
    public List<String> methods() {
        return Methods.all();
    }

    /** Справочник методов: описание каждого источника и рынки, на которых он работает. */
    @GetMapping("/methods/info")
    public List<MethodCatalog.MethodInfo> methodsInfo() {
        return MethodCatalog.all();
    }

    @GetMapping("/leagues")
    public List<LeagueDto> leagues() {
        return leagueRepo.findAll().stream().map(LeagueDto::of).toList();
    }

    @GetMapping("/teams")
    public List<TeamDto> teams(@RequestParam String league) {
        return teamRepo.findByLeagueCodeOrderByName(league).stream().map(TeamDto::of).toList();
    }

    @GetMapping("/games")
    public List<GameDto> games(@RequestParam(required = false) String league,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                               @RequestParam(required = false) String status,
                               @RequestParam(defaultValue = "true") boolean periods,
                               @RequestParam(defaultValue = "500") int limit) {
        List<Game> games;
        if (league != null && !league.isBlank()) {
            games = gameRepo.findByLeagueCodeOrderByPlayDateDesc(league);
        } else {
            games = gameRepo.findByPlayDateBetweenOrderByPlayDateAsc(
                    from == null ? LocalDate.now().minusYears(3) : from,
                    to == null ? LocalDate.now().plusYears(1) : to);
        }
        // ORDER BY play_date DESC означает, что без фильтра первыми идут будущие матчи:
        // для графиков по сыгранным нужно явно просить status=FINAL.
        int cap = Math.min(Math.max(limit, 1), 5000);
        return games.stream()
                .filter(g -> from == null || !g.getPlayDate().isBefore(from))
                .filter(g -> to == null || !g.getPlayDate().isAfter(to))
                .filter(g -> status == null || status.isBlank() || status.equals(g.getStatus()))
                .limit(cap)
                .map(g -> GameDto.of(g, periods))
                .toList();
    }

    /**
     * ROI по всем рынкам последнего расчёта лиги/метода, срез по сезону.
     * Пустой метод — рынки всех методов чемпионата сразу.
     */
    @GetMapping("/stats/roi")
    public List<MarketStatDto> roi(@RequestParam String league,
                                   @RequestParam(defaultValue = "") String method,
                                   @RequestParam(defaultValue = "") String season) {
        return marketStatRepo.findLatestFor(league, method, season).stream()
                .map(MarketStatDto::of).toList();
    }

    /** Сезоны, по которым у лиги/метода есть статистика (новые в начале). */
    @GetMapping("/stats/seasons")
    public List<String> seasons(@RequestParam String league,
                                @RequestParam(defaultValue = "") String method) {
        return marketStatRepo.findLatestSeasons(league, method);
    }

    /** Динамика одного рынка по сезонам — видно, как смещалась закономерность. */
    @GetMapping("/stats/roi/by-season")
    public List<SeasonPointDto> roiBySeason(@RequestParam String league,
                                            @RequestParam(defaultValue = "Метод1") String method,
                                            @RequestParam String market,
                                            @RequestParam String side,
                                            @RequestParam String line,
                                            @RequestParam(required = false) String teamRef) {
        return marketStatRepo
                .roiBySeason(league, method, market, side, new java.math.BigDecimal(line), teamRef)
                .stream().map(SeasonPointDto::of).toList();
    }

    /**
     * Подбор матчей под диапазон коэффициентов: метод предсказывает счёт, из счёта
     * берутся ставки, наружу отдаются те, чей коэффициент внутри границ.
     *
     * @param betType  типы ставок (total, total_over, total_under, team_home, team_away,
     *                 handicap, handi_home, handi_away); пусто — все типы
     * @param sort     порядок выдачи: kickoff (умолчание), streak, coef
     * @param realOnly true — только реальные котировки, строки с расчётным коэффициентом скрыть
     */
    @GetMapping("/picks")
    public List<PickService.PickDto> picks(
            @RequestParam String league,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "1.5") java.math.BigDecimal minCoef,
            @RequestParam(defaultValue = "3.0") java.math.BigDecimal maxCoef,
            @RequestParam(required = false) List<String> source,
            @RequestParam(required = false) List<String> betType,
            @RequestParam(defaultValue = "0") java.math.BigDecimal minRoiPct,
            @RequestParam(defaultValue = "0") double minHit,
            @RequestParam(defaultValue = "2") int seasons,
            @RequestParam(defaultValue = "300") int limit,
            @RequestParam(defaultValue = "kickoff") String sort,
            @RequestParam(defaultValue = "false") boolean realOnly) {
        // «Все чемпионаты»: подбор идёт по каждой лиге отдельно (у каждой своя история
        // и форма команд), а результаты склеиваются и сортируются как одна выдача.
        List<String> codes;
        if (league == null || league.isBlank() || "ALL".equalsIgnoreCase(league)) {
            codes = leagueRepo.findAll().stream().map(League::getCode).toList();
        } else {
            codes = List.of(league);
        }
        int cap = Math.min(Math.max(limit, 1), 2000);
        java.util.List<PickService.PickDto> all = new java.util.ArrayList<>();
        for (String code : codes) {
            all.addAll(pickService.pick(code,
                    from == null ? LocalDate.now() : from,
                    to == null ? LocalDate.now().plusDays(14) : to,
                    minCoef, maxCoef, source, betType, minRoiPct, minHit,
                    Math.max(seasons, 0), cap, sort, realOnly));
        }
        all.sort(PickService.bySort(sort));
        return all.size() > cap ? new java.util.ArrayList<>(all.subList(0, cap)) : all;
    }

    /** Все источники подбора: семь методов + четыре стратегии. */
    @GetMapping("/sources")
    public List<String> sources() {
        return pickService.sources();
    }

    // ==================== стратегии на сериях ====================

    /**
     * Итоги четырёх стратегий (Март, Заслон, Качели, Трендовая) по истории лиги:
     * одна строка на стратегию и режим (флэт/мартингейл), отсортировано по ROI.
     */
    @GetMapping("/strategies")
    public List<StrategyCalculatorService.StrategyStat> strategies(
            @RequestParam String league,
            @RequestParam(defaultValue = "2") int seasons) {
        return strategyService.ranked(league, Math.max(seasons, 0));
    }

    /** Те же итоги, но раздельно по сезонам — видно, держится ли стратегия два сезона подряд. */
    @GetMapping("/strategies/by-season")
    public List<StrategyCalculatorService.StrategyStat> strategiesBySeason(
            @RequestParam String league,
            @RequestParam(defaultValue = "2") int seasons) {
        return strategyService.simulate(league, Math.max(seasons, 0));
    }

    /**
     * Сигналы стратегий на ближайшие матчи: ставка на форy +1.5 по серии результатов
     * команды, считанной строго до даты матча.
     */
    @GetMapping("/strategies/signals")
    public List<StrategyCalculatorService.GameSignals> strategySignals(
            @RequestParam String league,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "100") int limit) {
        return strategyService.upcomingSignals(league,
                from == null ? LocalDate.now() : from,
                to == null ? LocalDate.now().plusDays(14) : to,
                Math.min(Math.max(limit, 1), 1000));
    }

    /**
     * Проходимость ставки в зависимости от числа совпавших источников: «если в одну ставку
     * попали N методов/стратегий, исторически она проходила X% раз». Считается по истории
     * лиги на тех же источниках, которые выбраны в подборе.
     */
    @GetMapping("/agreement")
    public List<AgreementDto> agreement(@RequestParam String league,
                                        @RequestParam(required = false) List<String> source,
                                        @RequestParam(defaultValue = "2") int seasons) {
        List<String> sources = (source == null || source.isEmpty()) ? pickService.sources() : source;
        return strategyService.agreement(league, sources, Math.max(seasons, 0), 5).entrySet().stream()
                .map(e -> new AgreementDto(e.getKey(), e.getValue()))
                .sorted(java.util.Comparator.comparingInt(AgreementDto::matches))
                .toList();
    }

    /** Число совпадений и статистика ставок с таким числом совпадений. */
    public record AgreementDto(int matches, StrategyCalculatorService.Agreement stat) {
    }

    /**
     * ROI по всем методам сразу — для сравнительной диаграммы.
     *
     * teamRef обязателен для индивидуальных тоталов: рынок TEAM_TOTAL хранится
     * отдельной строкой на каждую команду (HOME — 1-я команда, AWAY — 2-я), и без
     * фильтра в выдачу попала бы произвольная из двух.
     */
    @GetMapping("/stats/roi/compare")
    public List<MarketStatDto> roiCompare(@RequestParam String league,
                                          @RequestParam(defaultValue = "TOTAL") String market,
                                          @RequestParam(defaultValue = "OVER") String side,
                                          @RequestParam(defaultValue = "5.50") String line,
                                          @RequestParam(defaultValue = "") String season,
                                          @RequestParam(required = false) String teamRef,
                                          @RequestParam(defaultValue = "2") int seasons) {
        java.math.BigDecimal lineValue = new java.math.BigDecimal(line);
        List<MarketStatDto> all = new java.util.ArrayList<>();
        // В сравнение идут только отмеченные «в подбор» строки рынков: метод попадает на
        // диаграмму, если его строка этого рынка отмечена чекбоксом. Отметок у чемпионата
        // нет вовсе — сравниваются все методы (иначе диаграмма была бы пуста до отметок).
        SelectionService.Selection selection = selectionService.selection(league);
        // Сравниваем и базовые методы, и их страховочные варианты (сдвиг линии на
        // одну-две шайбы), и обратный расчёт (противоположная сторона той же линии).
        for (String method : Methods.all()) {
            if (!selection.allows(method, market, side, lineValue, teamRef)) {
                continue;
            }
            marketStatRepo.findLatestFor(league, method, season).stream()
                    .filter(s -> market.equals(s.getMarket()) && side.equals(s.getSide())
                            && lineValue.compareTo(s.getLine()) == 0
                            && (season.isEmpty() || season.equals(s.getSeason()))
                            && (teamRef == null || teamRef.isBlank() || teamRef.equals(s.getTeamRef())))
                    .findFirst()
                    .ifPresent(s -> all.add(MarketStatDto.of(s)));
        }
        // Стратегии играются только по форe ±1,5, поэтому в сравнение они попадают лишь
        // на этом рынке — иначе рядом с методами висела бы строка «вне рынка».
        if (MarketParams.HANDICAP.equals(market) && teamRef == null && lineValue.abs().signum() != 0
                && lineValue.abs().compareTo(new java.math.BigDecimal("1.5")) == 0
                && (MarketParams.HOME.equals(side) || MarketParams.AWAY.equals(side))) {
            for (StrategyCalculatorService.StrategyStat s : strategyService.rankedSides(league, seasons)) {
                if (!"флэт".equals(s.mode()) || !side.equals(s.side())) {
                    continue;
                }
                all.add(new MarketStatDto(s.strategy() + " · стратегия", market, side, lineValue, null,
                        "итого", s.wins(), s.losses(), 0,
                        java.math.BigDecimal.valueOf(s.roi()).movePointLeft(2)
                                .setScale(4, java.math.RoundingMode.HALF_UP),
                        Math.round(s.hitRate() * 100) / 100.0, s.bets(),
                        s.currentStreak(), s.maxStreak(),
                        s.avgStreak(),
                        // Стратегия играется только по реальным котировкам.
                        s.bets()));
            }
        }
        return all;
    }

    /** Динамика ROI одного рынка по запускам расчёта — линия на графике. */
    @GetMapping("/stats/roi/history")
    public List<java.math.BigDecimal> roiHistory(@RequestParam String league,
                                                 @RequestParam String method,
                                                 @RequestParam(defaultValue = "TOTAL") String market,
                                                 @RequestParam(defaultValue = "OVER") String side,
                                                 @RequestParam(defaultValue = "5.50") String line,
                                                 @RequestParam(defaultValue = "20") int depth) {
        return marketStatRepo.roiHistory(league, method, market, side, new java.math.BigDecimal(line), depth);
    }

    @GetMapping("/predictions")
    public List<PredictionDto> predictions(
            @RequestParam(required = false) String league,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "30") int limit) {
        LocalDate fromD = from == null ? LocalDate.now() : from;
        LocalDate toD = to == null ? LocalDate.now().plusDays(7) : to;
        List<PredictionDto> all = predictionRepo.findBetween(fromD, toD).stream()
                .map(PredictionDto::of)
                .toList();
        if (league != null && !league.isBlank()) {
            all = all.stream().filter(p -> league.equals(p.league())).toList();
        }
        return all.stream().limit(limit).toList();
    }

    @GetMapping("/runs")
    public List<CalcRunDto> runs() {
        return calcRunRepo.findTop20ByOrderByIdDesc().stream().map(CalcRunDto::of).toList();
    }

    @GetMapping("/summary")
    public SummaryDto summary() {
        List<Game> all = gameRepo.findAll();
        long finished = all.stream().filter(Game::isFinal).count();
        List<CalcRun> runs = calcRunRepo.findTop20ByOrderByIdDesc();
        CalcRun last = runs.isEmpty() ? null : runs.get(0);
        return new SummaryDto(all.size(), finished, all.size() - finished,
                teamRepo.count(), leagueRepo.count(), predictionRepo.count(),
                last == null ? null : last.getId(),
                last == null || last.getFinishedAt() == null ? null : last.getFinishedAt().toString());
    }
}
