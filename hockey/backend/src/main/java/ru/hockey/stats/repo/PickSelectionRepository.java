package ru.hockey.stats.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.hockey.stats.domain.PickSelection;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface PickSelectionRepository extends JpaRepository<PickSelection, Long> {

    List<PickSelection> findByLeagueCode(String leagueCode);

    /**
     * Отметка на ту же ставку. team_ref у рынка матча пустой, а MySQL в уникальном
     * индексе считает пустые значения различными, поэтому защита от дублей — здесь.
     */
    Optional<PickSelection> findByLeagueCodeAndMethodAndMarketAndSideAndLineAndTeamRef(
            String leagueCode, String method, String market, String side,
            BigDecimal line, String teamRef);
}