package ru.hockey.stats.repo;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import ru.hockey.stats.domain.CalcRun;

import java.util.List;

public interface CalcRunRepository extends JpaRepository<CalcRun, Long> {

    List<CalcRun> findTop20ByOrderByIdDesc();

    List<CalcRun> findByLeagueCodeOrderByIdDesc(String leagueCode, Pageable pageable);
}
