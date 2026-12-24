package ru.hockey.stats.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.calc.RoiCalculator;
import ru.hockey.stats.calc.TotalPredictor;
import ru.hockey.stats.feed.BetCityLiveFeedService;
import ru.hockey.stats.feed.Line4BetService;
import ru.hockey.stats.feed.MarathonBasketballFeedService;
import ru.hockey.stats.feed.MarathonLiveFeedService;
import ru.hockey.stats.feed.NbaFeedService;
import ru.hockey.stats.feed.NhlFeedService;
import ru.hockey.stats.feed.ReserveFeedService;
import ru.hockey.stats.web.dto.Dtos.MessageDto;
import ru.hockey.stats.web.dto.Dtos.SyncResultDto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Единое обновление: скачивает NHL за неделю и сезон, импортирует старую БД (если настроена),
 * пересчитывает ROI по всем лигам и собирает прогнозы.
 *
 * Одна кнопка «Обновить» вверху приложения вызывает именно этот сервис.
 * Данные сохраняются в БД — при каждом запуске скачиваются только новые/обновлённые матчи,
 * старые не удаляются.
 */
@Service
public class SyncService {

    private static final Logger log = LoggerFactory.getLogger(SyncService.class);
    private static final List<String> ALL_LEAGUES = List.of("NHL", "KHL", "AHL", "VHL", "SHL", "LIIGA", "DEL", "CZE", "NLA", "KAZ");

    /** Лиги НБА: считаются своим калькулятором стратегий, ROI по ним идёт отдельно. */
    private static final List<String> NBA_LEAGUES = List.of("NBA");

    private final NhlFeedService nhlFeed;
    private final NbaFeedService nbaFeed;
    private final OldDataImporter oldImporter;
    private final RoiCalculator roiCalculator;
    private final Line4BetService line4bet;
    private final MarathonLiveFeedService marathon;
    private final BetCityLiveFeedService betCity;
    private final MarathonBasketballFeedService basketball;
    private final ReserveFeedService reserve;

    /**
     * За сколько последних дней при обновлении подтягивать букмекерскую линию.
     * Заставает матчи, сыгранные после прошлого запуска: их линия фиксируется до расчёта,
     * и статистика считается по реальной цене, а не по синтетической.
     */
    @Value("${feed.line4bet.sync-days:7}")
    private int lineSyncDays = 7;

    /** false — обновление не трогает архив линий (например архив недоступен). */
    @Value("${feed.line4bet.sync-odds:true}")
    private boolean syncOdds = true;

    /** false — обновление не трогает Marathon live-линию. */
    @Value("${feed.marathon.enabled:true}")
    private boolean syncMarathon = true;

    /** false — обновление не трогает BetCity live-линию. */
    @Value("${feed.betcity.enabled:true}")
    private boolean syncBetCity = true;

    /** false — обновление не трогает баскетбольную линию Marathon. */
    @Value("${feed.marathon-basketball.enabled:true}")
    private boolean syncBasketball = true;

    public SyncService(NhlFeedService nhlFeed, NbaFeedService nbaFeed, OldDataImporter oldImporter,
                       RoiCalculator roiCalculator, Line4BetService line4bet,
                       MarathonLiveFeedService marathon, BetCityLiveFeedService betCity,
                       MarathonBasketballFeedService basketball, ReserveFeedService reserve) {
        this.nhlFeed = nhlFeed;
        this.nbaFeed = nbaFeed;
        this.oldImporter = oldImporter;
        this.roiCalculator = roiCalculator;
        this.line4bet = line4bet;
        this.marathon = marathon;
        this.betCity = betCity;
        this.basketball = basketball;
        this.reserve = reserve;
    }

