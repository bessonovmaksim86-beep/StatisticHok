package ru.hockey.stats.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.Team;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Разовая миграция матчей из старой базы (дамп Dump20260115, таблица new_table)
 * в новую схему hockey_stats.
 *
 * Старая таблица хранила матч в одной строке: date1, command1/command2 и четыре пары
 * голов по периодам. Счёт восстанавливается как сумма c1p1..c1p4 / c2p1..c2p4.
 * Подключение к старой базе — отдельным JDBC-соединением, чтобы не заводить второй
 * DataSource в контексте Spring ради одной операции.
 */
@Service
public class OldDataImporter {

    private static final Logger log = LoggerFactory.getLogger(OldDataImporter.class);

    private final DirectoryService directory;
    private final GameRepositoryHolder games;

    /** Подключение к старой базе. Пусто — импорт недоступен. */
    @Value("${import.old.url:}")
    private String oldUrl;

    @Value("${import.old.user:root}")
    private String oldUser;

    @Value("${import.old.password:}")
    private String oldPassword;

    public OldDataImporter(DirectoryService directory, GameRepositoryHolder games) {
        this.directory = directory;
        this.games = games;
    }

    public record ImportReport(int created, int updated, int skipped, int errors) {
    }

    public boolean isConfigured() {
        return oldUrl != null && !oldUrl.isBlank();
    }

    /**
     * Читает все матчи из new_table старой базы и переносит их в новую схему.
     * Повторный запуск безопасен: матч ищется по (лига, дата, хозяева, гости),
     * и при совпадении обновляется счёт, а не создаётся дубль.
     */
    @Transactional
    public ImportReport importFromOld() {
        if (!isConfigured()) {
            throw new IllegalStateException(
                    "Не задан адрес старой базы. Укажите import.old.url в application.yml "
                            + "или переменную IMPORT_OLD_URL");
        }

        List<OldMatch> rows = readOldMatches();
        int created = 0, updated = 0, skipped = 0, errors = 0;

        for (OldMatch m : rows) {
            try {
                LocalDate date = LocalDate.parse(m.date());
                String code = mapLeague(m.league());
                League league = directory.findOrCreateLeague(code, displayName(code), countryOf(code), "IMPORT");

                Team home = directory.findOrCreateTeam(league, m.home().trim(), null, null);
                Team away = directory.findOrCreateTeam(league, m.away().trim(), null, null);

                // Старая таблица иногда содержала матчи с нулевым счётом на обе стороны —
                // это заглушки, а не сыгранные игры. Такие строки пропускаем.
                if (m.homeScore() == 0 && m.awayScore() == 0) {
                    skipped++;
                    continue;
                }

                var result = games.upsert(league, date, home, away, m.homeScore(), m.awayScore());
                if (result == GameRepositoryHolder.UpsertResult.CREATED) {
                    created++;
                } else {
                    updated++;
                }
            } catch (Exception e) {
                errors++;
                log.warn("Строка не перенесена ({} {} - {}): {}", m.date(), m.home(), m.away(), e.getMessage());
            }
        }
        log.info("Импорт из старой базы: новых {}, обновлено {}, пропущено {}, ошибок {}",
                created, updated, skipped, errors);
        return new ImportReport(created, updated, skipped, errors);
    }

    private List<OldMatch> readOldMatches() {
        List<OldMatch> rows = new ArrayList<>();
        String sql = """
                SELECT date1, command1, command2, liga,
                       COALESCE(c1p1,0)+COALESCE(c1p2,0)+COALESCE(c1p3,0)+COALESCE(c1p4,0) AS s1,
                       COALESCE(c2p1,0)+COALESCE(c2p2,0)+COALESCE(c2p3,0)+COALESCE(c2p4,0) AS s2
                FROM new_table
                WHERE date1 IS NOT NULL AND command1 IS NOT NULL AND command2 IS NOT NULL
                ORDER BY date1
                """;
        try (Connection conn = DriverManager.getConnection(oldUrl, oldUser, oldPassword);
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                rows.add(new OldMatch(
                        rs.getDate("date1").toLocalDate().toString(),
                        rs.getString("command1"),
                        rs.getString("command2"),
                        rs.getInt("s1"),
                        rs.getInt("s2"),
                        rs.getString("liga")));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось прочитать старую базу: " + e.getMessage(), e);
        }
        log.info("Из старой базы прочитано матчей: {}", rows.size());
        return rows;
    }

    /** Названия лиг в старой базе — трёхбуквенные аббревиатуры кириллицей. */
    static String mapLeague(String liga) {
        if (liga == null) {
            return "OTHER";
        }
        String code = liga.trim();
        if (code.isEmpty()) {
            return "OTHER";
        }
        // Финская лига в дампе записана и латиницей («SM-Liiga»), и кириллицей («SM-лига»).
        // Без проверки кириллический вариант уходил в OTHER, и матчи терялись среди чешских.
        if (code.toLowerCase().startsWith("sm-")) {
            return "LIIGA";
        }
        return switch (code) {
            case "КХЛ" -> "KHL";
            case "АХЛ" -> "AHL";
            case "ВХЛ" -> "VHL";
            case "SHL" -> "SHL";
            case "ДЕЛ", "DEL" -> "DEL";
            case "ВШЛ", "NLA" -> "NLA";
            case "Казахстан" -> "KAZ";
            default -> code.length() <= 4 ? code.toUpperCase() : "OTHER";
        };
    }

    private static String displayName(String code) {
        return switch (code) {
            case "KHL" -> "КХЛ";
            case "AHL" -> "АХЛ";
            case "VHL" -> "ВХЛ";
            case "LIIGA" -> "SM-Liiga";
            case "DEL" -> "DEL";
            case "NLA" -> "NLA";
            case "KAZ" -> "Казахстан";
            default -> code;
        };
    }

    private static String countryOf(String code) {
        return switch (code) {
            case "KHL", "VHL" -> "Россия";
            case "AHL" -> "США/Канада";
            case "SHL" -> "Швеция";
            case "LIIGA" -> "Финляндия";
            case "DEL" -> "Германия";
            case "NLA" -> "Швейцария";
            case "KAZ" -> "Казахстан";
            default -> "";
        };
    }

    record OldMatch(String date, String home, String away, int homeScore, int awayScore, String league) {
    }
}
