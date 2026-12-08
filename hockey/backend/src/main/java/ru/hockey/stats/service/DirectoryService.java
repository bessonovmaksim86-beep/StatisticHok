package ru.hockey.stats.service;

import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.Team;
import ru.hockey.stats.repo.LeagueRepository;
import ru.hockey.stats.repo.TeamRepository;

import java.util.List;
import java.util.Optional;

@Service
public class DirectoryService {

    private final LeagueRepository leagueRepo;
    private final TeamRepository teamRepo;

    public DirectoryService(LeagueRepository leagueRepo, TeamRepository teamRepo) {
        this.leagueRepo = leagueRepo;
        this.teamRepo = teamRepo;
    }

    @Transactional(readOnly = true)
    public List<League> leagues() {
        return leagueRepo.findAll();
    }

    @Transactional(readOnly = true)
    public List<Team> teams(String leagueCode) {
        return teamRepo.findByLeagueCodeOrderByName(leagueCode);
    }

    @Transactional(readOnly = true)
    public League requireLeague(String code) {
        return leagueRepo.findByCode(code)
                .orElseThrow(() -> new EntityNotFoundException("Лига " + code + " не найдена"));
    }

    @Transactional
    public League findOrCreateLeague(String code, String name, String country, String source) {
        Optional<League> existing = leagueRepo.findByCode(code);
        if (existing.isPresent()) {
            return existing.get();
        }
        League league = new League(code, name, country, source);
        return leagueRepo.save(league);
    }

    /**
     * Команда ищется по внешней основе и по названию. Название нормализуется,
     * потому что один и тот же клуб приходит то «Ак Барс», то «Ак Барс Казань».
     */
    @Transactional
    public Team findOrCreateTeam(League league, String name, String shortName, String externalId) {
        String normalized = normalize(name);
        if (externalId != null) {
            Optional<Team> byExternal = teamRepo.findByLeagueAndExternalId(league, externalId);
            if (byExternal.isPresent()) {
                return byExternal.get();
            }
        }
        for (Team t : teamRepo.findByLeagueCodeOrderByName(league.getCode())) {
            if (normalize(t.getName()).equals(normalized)) {
                if (externalId != null && t.getExternalId() == null) {
                    t.setExternalId(externalId);
                    teamRepo.save(t);
                }
                return t;
            }
        }
        Team team = new Team(league, name.trim(), shortName, externalId);
        return teamRepo.save(team);
    }

    static String normalize(String name) {
        return name.toLowerCase().trim()
                .replace(".", "")
                .replace("'", "")
                .replace("-", " ")
                .replaceAll("\\s+", " ");
    }
}
