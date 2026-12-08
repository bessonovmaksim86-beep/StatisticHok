package ru.hockey.stats.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.Team;
import ru.hockey.stats.repo.GameRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Запись разобранных матчей в базу.
 *
 * Дубликаты в исходном проекте удалялись постфактум методом deleteP() с самообъединением
 * таблицы (DELETE r1 FROM new_table r1 INNER JOIN new_table r2 WHERE r1.date1 = r2.date1 AND ...).
 * Здесь дубликат отсекается на входе по уникальному ключу (лига, дата, хозяева, гости),
 * а повторная вставка того же матча обновляет счёт вместо создания второй строки.
 */
@Service
public class ImportService {

    private final MatchTextParser parser;
    private final DirectoryService directory;
    private final GameRepository gameRepo;

    public ImportService(MatchTextParser parser, DirectoryService directory, GameRepository gameRepo) {
        this.parser = parser;
        this.directory = directory;
        this.gameRepo = gameRepo;
    }

    public record ImportReport(int created, int updated, int unchanged, List<String> errors) {
    }

    /** Предпросмотр: разбор без записи в базу. */
    public MatchTextParser.ParseOutcome preview(String text) {
        return parser.parse(text);
    }

    @Transactional
    public ImportReport commit(String leagueCode, String leagueName, String country, String text) {
        MatchTextParser.ParseOutcome outcome = parser.parse(text);
        List<String> errors = new ArrayList<>(outcome.errors());
        League league = directory.findOrCreateLeague(leagueCode,
                leagueName == null || leagueName.isBlank() ? leagueCode : leagueName,
                country == null ? "" : country, "MANUAL");

        int created = 0;
        int updated = 0;
        int unchanged = 0;

        for (ParsedMatch m : outcome.matches()) {
            try {
                LocalDate date = LocalDate.parse(m.date());
                Team home = directory.findOrCreateTeam(league, m.home(), null, null);
                Team away = directory.findOrCreateTeam(league, m.away(), null, null);

                Optional<Game> existing = gameRepo
                        .findFirstByLeagueCodeAndPlayDateAndHomeTeamAndAwayTeam(
                                league.getCode(), date, home, away);

                Game game = existing.orElseGet(Game::new);
                boolean isNew = existing.isEmpty();
                boolean changed = isNew
                        || !java.util.Objects.equals(game.getHomeScore(), m.totalHome())
                        || !java.util.Objects.equals(game.getAwayScore(), m.totalAway());

                game.setLeague(league);
                game.setSeason(seasonOf(date));
                game.setPlayDate(date);
                game.setHomeTeam(home);
                game.setAwayTeam(away);
                game.setHomeScore(m.totalHome());
                game.setAwayScore(m.totalAway());
                game.setStatus(Game.FINAL);
                game.setSource("MANUAL");
                if (m.hasPeriods()) {
                    game.getPeriods().clear();
                    for (int i = 0; i < m.periods().size(); i++) {
                        game.addPeriod(i + 1, m.periods().get(i)[0], m.periods().get(i)[1]);
                    }
                }
                gameRepo.save(game);

                if (isNew) {
                    created++;
                } else if (changed) {
                    updated++;
                } else {
                    unchanged++;
                }
            } catch (Exception e) {
                errors.add(m.date() + " " + m.home() + " - " + m.away() + ": " + e.getMessage());
            }
        }
        return new ImportReport(created, updated, unchanged, errors);
    }

    static String seasonOf(LocalDate date) {
        int year = date.getMonthValue() >= 7 ? date.getYear() : date.getYear() - 1;
        return year + "/" + (year + 1);
    }
}
