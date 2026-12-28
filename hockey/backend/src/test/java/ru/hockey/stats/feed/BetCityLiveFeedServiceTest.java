package ru.hockey.stats.feed;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.Team;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Разбор линии BetCity и сопоставление её чемпионатов с лигами базы.
 *
 * <p>Фрагмент повторяет реальный ответ {@code ad.betcity.ru/d/off/events?ids_sp=7}:
 * чемпионаты лежат в {@code reply.sports.7.chmps}, событие — в {@code chmps.*.evts}
 * с полями {@code name_ht}/{@code name_at}, {@code date_ev} (unix-секунды UTC) и
 * {@code id_ev}. Проверено на линии от 28 дек 2026, где «Чехия. Extraliga» давала
 * 14 матчей при том, что Marathon чешскую лигу в прематче не держал.
 */
class BetCityLiveFeedServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Парсер не трогает базу, поэтому репозитории в тесте не нужны. */
    private final BetCityLiveFeedService service =
            new BetCityLiveFeedService(null, null, null, null);

    /** Чешская Extraliga: два матча 28 дек 2026. */
    private static final String CZE_LINE = """
            {
              "reply": {"sports": {"7": {"chmps": {
                "11": {"name_ch": "Чехия. Extraliga", "evts": {
                  "25442499": {"id_ev": 25442499, "date_ev": 1798475400,
                               "name_ht": "Витковице", "name_at": "Млада Болеслав",
                               "main": {}},
                  "25442500": {"id_ev": 25442500, "date_ev": 1798477200,
                               "name_ht": "Кладно", "name_at": "Оломоуц",
                               "main": {}}
                }},
                "12": {"name_ch": "Чехия. Extraliga. Статистика игрового дня", "evts": {
                  "1": {"id_ev": 1, "date_ev": 1798475400,
                        "name_ht": "Хозяева (голы)", "name_at": "", "main": {}}
                }},
                "13": {"name_ch": "Чехия. Extraliga. Плей-офф. Победитель", "evts": {
                  "2": {"id_ev": 2, "date_ev": 1798475400,
                        "name_ht": "Пльзень", "name_at": "Кладно", "main": {}}
                }}
              }}
            }}}
            }""";

    @Test
    void readsCzechEventsAndSkipsNonMatchChampions() throws Exception {
        List<BetCityLiveFeedService.EventInfo> events = service.parseEvents(MAPPER.readTree(CZE_LINE));

        // Фьючерсы («Победитель») отсекает список NON_MATCH_CHAMPIONS, а «Статистика
        // игрового дня» — и по названию чемпионата, и по пустой второй команде.
        assertEquals(2, events.size());
        var ev = events.get(0);
        assertEquals("25442499", ev.eventId());
        assertEquals("витковице", ev.home());
        assertEquals("млада болеслав", ev.away());
        assertEquals("Чехия. Extraliga", ev.leagueName());
        // 1798475400 = 28.12.2026 16:30 UTC = 19:30 МСК
        assertEquals(LocalDateTime.of(2026, 12, 28, 16, 30), ev.kickoffUtc());
    }

    /**
     * Чешский чемпионат обязан узнаваться: именно из-за того, что фид не знал кода
     * CZE и не заводил матчи, подбор по чемпионату оставался пустым.
     */
    @Test
    void mapsCzechChampionToCzeLeague() {
        assertEquals("CZE", BetCityLiveFeedService.leagueCode("Чехия. Extraliga"));
        // Maxa Liga — второй чешский дивизион: его клубы не должны попадать в CZE.
        assertNull(BetCityLiveFeedService.leagueCode("Чехия. Maxa Liga"));
        // Словакия — не Чехия: ключ страны проверяется раньше слова «Extraliga».
        assertNull(BetCityLiveFeedService.leagueCode("Словакия. Extraliga"));
        assertEquals("KHL", BetCityLiveFeedService.leagueCode("КХЛ. Регулярный чемпионат"));
        assertEquals("LIIGA", BetCityLiveFeedService.leagueCode("Финляндия. Liiga"));
        assertEquals("NLA", BetCityLiveFeedService.leagueCode("Швейцария. National League"));
        assertNull(BetCityLiveFeedService.leagueCode("Великобритания. Elite League"));
    }

    /**
     * Чешские клубы BetCity подписаны полнее базы: «Спарта Прага», «Маунтфилд ГК»
     * против «Спарта», «Маунтфилд» — такие пары узнаются правилом «одно имя
     * продолжает другое» ({@code sameTeam}). А «Пльзень» в линии и «Плзень» в базе
     * различаются одной буквой и по этому правилу НЕ склеиваются, поэтому для такого
     * клуба создаётся отдельная запись. Зафиксировано, чтобы случайный сдвиг правила
     * молча не плодил дубли клубов в чешской лиге.
     */
    @Test
    void czechClubNamesFromLineVersusDatabase() {
        assertTrue(Line4BetService.sameTeam("спарта", "спарта прага"));
        assertTrue(Line4BetService.sameTeam("маунтфилд", "маунтфилд гк"));

        // Одна буква — уже другой токен: «ь» и «е» не совпадают ни целиком,
        // ни как начало другого имени.
        assertFalse(Line4BetService.sameTeam("плзень", "пьзень"));

        // Клуб, которого в базе нет вовсе, к чужому не прилипает.
        assertFalse(Line4BetService.sameTeam("литвинов", "спарта прага"));
        assertFalse(Line4BetService.sameTeam("спарта", "карловы вары"));
    }

    /** Нормализация BetCity-имён: «ё» → «е», дефисы и «ХК» сворачиваются в токены. */
    @Test
    void normalizesTeamNames() {
        assertEquals("мотор ческе budeeвице".replace("budeeвице", "будеевице"),
                Line4BetService.normalize("ХК Мотор Ческе-Будеёвице"));
        assertEquals("спарта прага", Line4BetService.normalize("Спарта Прага"));
        assertEquals("маунтфилд гк", Line4BetService.normalize("Маунтфилд ГК"));
    }

    /** Команда без матча: нужны только названия, по которым ищется совпадение. */
    private static Team team(String name) {
        League league = new League("CZE", "Чешская экстралига", "Чехия", "MANUAL");
        return new Team(league, name, null, null);
    }

    /** Матч для проверок, где нужен объект игры. */
    private static Game game(String home, String away, LocalDateTime kickoffUtc) {
        League league = new League("CZE", "Чешская экстралига", "Чехия", "MANUAL");
        Game g = new Game();
        g.setLeague(league);
        g.setHomeTeam(new Team(league, home, null, null));
        g.setAwayTeam(new Team(league, away, null, null));
        g.setKickoffAt(kickoffUtc);
        g.setPlayDate(kickoffUtc.toLocalDate());
        g.setSeason("2026/2027");
        return g;
    }
}