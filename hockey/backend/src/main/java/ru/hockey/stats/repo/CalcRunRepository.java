package ru.hockey.stats.repo;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.hockey.stats.domain.CalcRun;

import java.util.List;

public interface CalcRunRepository extends JpaRepository<CalcRun, Long> {

    List<CalcRun> findTop20ByOrderByIdDesc();

    List<CalcRun> findByLeagueCodeOrderByIdDesc(String leagueCode, Pageable pageable);

    /**
     * Последнее завершённое исключение расчёта по методу (новые в начале). Нужно алертам
     * по просадке: им нужна статистика конкретного метода, а не срез по сезону.
     */
    @Query("""
            select r from CalcRun r
            where r.leagueCode = :league and r.method = :method and r.status = 'DONE'
            order by r.id desc
            """)
    List<CalcRun> findDoneByLeagueAndMethod(String league, String method, Pageable pageable);
}
