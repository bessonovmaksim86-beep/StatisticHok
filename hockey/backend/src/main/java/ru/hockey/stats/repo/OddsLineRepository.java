package ru.hockey.stats.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.hockey.stats.domain.OddsLine;

import java.util.List;

public interface OddsLineRepository extends JpaRepository<OddsLine, Long> {

    List<OddsLine> findByGameId(Long gameId);

    List<OddsLine> findByGameIdIn(List<Long> gameIds);
}
