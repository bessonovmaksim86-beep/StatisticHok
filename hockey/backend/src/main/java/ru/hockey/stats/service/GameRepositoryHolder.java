package ru.hockey.stats.service;

import org.springframework.stereotype.Component;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.Team;
import ru.hockey.stats.repo.GameRepository;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Вставка/обновление матча по естественному ключу (лига, дата, хозяева, гости).
 *
 * Вынесено из импортёров, чтобы одинаково обрабатывать повторные запуски:
 * матч не дублируется, а получает актуальный счёт.
 */
@Component
public class GameRepositoryHolder {

    private final GameRepository gameRepo;

    public GameRepositoryHolder(GameRepository gameRepo) {
        this.gameRepo = gameRepo;
    }

    public enum UpsertResult { CREATED, UPDATED }

    public UpsertResult upsert(League league, LocalDate date, Team home, Team away,
                               int homeScore, int awayScore) {
        Optional<Game> existing = gameRepo.findFirstByLeagueCodeAndPlayDateAndHomeTeamAndAwayTeam(
                league.getCode(), date, home, away);

        Game game = existing.orElseGet(Game::new);
        boolean created = existing.isEmpty();

        game.setLeague(league);
        game.setSeason(seasonOf(date));
        game.setPlayDate(date);
        game.setHomeTeam(home);
        game.setAwayTeam(away);
        game.setHomeScore(homeScore);
        game.setAwayScore(awayScore);
        game.setStatus(Game.FINAL);
        game.setSource("IMPORT_OLD");
        gameRepo.save(game);

        return created ? UpsertResult.CREATED : UpsertResult.UPDATED;
    }

    static String seasonOf(LocalDate date) {
        int year = date.getMonthValue() >= 7 ? date.getYear() : date.getYear() - 1;
        return year + "/" + (year + 1);
    }
}
