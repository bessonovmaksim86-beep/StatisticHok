package ru.hockey.stats.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.Team;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface GameRepository extends JpaRepository<Game, Long> {

    Optional<Game> findByExternalId(String externalId);

    /** Поиск матча для ручного импорта: тот же день и та же пара команд в одной лиге. */
    Optional<Game> findFirstByLeagueCodeAndPlayDateAndHomeTeamAndAwayTeam(
            String leagueCode, LocalDate playDate, Team home, Team away);

    /**
     * Матчи для расчёта. game_type IS NULL — это ручной импорт (КХЛ), для него тип
     * турнира неизвестен и он допустим. Из NHL-потока отсекаются предсезонка и
     * сторонние турниры (см. NhlFeedService.CLUB_GAME_TYPES).
     */
    @Query("""
            select distinct g from Game g
            join fetch g.homeTeam
            join fetch g.awayTeam
            join fetch g.league
            where g.league.code = :league and g.status = 'FINAL'
              and (g.gameType is null or g.gameType in (2, 3))
            order by g.playDate asc, g.id asc
            """)
    List<Game> findFinalByLeague(String league);

    @Query("""
            select distinct g from Game g
            join fetch g.homeTeam
            join fetch g.awayTeam
            join fetch g.league
            where g.league.code = :league
              and g.status in ('SCHEDULED','LIVE')
              and (g.gameType is null or g.gameType in (2, 3))
              and g.playDate >= :from
            order by g.playDate asc
            """)
    List<Game> findUpcoming(String league, LocalDate from);

    /**
     * Ближайшие матчи лиги в диапазоне дат. В отличие от {@link #findUpcoming} имеет
     * верхнюю границу: алерты по просадке показывают ставку на несколько дней вперёд,
     * а не на всё расписание до конца сезона.
     */
    @Query("""
            select distinct g from Game g
            join fetch g.homeTeam
            join fetch g.awayTeam
            join fetch g.league
            where g.league.code = :league
              and g.status in ('SCHEDULED','LIVE')
              and (g.gameType is null or g.gameType in (2, 3))
              and g.playDate between :from and :to
            order by g.playDate asc
            """)
    List<Game> findUpcomingBetween(String league, LocalDate from, LocalDate to);

    @Query("""
            select distinct g from Game g
            join fetch g.homeTeam
            join fetch g.awayTeam
            join fetch g.league
            where (g.homeTeam = :team or g.awayTeam = :team) and g.status = 'FINAL'
            order by g.playDate desc, g.id desc
            limit :cnt
            """)
    List<Game> findRecentForTeam(Team team, int cnt);

    List<Game> findByLeagueCodeOrderByPlayDateDesc(String leagueCode);

    List<Game> findByPlayDateBetweenOrderByPlayDateAsc(LocalDate from, LocalDate to);

    /**
     * Матчи за диапазон дат со связями в одном запросе: поиск котировок идёт вне
     * транзакции (сетевые загрузки к архиву), и ленивые прокси там уже недоступны.
     */
    @Query("""
            select distinct g from Game g
            join fetch g.homeTeam
            join fetch g.awayTeam
            join fetch g.league
            where g.playDate between :from and :to
            order by g.playDate asc
            """)
    List<Game> findLoadedByPlayDateBetween(LocalDate from, LocalDate to);

    /**
     * Все будущие матчи (любой лиги) в диапазоне дат: нужен для матчинга
     * котировок Marathon с матчами в базе.
     */
    @Query("""
            select distinct g from Game g
            join fetch g.homeTeam
            join fetch g.awayTeam
            join fetch g.league
            where g.status in ('SCHEDULED', 'LIVE')
              and g.playDate between :from and :to
            order by g.playDate asc
            """)
    List<Game> findUpcomingAll(LocalDate from, LocalDate to);

    /**
     * Число сыгранных матчей по каждой лиге. По нему решается, заводить ли в лиге
     * новые матчи из внешнего источника: без истории ни форма команд, ни
     * проходимость рынков не считаются.
     */
    @Query("""
            select g.league.code as league, count(g) as cnt from Game g
            where g.status = 'FINAL' and (g.gameType is null or g.gameType in (2, 3))
            group by g.league.code
            """)
    List<LeagueFinalCount> countFinalByLeague();

    interface LeagueFinalCount {
        String getLeague();

        long getCnt();
    }
}
