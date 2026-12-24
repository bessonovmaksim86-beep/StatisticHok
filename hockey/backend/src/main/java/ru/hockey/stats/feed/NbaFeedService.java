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
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.domain.Team;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.OddsLineRepository;
import ru.hockey.stats.service.DirectoryService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Загрузка матчей НБА из публичного API ESPN (без ключа доступа).
 *
 * <p>Отличия от хоккейного фида, важные для расчёта:
 * <ul>
 *   <li>API не отдаёт диапазон дат — только один день, поэтому сезон идёт по дням;</li>
 *   <li>дата матча приходит в UTC, а «день игры» в НБА — по восточному времени США:
 *       ночной матч 00:00 UTC 11 декабря вечером 10 декабря в Америке. Серии и
 *       «дни отдыха» считаются по американской дате, иначе back-to-back считался бы ложно;</li>
 *   <li>историю коэффициентов ESPN не хранит, зато на <b>будущие</b> матчи отдаёт
 *       живую линию DraftKings (спред, тотал, деньги) — она сохраняется в {@code odds_line},
 *       поэтому реальная котировка накапливается с момента включения фида;</li>
 *   <li>ничьих в НБА не бывает, поэтому {@code gamePeriod} не заполняется: основное
 *       время совпадает с итоговым счётом.</li>
 * </ul>
 */
@Service
public class NbaFeedService {

    private static final Logger log = LoggerFactory.getLogger(NbaFeedService.class);
    public static final String LEAGUE_CODE = "NBA";

    /** Часовой пояс матчей: «день игры» в НБА считается по восточному времени США. */
    private static final ZoneId US_EASTERN = ZoneId.of("America/New_York");

    private final HttpClientFeed http;
    private final DirectoryService directory;
    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;
    private final Line4BetService line4bet;
    private final TransactionTemplate tx;

    @Value("${feed.nba.enabled:true}")
    private boolean enabled;

    /** Пауза между днями: сезон — это ~250 запросов, без паузы упрём в лимит. */
    @Value("${feed.nba.delay-ms:120}")
    private long delayMs;

    /** Качать ли живую линию DraftKings на будущие матчи. */
    @Value("${feed.nba.odds:true}")
    private boolean oddsEnabled;

    /** За сколько дней вперёд брать линию: дальше её ещё не открывают. */
    @Value("${feed.nba.odds-horizon-days:10}")
    private int oddsHorizonDays;

    public NbaFeedService(HttpClientFeed http, DirectoryService directory, GameRepository gameRepo,
                          OddsLineRepository oddsRepo, Line4BetService line4bet,
                          PlatformTransactionManager txManager) {
        this.http = http;
        this.directory = directory;
        this.gameRepo = gameRepo;
        this.oddsRepo = oddsRepo;
        this.line4bet = line4bet;
        this.tx = new TransactionTemplate(txManager);
    }

