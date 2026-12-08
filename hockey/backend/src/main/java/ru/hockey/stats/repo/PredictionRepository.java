package ru.hockey.stats.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ru.hockey.stats.domain.Prediction;

import java.time.LocalDate;
import java.util.List;

public interface PredictionRepository extends JpaRepository<Prediction, Long> {

    List<Prediction> findByCalcRunId(Long calcRunId);

    /**
     * Замена прогнозов перед новой генерацией. Удаляем только строки затронутых матчей,
     * чтобы пересчёт одной лиги не стирал прогнозы другой.
     */
    @Modifying
    @Query("delete from Prediction p where p.game.id in :gameIds")
    void deleteForGames(List<Long> gameIds);

    @Query("""
            select p from Prediction p
            join fetch p.game g
            join fetch g.league
            where g.playDate >= :from
            order by g.playDate asc, p.roi desc
            """)
    List<Prediction> findUpcoming(LocalDate from);

    /** Прогнозы в диапазоне дат — чтобы не тянуть все 18000+ строк ради ближайших матчей. */
    @Query("""
            select p from Prediction p
            join fetch p.game g
            join fetch g.league
            where g.playDate between :from and :to
            order by g.playDate asc, p.roi desc
            """)
    List<Prediction> findBetween(LocalDate from, LocalDate to);

    @Query("""
            select p from Prediction p
            join fetch p.game g
            where g.playDate = :date
            order by g.playDate asc, p.roi desc
            """)
    List<Prediction> findByDate(LocalDate date);
}
