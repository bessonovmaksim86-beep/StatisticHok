package ru.hockey.stats.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.domain.*;
import ru.hockey.stats.repo.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.GZIPInputStream;

/**
 * Импорт стартового дампа в H2 при первом запуске portable-профиля.
 *
 * Дамп лежит в classpath:dump.json.gz и содержит историю матчей, статистику и прогнозы.
 * Импорт выполняется один раз: если таблица game уже непустая, импорт пропускается.
 */
@Component
@Profile("portable")
public class DumpImporter implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DumpImporter.class);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final GameRepository gameRepo;
    private final LeagueRepository leagueRepo;
    private final TeamRepository teamRepo;
    private final CalcRunRepository calcRunRepo;
    private final MarketStatRepository marketStatRepo;
    private final OddsLineRepository oddsLineRepo;
    private final PredictionRepository predictionRepo;
    private final PickSelectionRepository pickSelectionRepo;
    private final ObjectMapper mapper;

    @PersistenceContext
    private EntityManager em;

    public DumpImporter(GameRepository gameRepo, LeagueRepository leagueRepo,
                        TeamRepository teamRepo, CalcRunRepository calcRunRepo,
                        MarketStatRepository marketStatRepo, OddsLineRepository oddsLineRepo,
                        PredictionRepository predictionRepo, PickSelectionRepository pickSelectionRepo,
                        ObjectMapper mapper) {
        this.gameRepo = gameRepo;
        this.leagueRepo = leagueRepo;
        this.teamRepo = teamRepo;
        this.calcRunRepo = calcRunRepo;
        this.marketStatRepo = marketStatRepo;
        this.oddsLineRepo = oddsLineRepo;
        this.predictionRepo = predictionRepo;
        this.pickSelectionRepo = pickSelectionRepo;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        if (gameRepo.count() > 0) {
            log.debug("База уже содержит данные, импорт дампа пропускается");
            return;
        }

        log.info("Пустая база — начинаю импорт дампа...");
        long start = System.currentTimeMillis();

        try (InputStream is = new ClassPathResource("dump.json.gz").getInputStream();
             GZIPInputStream gis = new GZIPInputStream(is)) {

            JsonNode root = mapper.readTree(gis);
            importLeagues(root.path("league"));
            importTeams(root.path("team"));
            importGames(root.path("game"));
            importGamePeriods(root.path("gamePeriod"));
            importCalcRuns(root.path("calcRun"));
            importMarketStats(root.path("marketStat"));
            importOddsLines(root.path("oddsLine"));
            importPredictions(root.path("prediction"));
            importPickSelections(root.path("pickSelection"));

            long elapsed = System.currentTimeMillis() - start;
            log.info("Импорт дампа завершён за {} мс: {} лиг, {} матчей",
                    elapsed, leagueRepo.count(), gameRepo.count());
        } catch (IOException e) {
            log.error("Не удалось импортировать дамп: {}", e.getMessage(), e);
        }
    }

    private void importLeagues(JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode n : arr) {
            em.createNativeQuery("""
                    INSERT INTO league (id, code, name, country, source)
                    VALUES (?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE code=VALUES(code), name=VALUES(name), country=VALUES(country), source=VALUES(source)
                    """)
                    .setParameter(1, n.path("id").asLong())
                    .setParameter(2, n.path("code").asText())
                    .setParameter(3, n.path("name").asText())
                    .setParameter(4, n.path("country").asText(null))
                    .setParameter(5, n.path("source").asText("MANUAL"))
                    .executeUpdate();
        }
        em.flush();
    }

    private void importTeams(JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode n : arr) {
            em.createNativeQuery("""
                    INSERT INTO team (id, league_id, name, short_name, external_id)
                    VALUES (?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE league_id=VALUES(league_id), name=VALUES(name), short_name=VALUES(short_name), external_id=VALUES(external_id)
                    """)
                    .setParameter(1, n.path("id").asLong())
                    .setParameter(2, n.path("leagueId").asLong())
                    .setParameter(3, n.path("name").asText())
                    .setParameter(4, n.path("shortName").asText(null))
                    .setParameter(5, n.path("externalId").asText(null))
                    .executeUpdate();
        }
        em.flush();
    }

    private void importGames(JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode n : arr) {
            em.createNativeQuery("""
                    INSERT INTO game (id, league_id, season, play_date, kickoff_at, home_team_id, away_team_id,
                                      home_score, away_score, status, period_type, source, external_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE league_id=VALUES(league_id), season=VALUES(season), play_date=VALUES(play_date),
                        kickoff_at=VALUES(kickoff_at), home_team_id=VALUES(home_team_id), away_team_id=VALUES(away_team_id),
                        home_score=VALUES(home_score), away_score=VALUES(away_score), status=VALUES(status),
                        period_type=VALUES(period_type), source=VALUES(source), external_id=VALUES(external_id)
                    """)
                    .setParameter(1, n.path("id").asLong())
                    .setParameter(2, n.path("leagueId").asLong())
                    .setParameter(3, n.path("season").asText())
                    .setParameter(4, java.sql.Date.valueOf(parseDate(n.path("playDate").asText())))
                    .setParameter(5, parseDateTime(n.path("kickoffAt").asText(null)) != null
                            ? java.sql.Timestamp.valueOf(parseDateTime(n.path("kickoffAt").asText(null))) : null)
                    .setParameter(6, n.path("homeTeamId").asLong())
                    .setParameter(7, n.path("awayTeamId").asLong())
                    .setParameter(8, n.has("homeScore") && !n.get("homeScore").isNull() ? n.get("homeScore").asInt() : null)
                    .setParameter(9, n.has("awayScore") && !n.get("awayScore").isNull() ? n.get("awayScore").asInt() : null)
                    .setParameter(10, n.path("status").asText("SCHEDULED"))
                    .setParameter(11, n.path("periodType").asText(null))
                    .setParameter(12, n.path("source").asText("MANUAL"))
                    .setParameter(13, n.path("externalId").asText(null))
                    .executeUpdate();
        }
        em.flush();
    }

    private void importGamePeriods(JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode n : arr) {
            em.createNativeQuery("""
                    INSERT INTO game_period (id, game_id, period_no, home_goals, away_goals)
                    VALUES (?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE game_id=VALUES(game_id), period_no=VALUES(period_no),
                        home_goals=VALUES(home_goals), away_goals=VALUES(away_goals)
                    """)
                    .setParameter(1, n.path("id").asLong())
                    .setParameter(2, n.path("gameId").asLong())
                    .setParameter(3, n.path("periodNo").asInt())
                    .setParameter(4, n.path("homeGoals").asInt())
                    .setParameter(5, n.path("awayGoals").asInt())
                    .executeUpdate();
        }
        em.flush();
    }

    private void importCalcRuns(JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode n : arr) {
            em.createNativeQuery("""
                    INSERT INTO calc_run (id, league_code, method, window_size, started_at, finished_at, games_total, status, message)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE league_code=VALUES(league_code), method=VALUES(method), window_size=VALUES(window_size),
                        started_at=VALUES(started_at), finished_at=VALUES(finished_at), games_total=VALUES(games_total),
                        status=VALUES(status), message=VALUES(message)
                    """)
                    .setParameter(1, n.path("id").asLong())
                    .setParameter(2, n.path("leagueCode").asText())
                    .setParameter(3, n.path("method").asText())
                    .setParameter(4, n.path("windowSize").asInt())
                    .setParameter(5, parseDateTime(n.path("startedAt").asText(null)) != null
                            ? java.sql.Timestamp.valueOf(parseDateTime(n.path("startedAt").asText(null))) : null)
                    .setParameter(6, parseDateTime(n.path("finishedAt").asText(null)) != null
                            ? java.sql.Timestamp.valueOf(parseDateTime(n.path("finishedAt").asText(null))) : null)
                    .setParameter(7, n.path("gamesTotal").asInt())
                    .setParameter(8, n.path("status").asText("FINISHED"))
                    .setParameter(9, n.path("message").asText(null))
                    .executeUpdate();
        }
        em.flush();
    }

    private void importMarketStats(JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode n : arr) {
            em.createNativeQuery("""
                    INSERT INTO market_stat (id, calc_run_id, league_code, season, method, market, side, line, team_ref,
                                              wins, losses, pushes, priced, max_streak, current_streak, avg_streak,
                                              current_drawdown, max_drawdown, roi, avg_coef)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE calc_run_id=VALUES(calc_run_id), league_code=VALUES(league_code), season=VALUES(season),
                        method=VALUES(method), market=VALUES(market), side=VALUES(side), line=VALUES(line), team_ref=VALUES(team_ref),
                        wins=VALUES(wins), losses=VALUES(losses), pushes=VALUES(pushes), priced=VALUES(priced),
                        max_streak=VALUES(max_streak), current_streak=VALUES(current_streak), avg_streak=VALUES(avg_streak),
                        current_drawdown=VALUES(current_drawdown), max_drawdown=VALUES(max_drawdown),
                        roi=VALUES(roi), avg_coef=VALUES(avg_coef)
                    """)
                    .setParameter(1, n.path("id").asLong())
                    .setParameter(2, n.path("calcRunId").asLong())
                    .setParameter(3, n.path("leagueCode").asText())
                    .setParameter(4, n.path("season").asText(""))
                    .setParameter(5, n.path("method").asText())
                    .setParameter(6, n.path("market").asText())
                    .setParameter(7, n.path("side").asText())
                    .setParameter(8, parseDecimal(n.path("line")))
                    .setParameter(9, n.path("teamRef").asText(null))
                    .setParameter(10, n.path("wins").asInt())
                    .setParameter(11, n.path("losses").asInt())
                    .setParameter(12, n.path("pushes").asInt())
                    .setParameter(13, n.path("priced").asInt())
                    .setParameter(14, n.path("maxStreak").asInt())
                    .setParameter(15, n.path("currentStreak").asInt())
                    .setParameter(16, parseDecimal(n.path("avgStreak")))
                    .setParameter(17, parseDecimal(n.path("currentDrawdown")))
                    .setParameter(18, parseDecimal(n.path("maxDrawdown")))
                    .setParameter(19, parseDecimal(n.path("roi")))
                    .setParameter(20, parseDecimal(n.path("avgCoef")))
                    .executeUpdate();
        }
        em.flush();
    }

    private void importOddsLines(JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode n : arr) {
            em.createNativeQuery("""
                    INSERT INTO odds_line (id, game_id, bookmaker, market, side, line, coef, team_ref, captured_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE game_id=VALUES(game_id), bookmaker=VALUES(bookmaker), market=VALUES(market),
                        side=VALUES(side), line=VALUES(line), coef=VALUES(coef), team_ref=VALUES(team_ref), captured_at=VALUES(captured_at)
                    """)
                    .setParameter(1, n.path("id").asLong())
                    .setParameter(2, n.path("gameId").asLong())
                    .setParameter(3, n.path("bookmaker").asText("MANUAL"))
                    .setParameter(4, n.path("market").asText())
                    .setParameter(5, n.path("side").asText())
                    .setParameter(6, parseDecimal(n.path("line")))
                    .setParameter(7, parseDecimal(n.path("coef")))
                    .setParameter(8, n.path("teamRef").asText(null))
                    .setParameter(9, parseDateTime(n.path("capturedAt").asText(null)) != null
                            ? java.sql.Timestamp.valueOf(parseDateTime(n.path("capturedAt").asText(null))) : null)
                    .executeUpdate();
        }
        em.flush();
    }

    private void importPredictions(JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode n : arr) {
            em.createNativeQuery("""
                    INSERT INTO prediction (id, calc_run_id, game_id, method, market, side, line, expected, hit_rate,
                                             roi, samples, max_streak, note, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE calc_run_id=VALUES(calc_run_id), game_id=VALUES(game_id), method=VALUES(method),
                        market=VALUES(market), side=VALUES(side), line=VALUES(line), expected=VALUES(expected),
                        hit_rate=VALUES(hit_rate), roi=VALUES(roi), samples=VALUES(samples), max_streak=VALUES(max_streak),
                        note=VALUES(note), created_at=VALUES(created_at)
                    """)
                    .setParameter(1, n.path("id").asLong())
                    .setParameter(2, n.path("calcRunId").asLong())
                    .setParameter(3, n.path("gameId").asLong())
                    .setParameter(4, n.path("method").asText())
                    .setParameter(5, n.path("market").asText())
                    .setParameter(6, n.path("side").asText())
                    .setParameter(7, parseDecimal(n.path("line")))
                    .setParameter(8, parseDecimal(n.path("expected")))
                    .setParameter(9, parseDecimal(n.path("hitRate")))
                    .setParameter(10, parseDecimal(n.path("roi")))
                    .setParameter(11, n.path("samples").asInt())
                    .setParameter(12, n.path("maxStreak").asInt())
                    .setParameter(13, n.path("note").asText(null))
                    .setParameter(14, parseDateTime(n.path("createdAt").asText(null)) != null
                            ? java.sql.Timestamp.valueOf(parseDateTime(n.path("createdAt").asText(null))) : null)
                    .executeUpdate();
        }
        em.flush();
    }

    private void importPickSelections(JsonNode arr) {
        if (arr == null || !arr.isArray()) return;
        for (JsonNode n : arr) {
            em.createNativeQuery("""
                    INSERT INTO pick_selection (id, league_code, method, market, side, line, team_ref, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE league_code=VALUES(league_code), method=VALUES(method), market=VALUES(market),
                        side=VALUES(side), line=VALUES(line), team_ref=VALUES(team_ref), created_at=VALUES(created_at)
                    """)
                    .setParameter(1, n.path("id").asLong())
                    .setParameter(2, n.path("leagueCode").asText())
                    .setParameter(3, n.path("method").asText())
                    .setParameter(4, n.path("market").asText())
                    .setParameter(5, n.path("side").asText())
                    .setParameter(6, parseDecimal(n.path("line")))
                    .setParameter(7, n.path("teamRef").asText(null))
                    .setParameter(8, parseDateTime(n.path("createdAt").asText(null)) != null
                            ? java.sql.Timestamp.valueOf(parseDateTime(n.path("createdAt").asText(null))) : null)
                    .executeUpdate();
        }
        em.flush();
    }

    private LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        return LocalDate.parse(s, DATE_FMT);
    }

    private LocalDateTime parseDateTime(String s) {
        if (s == null || s.isBlank()) return null;
        return LocalDateTime.parse(s, DATETIME_FMT);
    }

    private BigDecimal parseDecimal(JsonNode n) {
        if (n == null || n.isNull()) return null;
        return n.decimalValue();
    }
}