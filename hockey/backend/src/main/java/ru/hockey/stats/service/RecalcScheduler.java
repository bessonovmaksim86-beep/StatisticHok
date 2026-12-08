package ru.hockey.stats.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.feed.NhlFeedService;
import ru.hockey.stats.repo.LeagueRepository;

import java.time.LocalDate;
import java.util.List;

/**
 * Фоновые задачи: подтянуть свежие результаты NHL и пересчитать статистику.
 *
 * В исходном проекте расчёт запускался только кнопкой в окне JavaFX и занимал десятки
 * минут; здесь он идёт по расписанию и за секунды, потому что данные уже в памяти.
 */
@Component
public class RecalcScheduler {

    private static final Logger log = LoggerFactory.getLogger(RecalcScheduler.class);

    private final NhlFeedService nhlFeed;
    private final PredictionService predictionService;
    private final LeagueRepository leagueRepo;

    @Value("${scheduler.enabled:true}")
    private boolean enabled;

    public RecalcScheduler(NhlFeedService nhlFeed, PredictionService predictionService,
                           LeagueRepository leagueRepo) {
        this.nhlFeed = nhlFeed;
        this.predictionService = predictionService;
        this.leagueRepo = leagueRepo;
    }

    /** Каждое утро: догрузить неделю NHL и пересчитать все лиги с данными. */
    @Scheduled(cron = "${scheduler.recalc-cron:0 30 4 * * *}")
    public void daily() {
        if (!enabled) {
            return;
        }
        log.info("Плановый пересчёт: старт");
        try {
            if (nhlFeed.isEnabled()) {
                nhlFeed.syncWeek(LocalDate.now().minusDays(3));
            }
        } catch (Exception e) {
            log.warn("Синхронизация NHL не удалась: {}", e.getMessage());
        }
        for (String code : leagueCodesWithData()) {
            try {
                var r = predictionService.run(code);
                log.info("Лига {}: ставок {}", code, r.predictions());
            } catch (Exception e) {
                log.warn("Пересчёт {} не удался: {}", code, e.getMessage());
            }
        }
    }

    private List<String> leagueCodesWithData() {
        return leagueRepo.findAll().stream().map(League::getCode).toList();
    }
}
