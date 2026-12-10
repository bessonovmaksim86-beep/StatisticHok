package ru.hockey.stats.feed;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.domain.Team;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Разбор JSON API линии Marathon
 * ({@code /eag/event-line/api/v1/sports/by-slug/all-tournaments/prematch}).
 *
 * <p>Фрагменты повторяют реальный ответ: события лежат в {@code itemMap.*.tournament.prematchEvents},
 * время начала — {@code displayTime} в миллисекундах UTC, коэффициент — дробь
 * {@code coeff.price = {n, d}} (десятичный равен {@code n/d + 1}), рынки — {@code markets}
 * с моделями {@code MTCH_R}, {@code MTCH_TTLG}, {@code MTCH_T1TTLG}, {@code MTCH_HB} и т.д.
 */
class MarathonLiveFeedServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Парсер не трогает базу, поэтому репозитории в тесте не нужны. */
    private final MarathonLiveFeedService service =
            new MarathonLiveFeedService(null, null, null, null);

    /** Ответ линии с одним событием КХЛ: «Адмирал - Амур» 15.12.2026 09:30 UTC. */
    private static final String LIST = """
            {
              "itemIds": {"treeIds": [52309]},
              "itemMap": {
                "52309": {
                  "tournament": {
                    "name": "КХЛ",
                    "seo": {"champSlug": "khl"},
                    "prematchEvents": [
                      {
                        "eventId": 30009162,
                        "treeId": 33025396,
                        "displayTime": 1797327000000,
                        "name": "Адмирал - Амур",
                        "seo": {"matchSlug": "admiral-vs-amur"},
                        "homeTeam": {"members": [{"name": "Адмирал"}]},
                        "awayTeam": {"members": [{"name": "Амур"}]}
                      }
                    ]
                  }
                }
              }
            }""";

    @Test
    void readsEventsFromApiResponse() throws Exception {
        List<MarathonLiveFeedService.EventInfo> events = service.parseEvents(MAPPER.readTree(LIST));

        assertEquals(1, events.size());
        var ev = events.get(0);
        assertEquals(30009162, ev.eventId());
        assertEquals(33025396, ev.treeId());
        assertEquals("адмирал", ev.home());
        assertEquals("амур", ev.away());
        assertEquals("khl", ev.leagueKey());
        assertEquals("КХЛ", ev.leagueName());
        assertEquals("Адмирал", ev.rawHome());
        // 1797327000000 мс = 15.12.2026 09:30 UTC = 12:30 МСК
        assertEquals(LocalDateTime.of(2026, 12, 15, 9, 30), ev.kickoffUtc());
        assertEquals(LocalDateTime.of(2026, 12, 15, 12, 30), ev.kickoffMsk());
    }

    @Test
    void ignoresTournamentsWithoutPrematchEvents() throws Exception {
        String empty = """
                {"itemMap": {"1": {"type": "FullContainerTournaments",
                  "tournament": {"name": "Сборные", "seo": {"champSlug": "national"}}}}}""";

        assertTrue(service.parseEvents(MAPPER.readTree(empty)).isEmpty());
    }

    /** Ответ события: рынки с коэффициентами-дробями. */
    private static final String EVENT = """
            {
              "homeTeam": {"members": [{"name": "Адмирал"}]},
              "awayTeam": {"members": [{"name": "Амур"}]},
              "markets": {
                "1": {"model": "MTCH_R", "selections": {
                  "1": {"name": "Амур (победа)", "coeff": {"price": {"n": 29, "d": 20}}},
                  "2": {"name": "Адмирал (победа)", "coeff": {"price": {"n": 38, "d": 25}}},
                  "3": {"name": "Ничья", "coeff": {"price": {"n": 31, "d": 10}}}
                }},
                "2": {"model": "MTCH_DC", "selections": {
                  "1": {"name": "Адмирал (победа) или ничья", "coeff": {"price": {"n": 14, "d": 25}}}
                }},
                "3": {"model": "MTCH_TTLG", "selections": {
                  "1": {"name": "Меньше 5.5", "coeff": {"price": {"n": 13, "d": 20}}},
                  "2": {"name": "Больше 5.5", "coeff": {"price": {"n": 31, "d": 25}}},
                  "3": {"name": "Больше 6", "coeff": {"price": {"n": 7, "d": 10}}}
                }},
                "4": {"model": "MTCH_T1TTLG", "selections": {
                  "1": {"name": "Меньше 2.5", "coeff": {"price": {"n": 23, "d": 20}}},
                  "2": {"name": "Больше 2.5", "coeff": {"price": {"n": 7, "d": 10}}},
                  "3": {"name": "Больше 2", "coeff": {"price": {"n": 3, "d": 5}}}
                }},
                "5": {"model": "MTCH_T2TTLG", "selections": {
                  "1": {"name": "Меньше 3.5", "coeff": {"price": {"n": 8, "d": 5}}}
                }},
                "6": {"model": "MTCH_HB", "selections": {
                  "1": {"name": "Адмирал (-1.5)", "coeff": {"price": {"n": 23, "d": 20}}},
                  "2": {"name": "Амур (+1.5)", "coeff": {"price": {"n": 7, "d": 10}}},
                  "3": {"name": "Адмирал (0)", "coeff": {"price": {"n": 9, "d": 10}}}
                }},
                "7": {"model": "MTCH_T12G", "selections": {
                  "1": {"name": "Да", "coeff": {"price": {"n": 1, "d": 10}}},
                  "2": {"name": "Нет", "coeff": {"price": {"n": 4, "d": 1}}}
                }}
              }
            }""";

    @Test
    void readsSupportedMarketsFromEvent() throws Exception {
        List<OddsLine> lines = service.parseMarkets(MAPPER.readTree(EVENT), null);

        Map<String, OddsLine> byKey = lines.stream().collect(Collectors.toMap(
                l -> l.getMarket() + "|" + l.getSide() + "|" + l.getLine().toPlainString()
                        + "|" + (l.getTeamRef() == null ? "" : l.getTeamRef()),
                l -> l, (a, b) -> a));

        // 38/25 + 1 = 2.52 (хозяин), 29/20 + 1 = 2.45 (гость), 31/10 + 1 = 4.10 (ничья)
        assertEquals(2.52, byKey.get("MATCH_RESULT|HOME_WIN|0.50|").getCoef().doubleValue(), 0.0001);
        assertEquals(2.45, byKey.get("MATCH_RESULT|AWAY_WIN|0.50|").getCoef().doubleValue(), 0.0001);
        assertEquals(4.10, byKey.get("MATCH_RESULT|DRAW|0.50|").getCoef().doubleValue(), 0.0001);

        // 13/20 + 1 = 1.65, 31/25 + 1 = 2.24
        assertEquals(1.65, byKey.get("TOTAL|UNDER|5.50|").getCoef().doubleValue(), 0.0001);
        assertEquals(2.24, byKey.get("TOTAL|OVER|5.50|").getCoef().doubleValue(), 0.0001);

        // 23/20 + 1 = 2.15, 7/10 + 1 = 1.70
        assertEquals(2.15, byKey.get("TEAM_TOTAL|UNDER|2.50|HOME").getCoef().doubleValue(), 0.0001);
        assertEquals(1.70, byKey.get("TEAM_TOTAL|OVER|2.50|HOME").getCoef().doubleValue(), 0.0001);
        assertEquals(2.60, byKey.get("TEAM_TOTAL|UNDER|3.50|AWAY").getCoef().doubleValue(), 0.0001);

        // Фора: у хозяев -1.5, у гостей (+1.5) — в базе хранится фора хозяев со знаком.
        assertEquals(2.15, byKey.get("HANDICAP|HOME|-1.50|").getCoef().doubleValue(), 0.0001);
        assertEquals(1.70, byKey.get("HANDICAP|AWAY|-1.50|").getCoef().doubleValue(), 0.0001);

        // «Обе забьют»: Да = 1/10 + 1 = 1.10, Нет = 4/1 + 1 = 5.00
        assertEquals(1.10, byKey.get("BOTH_SCORE|OVER|0.50|").getCoef().doubleValue(), 0.0001);
        assertEquals(5.00, byKey.get("BOTH_SCORE|UNDER|0.50|").getCoef().doubleValue(), 0.0001);

        // Двойной шанс, целые тоталы и нулевая фора в подбор не входят:
        // MATCH_RESULT 3 + TOTAL 2 + TEAM_TOTAL 3 + HANDICAP 2 + BOTH_SCORE 2 = 12
        assertEquals(12, lines.size());
    }

    @Test
    void parsesNumberFromSelectionName() {
        assertEquals(new BigDecimal("5.5"), MarathonLiveFeedService.parseNumber("Меньше 5.5"));
        assertEquals(new BigDecimal("6"), MarathonLiveFeedService.parseNumber("Больше 6"));
        assertEquals(new BigDecimal("1.5"), MarathonLiveFeedService.parseNumber("Больше 1,5"));
        assertNull(MarathonLiveFeedService.parseNumber("Ничья"));
    }

    @Test
    void parsesHandicapFromParentheses() {
        assertEquals(new BigDecimal("-1.5"), MarathonLiveFeedService.parseHandicap("Адмирал (-1.5)"));
        assertEquals(new BigDecimal("1"), MarathonLiveFeedService.parseHandicap("Амур (+1)"));
        assertNull(MarathonLiveFeedService.parseHandicap("Ничья"));
    }

    @Test
    void matchesGameByTeamNamesWithDifferentCitySuffix() {
        // В базе команда с городом, у Marathon — только название клуба.
        Game game = game("Авангард", "Амур Хабаровск", LocalDateTime.of(2026, 12, 6, 11, 0));
        var ev = event("Авангард", "Амур", LocalDateTime.of(2026, 12, 6, 11, 0));

        Map<String, List<Game>> index = Map.of("авангард", List.of(game));

        assertSame(game, service.chooseGame(index, ev));
    }

    @Test
    void prefersClosestKickoffWhenTeamPairRepeats() {
        Game early = game("Авангард", "Амур", LocalDateTime.of(2026, 12, 6, 11, 0));
        Game later = game("Авангард", "Амур", LocalDateTime.of(2026, 12, 20, 11, 0));
        var ev = event("Авангард", "Амур", LocalDateTime.of(2026, 12, 6, 11, 0));

        Map<String, List<Game>> index = Map.of("авангард", List.of(early, later));

        assertSame(early, service.chooseGame(index, ev));
    }

    @Test
    void rejectsGameTooFarFromEventTime() {
        // Тот же состав, но начало расходится на сутки — это другой матч.
        Game wrongDay = game("Авангард", "Амур", LocalDateTime.of(2026, 12, 7, 11, 0));
        var ev = event("Авангард", "Амур", LocalDateTime.of(2026, 12, 6, 11, 0));

        Map<String, List<Game>> index = Map.of("авангард", List.of(wrongDay));

        assertNull(service.chooseGame(index, ev));
    }

    /**
     * Marathon подписывает клубы полнонее, чем база: «ЕРК Ингольштадт» против
     * «Ингольштадт», «Ред Булл Мюнхен» против «Мюнхен», «Левен Франкфурт» против
     * «Франкфурт Лёвен». По общему уникальному слову такие названия должны узнаваться,
     * иначе для клуба заводилась бы пустая запись и матч оставался без прогноза.
     */
    @Test
    void recognizesTeamByWordUniqueToLeague() {
        List<Team> del = List.of(team("Ингольштадт"), team("Мюнхен"), team("Франкфурт Лёвен"),
                team("Адлер Мангейм"), team("Кёльнер Хайе"));

        assertSame(del.get(0), MarathonLiveFeedService.matchByUniqueWord(del, "ерк ингольштадт"));
        assertSame(del.get(1), MarathonLiveFeedService.matchByUniqueWord(del, "ред булл мюнхен"));
        assertSame(del.get(2), MarathonLiveFeedService.matchByUniqueWord(del, "лебен франкфурт"));
        // Совсем чужой клуб выдумывать нечем.
        assertNull(MarathonLiveFeedService.matchByUniqueWord(del, "крефельд пингвин"));
    }

    /** Общее слово у нескольких команд лиги не решает: «Динамо» в лиге бывает не одно. */
    @Test
    void ambiguousWordDoesNotMatch() {
        List<Team> khl = List.of(team("Динамо Минск"), team("Динамо Москва"), team("СКА"));

        assertNull(MarathonLiveFeedService.matchByUniqueWord(khl, "динамо рига"));
        // А город уточняет команду однозначно.
        assertSame(khl.get(1), MarathonLiveFeedService.matchByUniqueWord(khl, "динамо москва"));
    }

    /** Короткие токены («ХК», «Айс») носят десятки клубов — по ним не сравниваем. */
    @Test
    void shortWordsAreIgnored() {
        List<Team> vhl = List.of(team("ХК Рязань"), team("ХК Норильск"));

        assertNull(MarathonLiveFeedService.matchByUniqueWord(vhl, "хк тамбов"));
    }

    /**
     * Батч рынков: тело запроса — список treeId, а длинный список режется на куски,
     * чтобы один ответ не разрастался на всю линию.
     */
    @Test
    void buildsBatchBodyAndSplitsTreeIds() {
        assertEquals("{\"eventTreeIds\":[1,2,3]}",
                MarathonLiveFeedService.batchBody(List.of(1L, 2L, 3L)));

        List<List<Long>> chunks = MarathonLiveFeedService.partition(List.of(1L, 2L, 3L, 4L, 5L), 2);
        assertEquals(3, chunks.size());
        assertEquals(List.of(1L, 2L), chunks.get(0));
        assertEquals(List.of(5L), chunks.get(2));
        assertTrue(MarathonLiveFeedService.partition(List.of(), 10).isEmpty());
    }

    /** Событие с фиксированным временем: тесты матчинга не должны зависеть от даты запуска. */
    private static MarathonLiveFeedService.EventInfo event(String home, String away, LocalDateTime kickoffUtc) {
        return new MarathonLiveFeedService.EventInfo(1, 1,
                MarathonLiveFeedService.normalize(home), MarathonLiveFeedService.normalize(away),
                home, away, "khl", "КХЛ",
                kickoffUtc.plusHours(3), kickoffUtc, "x", home + " - " + away);
    }

    private static Game game(String home, String away, LocalDateTime kickoffUtc) {
        League league = new League("KHL", "КХЛ", "Россия", "MANUAL");
        Team h = new Team(league, home, null, null);
        Team a = new Team(league, away, null, null);
        Game g = new Game();
        g.setLeague(league);
        g.setHomeTeam(h);
        g.setAwayTeam(a);
        g.setKickoffAt(kickoffUtc);
        g.setPlayDate(kickoffUtc.toLocalDate());
        g.setSeason("2026/2027");
        return g;
    }

    /** Команда без матча: нужны только названия, по которым ищется совпадение. */
    private static Team team(String name) {
        League league = new League("DEL", "DEL", null, "MANUAL");
        return new Team(league, name, null, null);
    }
}
