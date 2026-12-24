package ru.hockey.stats.web.dto;

import ru.hockey.stats.domain.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Ответы API. Отдельные DTO, чтобы не сериализовать JPA-прокси и не гонять лишнее. */
public final class Dtos {

    private Dtos() {
    }

    public record LeagueDto(String code, String name, String country) {
        public static LeagueDto of(League l) {
            return new LeagueDto(l.getCode(), l.getName(), l.getCountry());
        }
    }

    public record TeamDto(Long id, String name, String shortName, String league) {
        public static TeamDto of(Team t) {
            return new TeamDto(t.getId(), t.getName(), t.getShortName(), t.getLeague().getCode());
        }
    }

    public record PeriodDto(int periodNo, int homeGoals, int awayGoals) {
        public static PeriodDto of(GamePeriod p) {
            return new PeriodDto(p.getPeriodNo(), p.getHomeGoals(), p.getAwayGoals());
        }
    }

    public record GameDto(Long id, String league, String season, LocalDate playDate,
                          LocalDateTime kickoffAt, String home, String away,
                          Integer homeScore, Integer awayScore, String status,
                          String periodType, String source, List<PeriodDto> periods) {

        public static GameDto of(Game g) {
            return of(g, true);
        }

        /** withPeriods=false — списки периодов не нужны графикам тоталов, а весят много. */
        public static GameDto of(Game g, boolean withPeriods) {
            return new GameDto(g.getId(), g.getLeague().getCode(), g.getSeason(), g.getPlayDate(),
                    g.getKickoffAt(), g.getHomeTeam().getName(), g.getAwayTeam().getName(),
                    g.getHomeScore(), g.getAwayScore(), g.getStatus(), g.getPeriodType(),
                    g.getSource(),
                    withPeriods ? g.getPeriods().stream().map(PeriodDto::of).toList() : List.of());
        }
    }

    /**
     * Строка статистики рынка. {@code currentStreak} — сколько ставок подряд не зашло
     * на конец истории (это и есть просадка в подборе), {@code maxStreak} — худшая такая
     * серия за всю историю метода, {@code avgStreak} — средняя длина серии.
     *
     * <p>{@code priced} — сколько ставок имели реальную котировку. Если это 0, ROI
     * считать не по чему, а проходимость по заходам при этом настоящая.
     */
    public record MarketStatDto(String method, String market, String side, BigDecimal line,
                                String teamRef, String season, int wins, int losses, int pushes,
                                BigDecimal roi, double hitRate, int samples,
                                int currentStreak, int maxStreak, BigDecimal avgStreak,
                                int priced) {

        public static MarketStatDto of(MarketStat s) {
            return new MarketStatDto(s.getMethod(), s.getMarket(), s.getSide(), s.getLine(),
                    s.getTeamRef(), s.getSeason(), s.getWins(), s.getLosses(), s.getPushes(),
                    s.getRoi(), Math.round(s.hitRate() * 100) / 100.0, s.samples(),
                    s.getCurrentStreak(), s.getMaxStreak(),
                    s.getAvgStreak() == null ? BigDecimal.ZERO : s.getAvgStreak(),
                    s.getPriced());
        }
    }

    /** Точка динамики рынка: сезон → ROI и число попаданий. */
    public record SeasonPointDto(String season, BigDecimal roi, int wins, int losses) {
        public static SeasonPointDto of(ru.hockey.stats.repo.MarketStatRepository.SeasonPoint p) {
            return new SeasonPointDto(p.getSeason(), p.getRoi(), p.getWins(), p.getLosses());
        }
    }

    public record PredictionDto(Long id, Long gameId, LocalDate playDate, LocalDateTime kickoffAt,
                                String league, String home, String away, String method,
                                String market, String side, BigDecimal line, String note,
                                BigDecimal roi, BigDecimal hitRate, int samples, int maxStreak) {

        public static PredictionDto of(Prediction p) {
            Game g = p.getGame();
            return new PredictionDto(p.getId(), g.getId(), g.getPlayDate(), g.getKickoffAt(),
                    g.getLeague().getCode(),
                    g.getHomeTeam().getName(), g.getAwayTeam().getName(), p.getMethod(),
                    p.getMarket(), p.getSide(), p.getLine(), p.getNote(),
                    p.getRoi(), p.getHitRate(), p.getSamples(), p.getMaxStreak());
        }
    }

    public record CalcRunDto(Long id, String league, String method, LocalDateTime startedAt,
                             LocalDateTime finishedAt, int gamesTotal, String status, String message) {

        public static CalcRunDto of(CalcRun r) {
            return new CalcRunDto(r.getId(), r.getLeagueCode(), r.getMethod(), r.getStartedAt(),
                    r.getFinishedAt(), r.getGamesTotal(), r.getStatus(), r.getMessage());
        }
    }

    public record SummaryDto(long games, long finished, long scheduled, long teams,
                             long leagues, long predictions, Long lastCalcRunId,
                             String lastCalcAt) {
    }

    public record MessageDto(String message) {
    }

    public record ImportResultDto(int created, int updated, int unchanged, List<String> errors) {
    }

    public record PreviewDto(int count, List<String> parsed, List<String> errors) {
    }

    public record SyncResultDto(int created, int updated, int skipped, List<String> errors) {
    }

    public record ForecastDto(List<Long> calcRunIds, int upcoming, int predictions, List<String> errors) {
    }
}