    public record SyncResult(int created, int updated, int skipped, int oddsLines, List<String> errors) {
        public String describe() {
            return "новых " + created + ", обновлено " + updated + ", без изменений " + skipped
                    + ", котировок " + oddsLines
                    + (errors.isEmpty() ? "" : ", ошибок " + errors.size());
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Матчи за один день.
     */
    public SyncResult syncDay(LocalDate date) {
        if (!enabled) {
            return new SyncResult(0, 0, 0, 0, List.of("НБА-фид отключён"));
        }
        List<String> errors = new ArrayList<>();
        int[] counters = new int[3];
        List<String> upcomingIds = new ArrayList<>();
        JsonNode root = http.getJson(http.nbaScoreboard(date));
        for (JsonNode e : root.path("events")) {
            try {
                tx.executeWithoutResult(s -> upsert(e, counters));
                if (isUpcoming(e)) {
                    upcomingIds.add(e.path("id").asText());
                }
            } catch (Exception ex) {
                errors.add(e.path("id").asText() + ": " + ex.getMessage());
            }
            sleep();
        }
        int lines = 0;
        if (oddsEnabled) {
            for (String id : upcomingIds) {
                try {
                    lines += captureOdds(id);
                } catch (Exception ex) {
                    log.debug("Линия не получена для {}: {}", id, ex.getMessage());
                }
                sleep();
            }
        }
        return new SyncResult(counters[0], counters[1], counters[2], lines, errors);
    }

    /**
     * Сезон по дням: от 1 октября года старта до {@code to} (сегодня или конец июня).
     *
     * @param seasonStartYear год начала сезона (2026 → сезон 2026/2027)
     */
    public SyncResult syncSeason(int seasonStartYear, LocalDate to) {
        LocalDate start = LocalDate.of(seasonStartYear, 10, 1);
        LocalDate end = to == null ? LocalDate.of(seasonStartYear + 1, 6, 30) : to;
        int[] total = new int[3];
        int lines = 0;
        List<String> errors = new ArrayList<>();
        for (LocalDate cursor = start; !cursor.isAfter(end); cursor = cursor.plusDays(1)) {
            try {
                SyncResult r = syncDay(cursor);
                total[0] += r.created();
                total[1] += r.updated();
                total[2] += r.skipped();
                lines += r.oddsLines();
                errors.addAll(r.errors());
            } catch (Exception e) {
                errors.add(cursor + ": " + e.getMessage());
            }
        }
        return new SyncResult(total[0], total[1], total[2], lines, errors);
    }

    /** Неделя вокруг даты — быстрый способ догрузить текущие матчи. */
    public SyncResult syncWeek(LocalDate date) {
        int[] total = new int[3];
        int lines = 0;
        List<String> errors = new ArrayList<>();
        for (LocalDate cursor = date.minusDays(3); !cursor.isAfter(date.plusDays(3)); cursor = cursor.plusDays(1)) {
            try {
                SyncResult r = syncDay(cursor);
                total[0] += r.created();
                total[1] += r.updated();
                total[2] += r.skipped();
                lines += r.oddsLines();
                errors.addAll(r.errors());
            } catch (Exception e) {
                errors.add(cursor + ": " + e.getMessage());
            }
        }
        return new SyncResult(total[0], total[1], total[2], lines, errors);
    }

    /**
     * Живая линия DraftKings на будущий матч: фора, тотал и деньги.
     *
     * <p>ESPN не хранит историю коэффициентов, поэтому это единственный способ начать
     * копить реальную линию. Повторный вызов обновляет уже известные строки, не плодя дубли.
     */
    public int captureOdds(String eventId) {
        Optional<Game> found = gameRepo.findByExternalId("ESPN-" + eventId);
        if (found.isEmpty()) {
            return 0;
        }
        Game game = found.get();
        if (Game.FINAL.equals(game.getStatus())) {
            return 0;
        }
        JsonNode summary = http.getJson(http.nbaSummary(eventId));
        JsonNode pick = summary.path("pickcenter");
        if (!pick.isArray() || pick.isEmpty()) {
            return 0;
        }
        JsonNode p = pick.get(0);
        String bookmaker = p.path("provider").path("name").asText("DraftKings");

        List<OddsLine> lines = new ArrayList<>();
        BigDecimal spread = decimal(p.path("spread"));
        if (spread != null && spread.signum() != 0) {
            // details вида «NY -4.5»: знак принадлежит гостям, поэтому со стороны хозяев
            // фора равна минус этой величине (наша модель хранит линию от лица хозяев).
            BigDecimal homeLine = spread.negate();
            lines.add(new OddsLine(game, bookmaker, OddsLine.MARKET_HANDICAP, OddsLine.HOME,
                    homeLine, coef(p.path("homeTeamOdds").path("spreadOdds")), null));
            lines.add(new OddsLine(game, bookmaker, OddsLine.MARKET_HANDICAP, OddsLine.AWAY,
                    homeLine, coef(p.path("awayTeamOdds").path("spreadOdds")), null));
        }
        BigDecimal total = decimal(p.path("overUnder"));
        if (total != null && total.signum() != 0) {
            lines.add(new OddsLine(game, bookmaker, OddsLine.MARKET_TOTAL, OddsLine.OVER,
                    total, coef(p.path("overOdds")), null));
            lines.add(new OddsLine(game, bookmaker, OddsLine.MARKET_TOTAL, OddsLine.UNDER,
                    total, coef(p.path("underOdds")), null));
        }
        if (lines.isEmpty()) {
            return 0;
        }
        return tx.execute(s -> saveOdds(game, bookmaker, lines));
    }

    /** Перезаписывает строки конторы по матчу: линия движется, дубли только запутали бы расчёт. */
    private int saveOdds(Game game, String bookmaker, List<OddsLine> lines) {
        oddsRepo.findByGameId(game.getId()).stream()
                .filter(o -> bookmaker.equals(o.getBookmaker()))
                .forEach(oddsRepo::delete);
        oddsRepo.flush();
        LocalDateTime now = LocalDateTime.now();
        lines.forEach(l -> l.setCapturedAt(now));
        oddsRepo.saveAll(lines);
        return lines.size();
    }

    protected void upsert(JsonNode e, int[] counters) {
        String externalId = "ESPN-" + e.path("id").asText();
        League league = directory.findOrCreateLeague(LEAGUE_CODE, "NBA", "США", "ESPN");

        JsonNode comp = e.path("competitions").path(0);
        JsonNode home = null;
        JsonNode away = null;
        for (JsonNode c : comp.path("competitors")) {
            if ("home".equals(c.path("homeAway").asText())) {
                home = c;
            } else {
                away = c;
            }
        }
        if (home == null || away == null) {
            counters[2]++;
            return;
        }

        Team homeTeam = directory.findOrCreateTeam(league,
                home.path("team").path("displayName").asText(""),
                home.path("team").path("abbreviation").asText(""),
                textOrNull(home.path("team").path("id")));
        Team awayTeam = directory.findOrCreateTeam(league,
                away.path("team").path("displayName").asText(""),
                away.path("team").path("abbreviation").asText(""),
                textOrNull(away.path("team").path("id")));

        Optional<Game> existing = gameRepo.findByExternalId(externalId);
        Game game = existing.orElseGet(Game::new);
        boolean isNew = existing.isEmpty();

        String status = mapStatus(e.path("status").path("type").path("name").asText(""));
        Integer homeScore = intOrNull(home.path("score"));
        Integer awayScore = intOrNull(away.path("score"));
        LocalDate playDate = localDate(e.path("date").asText(""));
        if (playDate == null) {
            // Дата не разобрана: матч всё равно нужен в базе, ставим его на день из запроса.
            playDate = LocalDate.now(US_EASTERN);
        }

        boolean changed = !status.equals(game.getStatus())
                || !java.util.Objects.equals(homeScore, game.getHomeScore())
                || !java.util.Objects.equals(awayScore, game.getAwayScore())
                || !playDate.equals(game.getPlayDate());

        game.setLeague(league);
        game.setSeason(seasonOf(playDate));
        game.setPlayDate(playDate);
        game.setKickoffAt(parseUtc(e.path("date").asText("")));
        game.setHomeTeam(homeTeam);
        game.setAwayTeam(awayTeam);
        game.setHomeScore(homeScore);
        game.setAwayScore(awayScore);
        game.setStatus(status);
        game.setSource("ESPN");
        game.setGameType(gameTypeId(e));
        game.setExternalId(externalId);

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
     * Реальные коэффициенты НБА из архива line4bet (вид спорта «basketball»).
     *
     * <p>ESPN исторические линии не хранит, поэтому ROI по стратегиям считался бы по
     * выдуманному коэффициенту. Архив же отдаёт движение линий BetCity и Marathon по каждой
     * дате — те же 22 колонки, что и по хоккею, — и по ним ставка разыгрывается по цене,
     * которая реально была на сайте до старта матча.
     *
     * @return человекочитаемый итог загрузки
     */
    public String loadOdds(LocalDate from, LocalDate to) {
        List<String> bookmakers = line4bet.bookmakerList();
        var r = line4bet.importBasketball(from, to, bookmakers);
        return r.describe();
    }

    /** Тип турнира ESPN: 2 — регулярный чемпионат, 3 — плей-офф, 1 — предсезонка/Лас-Вегас. */
    private static Integer gameTypeId(JsonNode e) {
        int id = e.path("season").path("type").path("id").asInt(0);
        return id == 0 ? null : id;
    }

    private boolean isUpcoming(JsonNode e) {
        String name = e.path("status").path("type").path("name").asText("");
        return !"STATUS_FINAL".equals(name) && !"STATUS_IN_PROGRESS".equals(name);
    }

    private static String mapStatus(String espnState) {
        return switch (espnState) {
            case "STATUS_FINAL", "STATUS_FULL_TIME" -> Game.FINAL;
            case "STATUS_IN_PROGRESS" -> Game.LIVE;
            default -> Game.SCHEDULED;
        };
    }

    /** Сезон НБА идёт с октября по июнь: ноябрь 2025 относится к сезону 2025/2026. */
    static String seasonOf(LocalDate date) {
        int year = date.getMonthValue() >= 10 ? date.getYear() : date.getYear() - 1;
        return year + "/" + (year + 1);
    }

    /**
     * День матча по восточному времени США: ночная игра 00:00 UTC следующего дня
     * остаётся вечером предыдущего, иначе «дни отдыха» и серии считались бы неверно.
     */
    static LocalDate localDate(String raw) {
        try {
            return ZonedDateTime.parse(raw).withZoneSameInstant(US_EASTERN).toLocalDate();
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

    /** Американский коэффициент (−108, +151) в десятичный: 100/108+1 и 151/100+1. */
    static BigDecimal coef(JsonNode american) {
        if (american == null || american.isMissingNode() || american.isNull()) {
            return null;
        }
        int a = american.asInt(0);
        if (a == 0) {
            return null;
        }
        BigDecimal value = a < 0
                ? BigDecimal.valueOf(100).divide(BigDecimal.valueOf(-a), 6, RoundingMode.HALF_UP)
                        .add(BigDecimal.ONE)
                : BigDecimal.valueOf(a).divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP)
                        .add(BigDecimal.ONE);
        return value.setScale(3, RoundingMode.HALF_UP);
    }

    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        try {
            return new BigDecimal(node.asText());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer intOrNull(JsonNode node) {
        return node.isMissingNode() || node.isNull() ? null : node.asInt();
    }

    private static String textOrNull(JsonNode node) {
        return node.isMissingNode() || node.isNull() ? null : node.asText();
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