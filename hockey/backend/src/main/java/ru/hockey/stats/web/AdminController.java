package ru.hockey.stats.web;

import jakarta.validation.constraints.NotBlank;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.hockey.stats.calc.RoiCalculator;
import ru.hockey.stats.domain.CalcRun;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.feed.BetCityLiveFeedService;
import ru.hockey.stats.feed.Line4BetService;
import ru.hockey.stats.feed.MarathonLiveFeedService;
import ru.hockey.stats.feed.NhlFeedService;
import ru.hockey.stats.feed.ReserveFeedService;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.OddsLineRepository;
import ru.hockey.stats.service.DirectoryService;
import ru.hockey.stats.service.ImportService;
import ru.hockey.stats.service.OldDataImporter;
import ru.hockey.stats.service.PickService;
import ru.hockey.stats.service.PredictionService;
import ru.hockey.stats.service.SyncService;
import ru.hockey.stats.web.dto.Dtos.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Эндпоинты управления: импорт, синхронизация с NHL, запуск расчёта и прогнозов.
 */
@RestController
@RequestMapping("/api/admin")
@CrossOrigin(origins = {"http://localhost:5173", "http://127.0.0.1:5173"})
public class AdminController {

    private final ImportService importService;
    private final NhlFeedService nhlFeed;
    private final RoiCalculator roiCalculator;
    private final PredictionService predictionService;
    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;
    private final DirectoryService directory;
    private final OldDataImporter oldImporter;
    private final SyncService syncService;
    private final PickService pickService;
    private final Line4BetService line4bet;
    private final MarathonLiveFeedService marathon;
    private final BetCityLiveFeedService betCity;
    private final ReserveFeedService reserve;

    public AdminController(ImportService importService, NhlFeedService nhlFeed,
                           RoiCalculator roiCalculator, PredictionService predictionService,
                           GameRepository gameRepo, OddsLineRepository oddsRepo,
                           DirectoryService directory, OldDataImporter oldImporter,
                           SyncService syncService, PickService pickService,
                           Line4BetService line4bet, MarathonLiveFeedService marathon,
                           BetCityLiveFeedService betCity, ReserveFeedService reserve) {
        this.importService = importService;
        this.nhlFeed = nhlFeed;
        this.roiCalculator = roiCalculator;
        this.predictionService = predictionService;
        this.gameRepo = gameRepo;
        this.oddsRepo = oddsRepo;
        this.directory = directory;
        this.oldImporter = oldImporter;
        this.syncService = syncService;
        this.pickService = pickService;
        this.line4bet = line4bet;
        this.marathon = marathon;
        this.betCity = betCity;
        this.reserve = reserve;
    }

    public record TextRequest(@NotBlank String text, String league, String leagueName, String country) {
    }

    public record OddsRequest(String market, String side, BigDecimal line, BigDecimal coef, String teamRef) {
    }

    /** Предпросмотр разбора текста до записи в базу. */
    @PostMapping("/import/preview")
    public PreviewDto preview(@RequestBody TextRequest request) {
        var outcome = importService.preview(request.text());
        List<String> parsed = outcome.matches().stream()
                .map(m -> m.date() + "  " + m.home() + " - " + m.away() + "  "
                        + m.totalHome() + ":" + m.totalAway()
                        + (m.hasPeriods() ? "  по периодам" : ""))
                .toList();
        return new PreviewDto(outcome.matches().size(), parsed, outcome.errors());
    }

    /** Запись разобранных матчей. */
    @PostMapping("/import/text")
    public ImportResultDto importText(@RequestBody TextRequest request) {
        String league = request.league() == null || request.league().isBlank() ? "KHL" : request.league();
        var r = importService.commit(league, request.leagueName(), request.country(), request.text());
        return new ImportResultDto(r.created(), r.updated(), r.unchanged(), r.errors());
    }

    /** Синхронизация недели из NHL API. */
    @PostMapping("/feed/nhl/week")
    public ResponseEntity<SyncResultDto> syncNhlWeek(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        var r = nhlFeed.syncWeek(date);
        return ResponseEntity.ok(new SyncResultDto(r.created(), r.updated(), r.skipped(), r.errors()));
    }

    /** Загрузка сезона NHL целиком (осенний год сезона: 2025 → 2025/2026). */
    @PostMapping("/feed/nhl/season")
    public ResponseEntity<SyncResultDto> syncNhlSeason(@RequestParam int seasonStartYear) {
        var r = nhlFeed.syncSeason(seasonStartYear);
        return ResponseEntity.ok(new SyncResultDto(r.created(), r.updated(), r.skipped(), r.errors()));
    }