    /**
     * Полное обновление: NHL → старая БД → расчёт → прогнозы.
     *
     * Транзакции здесь нет намеренно: загрузка сезона — это десятки сетевых запросов на
     * минуты, и общая транзакция держала бы соединение с MySQL всё это время. Каждый шаг
     * (фид, импорт, расчёт) управляет своей транзакцией сам.
     *
     * @param weekDate  дата любой недели NHL (загрузит все матчи этой недели)
     * @param seasonYear год старта сезона (2025 → 2025/2026, загрузит сезон целиком)
     * @param importOld  true — перенести данные из старой БД
     * @param calcAll    true — пересчитать ROI и собрать прогнозы
     */
    public MessageDto fullSync(String weekDate, String seasonYear, boolean importOld, boolean calcAll) {
        List<String> steps = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        // 1. NHL API
        try {
            if (weekDate != null && !weekDate.isBlank()) {
                LocalDate date = LocalDate.parse(weekDate);
                var r = nhlFeed.syncWeek(date);
                steps.add("NHL неделя: " + r.created() + " новых, " + r.updated() + " обновлено");
                if (!r.errors().isEmpty()) errors.add("NHL неделя: " + String.join(", ", r.errors()));
            }
            if (seasonYear != null && !seasonYear.isBlank()) {
                int year = Integer.parseInt(seasonYear);
                var r = nhlFeed.syncSeason(year);
                steps.add("NHL сезон: " + r.created() + " новых, " + r.updated() + " обновлено");
                if (!r.errors().isEmpty()) errors.add("NHL сезон: " + String.join(", ", r.errors()));
            }
        } catch (Exception e) {
            errors.add("NHL: " + e.getMessage());
        }

        // 2. Старая БД
        if (importOld) {
            try {
                if (oldImporter.isConfigured()) {
                    var r = oldImporter.importFromOld();
                    steps.add("Старая БД: " + r.created() + " новых, " + r.updated() + " обновлено");
                    if (r.errors() > 0) errors.add("Старая БД: " + r.errors() + " ошибок");
                } else {
                    steps.add("Старая БД: не настроена (пропущено)");
                }
            } catch (Exception e) {
                errors.add("Старая БД: " + e.getMessage());
            }
        }

        // 3. Букмекерская линия за последние дни: фиксируем котировки ДО расчёта,
        //    чтобы статистика играли по реальной линии, а не по синтетике.
        if (syncOdds) {
            try {
                var r = line4bet.captureRecent(lineSyncDays);
                steps.add("Линия БК (" + String.join("+", line4bet.bookmakerList()) + "): дат " + r.days()
                        + ", матчей сопоставлено " + r.matched() + ", котировок " + r.lines());
            } catch (Exception e) {
                errors.add("Линия БК: " + e.getMessage());
            }
        }

        // 3.5 Marathon live-линия: реальные коэффициенты на будущие матчи
        if (syncMarathon) {
            try {
                var r = marathon.refresh();
                steps.add("Marathon live: " + r.describe());
                // Пустая линия Marathon означает, что источник снова перестроился:
                // смотрим, отдаёт ли линию хоть один резерв (Фонбет, Бетсити, Лига Ставок).
                if (r.totalEvents() == 0) {
                    steps.add("Резервы: " + reserve.describe());
                }
            } catch (Exception e) {
                errors.add("Marathon live: " + e.getMessage());
            }
        }

        // 3.55 BetCity live-линия: прямой JSON API (ad.betcity.ru) — исход, двойной
        //      шанс, фора и тотал на будущие матчи. Идёт после Marathon, чтобы
        //      котировки легли на уже заведённые матчи (матчи создаёт Marathon).
        if (syncBetCity) {
            try {
                var r = betCity.refresh();
                steps.add("BetCity live: " + r.describe());
            } catch (Exception e) {
                errors.add("BetCity live: " + e.getMessage());
            }
        }

        // 3.6 Баскетбол: матчи и линии Marathon (Бундеслига, ACB, Евролига и др.).
        // ESPN этих лиг не отдаёт, а архив line4bet хранит только котировки без расписания,
        // поэтому расписание и результаты берутся прямо из линии.
        if (syncBasketball) {
            try {
                var r = basketball.sync();
                steps.add("Баскетбол Marathon: " + r.message());
            } catch (Exception e) {
                errors.add("Баскетбол Marathon: " + e.getMessage());
            }
        }

        // 4. Расчёт и прогнозы
        if (calcAll) {
            try {
                int totalRuns = 0;
                for (String code : ALL_LEAGUES) {
                    try {
                        roiCalculator.recalculate(code);
                        totalRuns++;
                    } catch (Exception e) {
                        log.warn("Расчёт {}: {}", code, e.getMessage());
                    }
                }
                steps.add("Расчёт: " + totalRuns + " лиг");
            } catch (Exception e) {
                errors.add("Расчёт: " + e.getMessage());
            }
        }

        String msg = String.join("\n", steps);
        if (!errors.isEmpty()) msg += "\n" + String.join("\n", errors);
        return new MessageDto(msg);
    }

    /** Статус: сколько всего матчей и прогнозов в базе. */
    public StatusDto status() {
        return new StatusDto(
                TotalPredictor.METHODS,
                ALL_LEAGUES,
                oldImporter.isConfigured());
    }

    public record StatusDto(List<String> methods, List<String> leagues, boolean oldDbAvailable) {
    }
}
