package ru.hockey.stats.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.calc.MarketLabels;
import ru.hockey.stats.calc.RoiCalculator;
import ru.hockey.stats.domain.CalcRun;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.MarketStat;
import ru.hockey.stats.domain.Prediction;
import ru.hockey.stats.repo.CalcRunRepository;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.MarketStatRepository;
import ru.hockey.stats.repo.PredictionRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Прогнозы на ближайшие матчи по последней статистике рынков.
 *
 * Замена prognoz() из StaticsBase: там отбор шёл по порогам min_matches=80 и min_ROI=10
 * прямо в GUI-методе, здесь пороги вынесены в константы и применяются к market_stat.
 */
@Service
public class PredictionService {

    private static final Logger log = LoggerFactory.getLogger(PredictionService.class);

    private static final int MIN_SAMPLES = 20;
    private static final double MIN_HIT_RATE = 55d;
    private static final BigDecimal MIN_ROI = BigDecimal.ZERO;
    private static final int MAX_PER_GAME = 12;

    private final RoiCalculator roiCalculator;
    private final GameRepository gameRepo;
    private final MarketStatRepository marketStatRepo;
    private final PredictionRepository predictionRepo;
    private final CalcRunRepository calcRunRepo;
    private final SelectionService selectionService;

    public PredictionService(RoiCalculator roiCalculator, GameRepository gameRepo,
                             MarketStatRepository marketStatRepo,
                             PredictionRepository predictionRepo,
                             CalcRunRepository calcRunRepo,
                             SelectionService selectionService) {
        this.roiCalculator = roiCalculator;
        this.gameRepo = gameRepo;
        this.marketStatRepo = marketStatRepo;
        this.predictionRepo = predictionRepo;
        this.calcRunRepo = calcRunRepo;
        this.selectionService = selectionService;
    }

    public record ForecastResult(List<Long> calcRunIds, int upcoming, int predictions, List<String> errors) {
    }

    /**
     * Полный цикл: пересчёт ROI, затем отбор рынков и запись прогнозов на будущие матчи.
     */
    @Transactional
    public ForecastResult run(String leagueCode) {
        List<CalcRun> runs = roiCalculator.recalculate(leagueCode);
        if (runs.isEmpty()) {
            return new ForecastResult(List.of(), 0, 0,
                    List.of("Недостаточно данных для расчёта по лиге " + leagueCode));
        }
        Map<String, CalcRun> runsByMethod = runs.stream()
                .collect(Collectors.toMap(CalcRun::getMethod, r -> r));

        List<Game> upcoming = gameRepo.findUpcoming(leagueCode, LocalDate.now().minusDays(1));
        if (upcoming.isEmpty()) {
            return new ForecastResult(ids(runs), 0, 0, List.of("Нет ближайших матчей"));
        }

        predictionRepo.deleteForGames(upcoming.stream().map(Game::getId).toList());

        // Отметки «в подбор» из статистики рынков: если чемпионат отмечен хоть частично,
        // в прогнозы идут только отмеченные ставки. Пустой список отметок — годятся все.
        SelectionService.Selection selection = selectionService.selection(leagueCode);

        // Статистика рынков и свежий сезон одинаковы для всех матчей лиги: запрашиваем
        // их по разу на метод. Иначе прогноз NHL (760 матчей × 28 методов) упирается
        // в десятки тысяч одинаковых запросов и занимает часы.
        Map<String, String> seasonByMethod = new HashMap<>();
        Map<String, List<MarketStat>> statsByMethod = new HashMap<>();

        List<Prediction> all = new ArrayList<>();
        for (Game game : upcoming) {
            for (String method : runsByMethod.keySet()) {
                all.addAll(buildFor(game, leagueCode, method, runsByMethod.get(method), selection,
                        seasonByMethod, statsByMethod));
            }
        }
        predictionRepo.saveAll(all);
        log.info("Лига {}: матчей в прогнозе {}, ставок {}", leagueCode, upcoming.size(), all.size());
        return new ForecastResult(ids(runs), upcoming.size(), all.size(), List.of());
    }

    private List<Long> ids(List<CalcRun> runs) {
        return runs.stream().map(CalcRun::getId).toList();
    }

    private List<Prediction> buildFor(Game game, String leagueCode, String method, CalcRun run,
                                      SelectionService.Selection selection,
                                      Map<String, String> seasonByMethod,
                                      Map<String, List<MarketStat>> statsByMethod) {
        List<Prediction> result = new ArrayList<>();
        // Прогноз строится на самом свежем сезоне: закономерность прошлого сезона уже
        // учтена в динамике, а ставки делаются на матчи текущего.
        String season = seasonByMethod.get(method);
        if (season == null) {
            season = marketStatRepo.findLatestSeasons(leagueCode, method).stream()
                    .findFirst().orElse("");
            seasonByMethod.put(method, season);
        }
        List<MarketStat> stats = statsByMethod.get(method);
        if (stats == null) {
            stats = marketStatRepo.findLatestFor(leagueCode, method, season);
            statsByMethod.put(method, stats);
        }
        for (MarketStat stat : stats) {
            if (!selection.allows(method, stat.getMarket(), stat.getSide(),
                    stat.getLine(), stat.getTeamRef())) {
                continue;
            }
            if (stat.samples() < MIN_SAMPLES) {
                continue;
            }
            if (stat.getRoi().compareTo(MIN_ROI) < 0 || stat.hitRate() < MIN_HIT_RATE) {
                continue;
            }
            Prediction pred = new Prediction();
            pred.setCalcRun(run);
            pred.setGame(game);
            pred.setMethod(method);
            pred.setMarket(stat.getMarket());
            pred.setSide(stat.getSide());
            pred.setLine(stat.getLine());
            pred.setHitRate(BigDecimal.valueOf(stat.hitRate()).setScale(2, RoundingMode.HALF_UP));
            pred.setRoi(stat.getRoi());
            pred.setSamples(stat.samples());
            pred.setMaxStreak(stat.getMaxStreak());
            pred.setNote(describe(stat));
            result.add(pred);
        }
        result.sort((a, b) -> b.getRoi().compareTo(a.getRoi()));
        return result.size() > MAX_PER_GAME ? new ArrayList<>(result.subList(0, MAX_PER_GAME)) : result;
    }

    private String describe(MarketStat stat) {
        return MarketLabels.label(stat.getMarket(), stat.getSide(), stat.getLine(), stat.getTeamRef());
    }
}
