package ru.hockey.stats.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.Team;

import java.util.List;
import java.util.Optional;

public interface TeamRepository extends JpaRepository<Team, Long> {

    Optional<Team> findByLeagueAndName(League league, String name);

    Optional<Team> findByLeagueAndExternalId(League league, String externalId);

    List<Team> findByLeagueCodeOrderByName(String leagueCode);
}
