package ru.hockey.stats.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ru.hockey.stats.calc.NbaStrategyService;
import ru.hockey.stats.calc.NbaStrategies;
import ru.hockey.stats.feed.MarathonBasketballFeedService;
import ru.hockey.stats.feed.NbaFeedService;

import java.time.LocalDate;
import java.util.List;

/**
 * Вкладка «НБА»: статистика стратегий, сигналы на будущие матчи и загрузка данных.
 *
 * <p>Матчи берутся из ESPN (публичный API, без ключа), реальные коэффициенты — из архива
 * line4bet (вид спорта «basketball»), как и в хоккее. Поэтому ROI по стратегиям считается
 * по той цене, которая реально была на сайте до старта матча.
 */
@RestController
@RequestMapping("/api/nba")
@Transactional(readOnly = true)
@CrossOrigin(origins = {"http://localhost:5173", "http://127.0.0.1:5173"})
public class NbaController {

    private static final Logger log = LoggerFactory.getLogger(NbaController.class);

    /** Код лиги НБА в базе — совпадает с {@link NbaFeedService#LEAGUE_CODE}. */
    private static final String LEAGUE = "NBA";

    private final NbaStrategyService strategies;
    private final NbaFeedService feed;
    private final MarathonBasketballFeedService basketball;

    public NbaController(NbaStrategyService strategies, NbaFeedService feed,
                         MarathonBasketballFeedService basketball) {
        this.strategies = strategies;
        this.feed = feed;
        this.basketball = basketball;
    }

    /**
     * Код лиги из запроса. По умолчанию НБА: старый интерфейс обращался к эндпоинтам
     * без параметра, и такие запросы должны продолжать работать.
     */
    private static String league(String code) {
        return code == null || code.isBlank() ? LEAGUE : code;
    }

    /** Список стратегий — для построения фильтров в интерфейсе. */
    @GetMapping("/strategies")
    public List<String> strategyNames() {
        return NbaStrategies.STRATEGIES;
    }

    /**
     * Итоги стратегий, сведённые по выбранным сезонам, отсортированные по ROI.
     *
     * @param seasons сколько последних сезонов (0 — все доступные)
     * @param league  код баскетбольной лиги; по умолчанию НБА
     */
    @GetMapping("/stats")
    public List<NbaStrategyService.StrategyStat> stats(
            @RequestParam(defaultValue = "2") int seasons,
            @RequestParam(required = false) String league) {
        return strategies.ranked(league(league), Math.max(seasons, 0));
    }

    /** Те же итоги по отдельным сезонам: видно, держится ли стратегия год к году. */
    @GetMapping("/stats/by-season")
    public List<NbaStrategyService.StrategyStat> statsBySeason(
            @RequestParam(defaultValue = "3") int seasons,
            @RequestParam(required = false) String league) {
        return strategies.simulate(league(league), Math.max(seasons, 0));
    }

    /** Сезоны, по которым есть статистика. */
    @GetMapping("/seasons")
    public List<String> seasons(@RequestParam(required = false) String league) {
        return strategies.seasons(league(league));
    }

    /** Сигналы стратегий на ближайшие матчи. */
    @GetMapping("/signals")
    public List<NbaStrategyService.GameSignals> signals(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) String league) {
        return strategies.upcomingSignals(league(league),
                from == null ? LocalDate.now() : from,
                to == null ? LocalDate.now().plusDays(10) : to,
                Math.min(Math.max(limit, 1), 500));
    }

    /**
     * Загрузка линий баскетбольных лиг Marathon (Бундеслига, ACB, Евролига и др.) вместе
     * с расписанием: ESPN эти лиги не отдаёт, а архив line4bet хранит только котировки.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @PostMapping("/basketball/sync")
    public String syncBasketball() {
        var r = basketball.sync();
        strategies.invalidate();
        return r.message() + "\nСтатистика пересчитана";
    }

    /** Лиги, которые заводит баскетбольный фид Marathon. */
    @GetMapping("/basketball/leagues")
    public List<MarathonBasketballFeedService.LeagueDef> basketballLeagues() {
        return MarathonBasketballFeedService.knownLeagues();
    }

    /**
     * Загрузка матчей НБА: неделя вокруг даты и сезон целиком.
     *
     * @param seasonYear год старта сезона (2026 → сезон 2026/2027)
     */
    /**
     * Загрузка идёт минутами и пишет в базу по одному матчу. Внешней транзакции здесь
     * быть не должно: класс помечен {@code readOnly = true}, и фид, присоединившись к
     * такой транзакции, получил бы read-only соединение и не смог бы ничего записать.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @PostMapping("/sync")
    public String sync(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer seasonYear,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "true") boolean recalc) {
        StringBuilder sb = new StringBuilder();
        try {
            if (seasonYear != null) {
                // Заканчиваем загрузку сегодня: закрытый сезон иначе тянул бы месяцы
                // пустых дней после финала, а текущий — до конца июня вперёд.
                var r = feed.syncSeason(seasonYear, to == null ? LocalDate.now() : to);
                sb.append("Сезон: ").append(r.describe());
            } else {
                var r = feed.syncWeek(date == null ? LocalDate.now() : date);
                sb.append("Неделя: ").append(r.describe());
            }
        } catch (Exception e) {
            log.warn("НБА-синхронизация не удалась", e);
            sb.append("\nОшибка матчей: ").append(e.getMessage());
        }
        if (recalc) {
            strategies.invalidate();
            sb.append("\nСтатистика пересчитана");
        }
        return sb.toString();
    }

    /** Загрузка реальных коэффициентов НБА из архива line4bet за диапазон дат. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @PostMapping("/odds")
    public String odds(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "true") boolean recalc) {
        try {
            var r = feed.loadOdds(from, to);
            strategies.invalidate();
            return "Линии: " + r + (recalc ? ", статистика пересчитана" : "");
        } catch (Exception e) {
            log.warn("Загрузка линий НБА не удалась", e);
            return "Ошибка линий: " + e.getMessage();
        }
    }
}