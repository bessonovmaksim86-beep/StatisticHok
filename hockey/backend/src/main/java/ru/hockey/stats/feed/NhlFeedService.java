package ru.hockey.stats.feed;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.Team;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.service.DirectoryService;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Загрузка матчей NHL из открытого API.
 *
 * Эндпоинт /schedule/{date} отдаёт сразу неделю (массив gameWeek), поэтому историю
 * по сезону тянем по неделям, а не по дням: ~26 запросов вместо 180.
 */
@Service
public class NhlFeedService {

    private static final Logger log = LoggerFactory.getLogger(NhlFeedService.class);
    private static final String LEAGUE_CODE = "NHL";

    /** Клубные турниры NHL: 2 — регулярный чемпионат, 3 — плей-офф. */
    private static final Set<Integer> CLUB_GAME_TYPES = Set.of(2, 3);

    private final HttpClientFeed http;
    private final DirectoryService directory;
    private final GameRepository gameRepo;
    /** Транзакция на матч: @Transactional на private-вызове из syncWeek не работает (self-invocation). */
    private final TransactionTemplate tx;

    @Value("${feed.nhl.enabled:true}")
    private boolean enabled;

    /** Пауза между запросами, чтобы не упереться в rate limit. */
    @Value("${feed.nhl.delay-ms:150}")
    private long delayMs;

    public NhlFeedService(HttpClientFeed http, DirectoryService directory, GameRepository gameRepo,
                          PlatformTransactionManager txManager) {
        this.http = http;
        this.directory = directory;
        this.gameRepo = gameRepo;
        this.tx = new TransactionTemplate(txManager);
    }