    /** Ручной ввод коэффициентов на матч. */
    @PostMapping("/games/{gameId}/odds")
    public MessageDto saveOdds(@PathVariable Long gameId, @RequestBody List<OddsRequest> lines) {
        var game = gameRepo.findById(gameId)
                .orElseThrow(() -> new IllegalArgumentException("Матч " + gameId + " не найден"));
        List<OddsLine> entities = lines.stream()
                .filter(l -> l.market() != null && l.side() != null && l.line() != null && l.coef() != null)
                .map(l -> new OddsLine(game, "MANUAL", l.market(), l.side(), l.line(), l.coef(), l.teamRef()))
                .toList();
        oddsRepo.saveAll(entities);
        return new MessageDto("сохранено линий: " + entities.size());
    }

    /** Пересчёт ROI по всем методам. */
    @PostMapping("/calc")
    public List<CalcRunDto> calc(@RequestParam String league) {
        return roiCalculator.recalculate(league).stream().map(CalcRunDto::of).toList();
    }

    /** Пересчёт + прогнозы на ближайшие матчи. */
    @PostMapping("/forecast")
    public ForecastDto forecast(@RequestParam String league) {
        var r = predictionService.run(league);
        return new ForecastDto(r.calcRunIds(), r.upcoming(), r.predictions(), r.errors());
    }

    /** Создание лиги вручную (например КХЛ, пока фид недоступен). */
    @PostMapping("/leagues")
    public LeagueDto createLeague(@RequestParam String code,
                                  @RequestParam String name,
                                  @RequestParam(defaultValue = "") String country) {
        return LeagueDto.of(directory.findOrCreateLeague(code, name, country, "MANUAL"));
    }

    /** Перенести матчи из старой таблицы new_table (дамп Dump20260115). */
    @PostMapping("/import/old-db")
    public MessageDto importOld(@RequestParam(defaultValue = "true") boolean recalc) {
        if (!oldImporter.isConfigured()) {
            return new MessageDto("Старая база не настроена: import.old.url");
        }
        var r = oldImporter.importFromOld();
        String msg = "импорт: создано " + r.created() + ", обновлено " + r.updated()
                + ", пропущено " + r.skipped() + ", ошибок " + r.errors();
        if (recalc) {
            // Пересчитаем по всем имеющимся лигам.
            for (String code : List.of("NHL", "KHL", "AHL", "VHL", "SHL", "LIIGA", "DEL", "CZE", "NLA", "KAZ")) {
                try {
                    roiCalculator.recalculate(code);
                } catch (Exception e) {
                    msg += "\n  " + code + ": " + e.getMessage();
                }
            }
        }
        return new MessageDto(msg);
    }

    /**
     * Одна кнопка «Обновить» вверху интерфейса: NHL API + старая БД + пересчёт ROI
     * по всем лигам. Данные сохраняются в hockey_stats, повторный запуск докачивает
     * только новые/обновлённые матчи.
     */
    @PostMapping("/sync")
    public MessageDto sync(@RequestParam(required = false) String weekDate,
                           @RequestParam(required = false) String seasonYear,
                           @RequestParam(defaultValue = "true") boolean importOld,
                           @RequestParam(defaultValue = "true") boolean calcAll) {
        return syncService.fullSync(weekDate, seasonYear, importOld, calcAll);
    }

    /**
     * Реальные букмекерские линии из архива line4bet.ru за диапазон дат.
     *
     * Котировки кладутся в odds_line, после чего ROI и подбор ставок считаются по-настоящему:
     * берётся наименьший коэффициент, а рынок без котировки из анализа выпадает.
     * Диапазон лучше брать по сезону — каждая дата это один запрос к архиву.
     */
    @PostMapping("/feed/line4bet")
    public MessageDto feedLine4Bet(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(defaultValue = "true") boolean recalc,
                                   @RequestParam(required = false) List<String> bookmakers) {
        if (from.isAfter(to)) {
            return new MessageDto("Дата «с» позже даты «по»");
        }
        // Архив отдаёт по Hockey до 60 матчей в день; месяц — это ~30 запросов,
        // поэтому верхняя граница диапазона защищает от случайной закачки за 5 лет.
        if (from.plusYears(2).isBefore(to)) {
            return new MessageDto("Слишком большой диапазон: берите не больше двух сезонов за раз");
        }
        // Конторы можно сузить одним запросом (например только Marathon), по умолчанию —
        // все три из настройки.
        List<String> bks = (bookmakers == null || bookmakers.isEmpty())
                ? line4bet.bookmakerList() : bookmakers;
        var r = line4bet.importRange(from, to, bks);
        String msg = "архив line4bet (" + String.join("+", bks) + "): " + r.describe();
        if (recalc && r.lines() > 0) {
            for (String code : List.of("NHL", "KHL", "AHL", "VHL", "SHL", "LIIGA", "DEL", "CZE", "NLA", "KAZ")) {
                try {
                    roiCalculator.recalculate(code);
                } catch (Exception e) {
                    msg += "\n  " + code + ": " + e.getMessage();
                }
            }
            msg += "\n  ROI пересчитан по реальным коэффициентам";
        }
        return new MessageDto(msg);
    }

