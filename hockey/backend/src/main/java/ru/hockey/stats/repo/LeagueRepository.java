package ru.hockey.stats.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.Team;

import java.util.List;
import java.util.Optional;

public interface LeagueRepository extends JpaRepository<League, Long> {

    Optional<League> findByCode(String code);
}
