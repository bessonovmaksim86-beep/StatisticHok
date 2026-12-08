package ru.hockey.stats.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.hockey.stats.domain.GamePeriod;

import java.util.List;

public interface GamePeriodRepository extends JpaRepository<GamePeriod, Long> {

    /**
     * Счёт после основных трёх периодов по всем финальным матчам лиги — одним запросом.
     * Нужен для рынка исхода: ничья возможна только по основному времени, а итоговый
     * счёт NHL включает овертайм, где ничьих не бывает.
     */
    @Query("""
            select p.game.id as gameId,
                   sum(p.homeGoals) as homeReg,
                   sum(p.awayGoals) as awayReg
            from GamePeriod p
            where p.game.league.code = :league
              and p.game.status = 'FINAL'
              and (p.game.gameType is null or p.game.gameType in (2, 3))
              and p.periodNo <= 3
            group by p.game.id
            """)
    List<RegulationScore> findRegulationScores(@Param("league") String league);

    interface RegulationScore {
        Long getGameId();

        Long getHomeReg();

        Long getAwayReg();
    }
}