    public record SyncResult(int created, int updated, int skipped, List<String> errors) {
        public String describe() {
            return "новых " + created + ", обновлено " + updated + ", без изменений " + skipped
                    + (errors.isEmpty() ? "" : ", ошибок " + errors.size());
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Синхронизация недели, содержащей {@code date}.
     */
    public SyncResult syncWeek(LocalDate date) {
        if (!enabled) {
            return new SyncResult(0, 0, 0, List.of("NHL-фид отключён"));
        }
        List<String> errors = new ArrayList<>();
        int[] counters = new int[3];
        JsonNode root = http.getJson(http.nhlSchedule(date));
        for (JsonNode day : root.path("gameWeek")) {
            LocalDate dayDate = parseDate(day.path("date").asText());
            if (dayDate == null) {
                continue;
            }
            for (JsonNode g : day.path("games")) {
                try {
                    tx.executeWithoutResult(s -> upsert(g, dayDate, counters));
                } catch (Exception e) {
                    errors.add(g.path("id").asText() + ": " + e.getMessage());
                }
                sleep();
            }
        }
        return new SyncResult(counters[0], counters[1], counters[2], errors);
    }

    /**
     * Загрузка сезона по неделям. {@code season} — формат NHL: 20252026.
     */
    public SyncResult syncSeason(int seasonStartYear) {
        LocalDate start = LocalDate.of(seasonStartYear, 9, 1);
        LocalDate end = LocalDate.of(seasonStartYear + 1, 7, 1);
        int[] total = new int[3];
        List<String> errors = new ArrayList<>();
        // Шаг 6 дней: каждый ответ покрывает неделю, небольшойOverlap гарантирует полноту.
        for (LocalDate cursor = start; !cursor.isAfter(end); cursor = cursor.plusDays(6)) {
            try {
                SyncResult r = syncWeek(cursor);
                total[0] += r.created();
                total[1] += r.updated();
                total[2] += r.skipped();
                errors.addAll(r.errors());
            } catch (Exception e) {
                errors.add(cursor + ": " + e.getMessage());
            }
        }
        return new SyncResult(total[0], total[1], total[2], errors);
    }

    protected void upsert(JsonNode g, LocalDate dayDate, int[] counters) {
        // Календарь NHL смешивает турниры: предсезонка (1), регулярка (2), плей-офф (3),
        // Олимпийские игры (9). В клубную статистику идут только 2 и 3 — иначе матчи
        // сборных «Канада — США» попадают в форму клубов и ломают все расчёты.
        int gameType = g.path("gameType").asInt(0);
        if (!CLUB_GAME_TYPES.contains(gameType)) {
            counters[2]++;
            return;
        }

        String externalId = String.valueOf(g.path("id").asLong());
        League league = directory.findOrCreateLeague(LEAGUE_CODE, "NHL", "Канада/США", "NHL_API");

        JsonNode away = g.path("awayTeam");
        JsonNode home = g.path("homeTeam");
        String awayAbbrev = away.path("abbrev").asText("");
        String homeAbbrev = home.path("abbrev").asText("");

        Team homeTeam = directory.findOrCreateTeam(league,
                NhlTeamNames.ru(homeAbbrev, teamName(home)), homeAbbrev, textOrNull(home.path("id")));
        Team awayTeam = directory.findOrCreateTeam(league,
                NhlTeamNames.ru(awayAbbrev, teamName(away)), awayAbbrev, textOrNull(away.path("id")));

        Optional<Game> existing = gameRepo.findByExternalId(externalId);
        Game game = existing.orElseGet(Game::new);
        boolean isNew = existing.isEmpty();

        String status = mapStatus(g.path("gameState").asText(""));
        Integer homeScore = intOrNull(home.path("score"));
        Integer awayScore = intOrNull(away.path("score"));
        LocalDate playDate = parseDate(g.path("gameDate").asText(""));
        if (playDate == null) {
            playDate = dayDate;
        }

        boolean changed = !status.equals(game.getStatus())
                || !java.util.Objects.equals(homeScore, game.getHomeScore())
                || !java.util.Objects.equals(awayScore, game.getAwayScore())
                || !playDate.equals(game.getPlayDate());

        game.setLeague(league);
        game.setSeason(seasonOf(playDate));
        game.setPlayDate(playDate);
        game.setKickoffAt(parseUtc(g.path("startTimeUTC").asText("")));
        game.setHomeTeam(homeTeam);
        game.setAwayTeam(awayTeam);
        game.setHomeScore(homeScore);
        game.setAwayScore(awayScore);
        game.setStatus(status);
        game.setPeriodType(textOrNull(g.path("gameOutcome").path("lastPeriodType")));
        game.setSource("NHL_API");
        game.setGameType(gameType);
        game.setExternalId(externalId);

        boolean periodsMissing = Game.FINAL.equals(status) && game.getPeriods().isEmpty();
        if (periodsMissing) {
            loadPeriods(game, externalId);
        }

        if (isNew) {
            counters[0]++;
        } else if (changed) {
            counters[1]++;
        } else {
            counters[2]++;
        }
        gameRepo.save(game);
    }

    /**
     * Шайбы по периодам. В boxscore командной разбивки по периодам нет,
     * поэтому восстанавливаем её из кумулятивных счётчиков голов в landing.summary.scoring:
     * голы периода = разница накопленного счёта между последними голами соседних периодов.
     */
    private void loadPeriods(Game game, String externalId) {
        try {
            JsonNode landing = http.getJson(http.nhlLanding(Long.parseLong(externalId)));
            JsonNode scoring = landing.path("summary").path("scoring");
            Map<Integer, int[]> byPeriod = new LinkedHashMap<>();
            int prevHome = 0;
            int prevAway = 0;
            List<Integer> periods = new ArrayList<>();
            for (JsonNode periodNode : scoring) {
                periods.add(periodNode.path("periodDescriptor").path("number").asInt(0));
            }
            periods.sort(Integer::compareTo);

            for (int periodNo : periods) {
                int cumHome = prevHome;
                int cumAway = prevAway;
                for (JsonNode periodNode : scoring) {
                    if (periodNode.path("periodDescriptor").path("number").asInt(0) != periodNo) {
                        continue;
                    }
                    for (JsonNode goal : periodNode.path("goals")) {
                        cumHome = goal.path("homeScore").asInt(cumHome);
                        cumAway = goal.path("awayScore").asInt(cumAway);
                    }
                }
                byPeriod.put(periodNo, new int[]{cumHome - prevHome, cumAway - prevAway});
                prevHome = cumHome;
                prevAway = cumAway;
            }

            // Периоды без голов вообще не попадают в scoring — добавляем их нулями.
            for (int p = 1; p <= 3; p++) {
                byPeriod.putIfAbsent(p, new int[]{0, 0});
            }

            byPeriod.entrySet().removeIf(e -> e.getKey() <= 0);
            byPeriod.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(e -> game.addPeriod(e.getKey(), e.getValue()[0], e.getValue()[1]));
        } catch (Exception e) {
            log.debug("Периоды не получены для {}: {}", externalId, e.getMessage());
        }
    }

    private static String mapStatus(String nhlState) {
        return switch (nhlState) {
            case "OFF", "FINAL" -> Game.FINAL;
            case "LIVE", "CRIT" -> Game.LIVE;
            default -> Game.SCHEDULED;
        };
    }

    /** Сезон NHL стартует осенью: сентябрь 2025 относится к сезону 2025/2026. */
    static String seasonOf(LocalDate date) {
        int year = date.getMonthValue() >= 7 ? date.getYear() : date.getYear() - 1;
        return year + "/" + (year + 1);
    }

    /**
     * Название клуба из API. У сборных placeName и commonName совпадают, из-за чего
     * наивная конкатенация давала «Slovakia Slovakia» — повторяющуюся часть убираем.
     */
    static String teamName(JsonNode team) {
        String place = team.path("placeName").path("default").asText("").trim();
        String common = team.path("commonName").path("default").asText("").trim();
        if (place.isEmpty()) {
            return common;
        }
        if (common.isEmpty() || common.equalsIgnoreCase(place)) {
            return place;
        }
        return place + " " + common;
    }

    private static Integer intOrNull(JsonNode node) {
        return node.isMissingNode() || node.isNull() ? null : node.asInt();
    }

    private static String textOrNull(JsonNode node) {
        return node.isMissingNode() || node.isNull() ? null : node.asText();
    }

    private static LocalDate parseDate(String raw) {
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static LocalDateTime parseUtc(String raw) {
        try {
            return ZonedDateTime.parse(raw).toLocalDateTime();
        } catch (Exception e) {
            return null;
        }
    }

    private void sleep() {
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
