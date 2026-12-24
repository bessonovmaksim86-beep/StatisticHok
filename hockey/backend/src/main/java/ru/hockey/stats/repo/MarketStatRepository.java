package ru.hockey.stats.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.hockey.stats.domain.MarketStat;

import java.math.BigDecimal;
import java.util.List;

public interface MarketStatRepository extends JpaRepository<MarketStat, Long> {

    List<MarketStat> findByCalcRunId(Long calcRunId);

    /**
     * Статистика последнего расчёта лиги/метода по выбранному сезону.
     *
     * Один прогон содержит срезы сразу по нескольким сезонам (поле season), поэтому
     * фильтр по сезону обязателен: без него в выдаче были бы дубли одних и тех же
     * рынков из разных сезонов.
     *
     * Пустой {@code method} означает «все методы»: тогда берутся последние прогоны
     * каждого метода лиги (max(id) в разрезе метода), и в выдаче идут рынки всех
     * источников сразу — их фильтрует уже интерфейс.
     */
    @Query("""
            select s from MarketStat s
            where s.calcRun.id in (
                select max(r.id) from CalcRun r
                where r.leagueCode = :league and r.status = 'DONE'
                  and (:method = '' or r.method = :method)
                group by r.method
            )
              and (:season = '' or s.season = :season)
            order by s.method asc, s.roi desc
            """)
    List<MarketStat> findLatestFor(String league, String method, String season);

    /** Все рынки последнего прогона без фильтра по сезону — нужно для прогнозов. */
    default List<MarketStat> findLatestFor(String league, String method) {
        return findLatestFor(league, method, "");
    }

    /**
     * Сезоны, по которым есть статистика в последнем расчёте лиги/метода (новые в начале).
     * Пустой метод — сезоны по всем методам лиги.
     */
    @Query("""
            select distinct s.season from MarketStat s
            where s.calcRun.id in (
                select max(r.id) from CalcRun r
                where r.leagueCode = :league and r.status = 'DONE'
                  and (:method = '' or r.method = :method)
                group by r.method
            )
              and s.season <> ''
            order by s.season desc
            """)
    List<String> findLatestSeasons(String league, String method);

    /**
     * Динамика одного рынка по сезонам: сезон → ROI. Позволяет увидеть, как смещалась
     * закономерность между прошлым и текущим сезоном.
     */
    @Query("""
            select s.season as season, s.roi as roi, s.wins as wins, s.losses as losses
            from MarketStat s
            where s.calcRun.id = (
                select r.id from CalcRun r
                where r.leagueCode = :league and r.method = :method and r.status = 'DONE'
                order by r.id desc limit 1
            )
              and s.market = :market and s.side = :side and s.line = :line
              and ((:teamRef is null and s.teamRef is null) or s.teamRef = :teamRef)
              and s.season <> ''
            order by s.season desc
            """)
    List<SeasonPoint> roiBySeason(String league, String method, String market,
                                  String side, BigDecimal line, String teamRef);

    interface SeasonPoint {
        String getSeason();

        BigDecimal getRoi();

        int getWins();

        int getLosses();
    }

    @Query("""
            select s.roi from MarketStat s
            join s.calcRun r
            where r.leagueCode = :league and s.method = :method
              and s.market = :market and s.side = :side and s.line = :line and r.status = 'DONE'
            order by r.id desc
            limit :depth
            """)
    List<BigDecimal> roiHistory(String league, String method, String market,
                                String side, BigDecimal line, int depth);
}