    /**
     * Загрузить реальные коэффициенты Marathon из JSON API линии.
     *
     * Скачивает /eag/event-line/api/v1/sports/by-slug/all-tournaments/prematch,
     * сопоставляет матчи в базе по паре команд + дате (МСК→UTC), записывает в
     * odds_line котировки: MATCH_RESULT, TOTAL, HANDICAP (.5), TEAM_TOTAL.
     * Для сопоставленных матчей дополнительно скачиваются полные рынки событий.
     *
     * После загрузки подбор ставок начнёт показывать реальные коэффициенты
     * (при включённой настройке feed.odds.require-real-picks).
     */
    @PostMapping("/feed/marathon")
    public MessageDto feedMarathon(@RequestParam(defaultValue = "true") boolean recalc) {
        var r = marathon.refresh();
        String msg = "Marathon live: " + r.describe();
        if (recalc && r.totalLines() > 0) {
            for (String code : List.of("NHL", "KHL", "AHL", "VHL", "SHL", "LIIGA", "DEL", "CZE", "NLA", "KAZ")) {
                try {
                    roiCalculator.recalculate(code);
                } catch (Exception e) {
                    msg += "\n  " + code + ": " + e.getMessage();
                }
            }
            msg += "\n  ROI пересчитан по реальным коэффициентам Marathon";
        }
        return new MessageDto(msg);
    }

    /**
     * Загрузить реальные коэффициенты BetCity из JSON API линии (ad.betcity.ru).
     *
     * Один запрос отдаёт всю прематч-линию хоккея (~220 матчей): исход, двойной
     * шанс, фору и тотал. Сопоставление с матчами базы — по паре команд и времени
     * начала. Индивидуальные тоталы и «обе забьют» в линии BetCity отсутствуют —
     * они по-прежнему берутся из архива line4bet.
     */
    @PostMapping("/feed/betcity")
    public MessageDto feedBetCity(@RequestParam(defaultValue = "true") boolean recalc) {
        var r = betCity.refresh();
        String msg = "BetCity live: " + r.describe();
        if (recalc && r.totalLines() > 0) {
            for (String code : List.of("NHL", "KHL", "AHL", "VHL", "SHL", "LIIGA", "DEL", "CZE", "NLA", "KAZ")) {
                try {
                    roiCalculator.recalculate(code);
                } catch (Exception e) {
                    msg += "\n  " + code + ": " + e.getMessage();
                }
            }
            msg += "\n  ROI пересчитан по реальным коэффициентам BetCity";
        }
        return new MessageDto(msg);
    }

    /**
     * Проверить резервные источники будущих матчей: Фонбет, Бетсити и «Лига Ставок».
     *
     * Возвращает по строке на каждый настроенный адрес: доступен ли источник и чем
     * закрыт, если нет (JavaScript, антибот, отсутствие линии). Используется, когда
     * Marathon не вернул линию, чтобы понять, появился ли у резервов машиночитаемый
     * доступ, не включая их в код.
     */
    @PostMapping("/feed/reserve")
    public MessageDto feedReserve() {
        var statuses = reserve.probe();
        if (statuses.isEmpty()) {
            return new MessageDto("Резервы не настроены: feed.reserve.*");
        }
        StringBuilder sb = new StringBuilder();
        for (var s : statuses) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(s.provider()).append(' ').append(s.url()).append(" — ")
                    .append(s.available() ? "доступен" : "закрыт").append(": ").append(s.detail());
        }
        return new MessageDto(sb.toString());
    }
}
