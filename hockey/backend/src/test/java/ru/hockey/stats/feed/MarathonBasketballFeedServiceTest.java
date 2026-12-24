package ru.hockey.stats.feed;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.OddsLine;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Разбор JSON линии Marathon для баскетбола
 * ({@code /eag/event-line/api/v1/sports/by-slug/all-tournaments/prematch} и {@code /live}).
 *
 * <p>Фрагменты повторяют реальный ответ: турниры лежат в {@code itemMap}, а часть видов
 * спорта завёрнута в контейнер-группу со своим вложенным {@code itemMap}; расписание —
 * {@code prematchEvents}, живые матчи — {@code liveEvents}; коэффициент — дробь
 * {@code coeff.price = {n, d}} (десятичный равен {@code n/d + 1}).
 */
class MarathonBasketballFeedServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Парсер не трогает базу, поэтому репозитории в тесте не нужны. */
    private final MarathonBasketballFeedService service =
            new MarathonBasketballFeedService(null, null, null, null);

    /**
     * Линия с группой-контейнером: ACB (матч) и Бундеслига (только исход сезона).
     * Ставка на исход лиги имя пары команд не содержит и в матч превращаться не должна.
     */
    private static final String LIST = """
            {
              "itemIds": {"treeIds": [1]},
              "itemMap": {
                "64708": {
                  "name": "Группа",
                  "itemMap": {
                    "111095": {
                      "treeId": 111095,
                      "seo": {"champSlug": "spain-liga-acb-men"},
                      "prematchEvents": [
                        {
                          "eventId": 30701212,
                          "name": "Фильбао - Сарагоса",
                          "displayTime": 1765710000000,
                          "homeTeam": {"members": [{"name": "Фильбао"}]},
                          "awayTeam": {"members": [{"name": "Сарагоса"}]}
                        },
                        {
                          "eventId": 29181999,
                          "name": "Испания. Мужчины. Лига ACB. 2026/27",
                          "displayTime": 1765710000000,
                          "homeTeam": {"members": []},
                          "awayTeam": {"members": []}
                        }
                      ]
                    },
                    "111090": {
                      "treeId": 111090,
                      "seo": {"champSlug": "germany-bundesliga-men"},
                      "prematchEvents": []
                    },
                    "111080": {
                      "treeId": 111080,
                      "seo": {"champSlug": "france-lfb-women"},
                      "prematchEvents": [
                        {
                          "eventId": 111,
                          "name": "Бурж - Монпелье",
                          "displayTime": 1765710000000,
                          "homeTeam": {"members": [{"name": "Бурж"}]},
                          "awayTeam": {"members": [{"name": "Монпелье"}]}
                        }
                      ]
                    }
                  }
                }
              }
            }
            """;

    @Test
    void parsesMatchesFromNestedContainers() throws Exception {
        List<MarathonBasketballFeedService.EventInfo> events =
                service.parseEvents(MAPPER.readTree(LIST));

        assertEquals(1, events.size());
        MarathonBasketballFeedService.EventInfo ev = events.get(0);
        assertEquals(30701212L, ev.eventId());
        assertEquals("ACB", ev.leagueCode());
        assertEquals("Испания. Лига ACB", ev.leagueName());
        assertEquals("Испания", ev.country());
        assertEquals("Фильбао", ev.rawHome());
        assertEquals("Сарагоса", ev.rawAway());
        assertNotNull(ev.kickoffUtc());
    }

    @Test
    void skipsOutrightAndUnknownLeagues() throws Exception {
        List<MarathonBasketballFeedService.EventInfo> events =
                service.parseEvents(MAPPER.readTree(LIST));

        assertTrue(events.stream().noneMatch(e -> e.eventId() == 29181999L),
                "ставка на исход сезона не должна становиться матчем");
        assertTrue(events.stream().noneMatch(e -> "LFB".equals(e.leagueCode())),
                "женские турниры вне списка лиг игнорируются");
    }

    /** Живая линия: один матч идёт, другой закончен. */
    private static final String LIVE = """
            {
              "itemMap": {
                "111095": {
                  "treeId": 111095,
                  "seo": {"champSlug": "spain-liga-acb-men"},
                  "liveEvents": [
                    {
                      "eventId": 30692118,
                      "phase": {"phaseType": "Started", "partNumber": 2},
                      "matchScore": {
                        "main": {"home": "36", "away": "60"},
                        "parts": [{"home": "19", "away": "39"}, {"home": "17", "away": "21"}]
                      }
                    },
                    {
                      "eventId": 30691545,
                      "phase": {"phaseType": "Finished"},
                      "matchScore": {
                        "main": {"home": "84", "away": "76"},
                        "parts": [{"home": "19", "away": "17"}, {"home": "23", "away": "19"},
                                  {"home": "25", "away": "28"}, {"home": "17", "away": "12"}]
                      }
                    }
                  ]
                }
              }
            }
            """;

    @Test
    void liveEventsCarryScoreAndPhase() throws Exception {
        List<MarathonBasketballFeedService.LiveEvent> events =
                service.parseLive(MAPPER.readTree(LIVE));

        assertEquals(2, events.size());

        MarathonBasketballFeedService.LiveEvent started = events.get(0);
        assertEquals(30692118L, started.eventId());
        assertEquals(36, started.homeScore());
        assertEquals(60, started.awayScore());
        assertEquals(2, started.quarters().size());
        assertEquals("Started", started.phaseType());

        MarathonBasketballFeedService.LiveEvent finished = events.get(1);
        assertEquals("Finished", finished.phaseType());
        assertEquals(4, finished.quarters().size());
        assertEquals(25, finished.quarters().get(2)[0]);
    }

    /**
     * Рынки события. В реальном ответе {@code markets} и {@code selections} — объекты
     * с числовыми ключами, поэтому тест повторяет именно этот вид.
     */
    private static final String EVENT = """
            {
              "homeTeam": {"members": [{"name": "Фильбао"}]},
              "awayTeam": {"members": [{"name": "Сарагоса"}]},
              "markets": {
                "3787314364": {
                  "marketId": 3787314364,
                  "model": "MTCH_HB",
                  "selections": {
                    "8592210444": {"name": "Фильбао (-4.5)", "coeff": {"price": {"n": 9, "d": 10}}},
                    "8592210433": {"name": "Сарагоса (+4.5)", "coeff": {"price": {"n": 22, "d": 25}}}
                  }
                },
                "3787314370": {
                  "marketId": 3787314370,
                  "model": "MTCH_DNB",
                  "selections": {
                    "8592210450": {"name": "Фильбао", "coeff": {"price": {"n": 79, "d": 50}}},
                    "8592210451": {"name": "Сарагоса", "coeff": {"price": {"n": 129, "d": 100}}}
                  }
                },
                "3787314380": {
                  "marketId": 3787314380,
                  "model": "MTCH_TTLG",
                  "selections": {
                    "8592210460": {"name": "Больше 183.5", "coeff": {"price": {"n": 19, "d": 20}}},
                    "8592210461": {"name": "Меньше 183.5", "coeff": {"price": {"n": 21, "d": 20}}}
                  }
                },
                "3787314390": {
                  "marketId": 3787314390,
                  "model": "MTCH_T2TTLG",
                  "selections": {
                    "8592210470": {"name": "Больше 88.5", "coeff": {"price": {"n": 95, "d": 100}}}
                  }
                }
              }
            }
            """;

    @Test
    void parsesMarketsIntoOurLines() throws Exception {
        Game game = new Game();
        game.setId(1L);

        List<OddsLine> lines = service.parseMarkets(MAPPER.readTree(EVENT), game);

        // 2 (фора) + 2 (победитель) + 2 (тотал) + 1 (индивидуальный тотал) = 7.
        assertEquals(7, lines.size());

        OddsLine home = find(lines, "MATCH_RESULT", "HOME_WIN");
        assertNotNull(home);
        // 79/50 + 1 = 2.58
        assertEquals(0, home.getCoef().compareTo(new java.math.BigDecimal("2.58")));

        OddsLine total = find(lines, "TOTAL", "OVER");
        assertNotNull(total);
        assertEquals(0, total.getLine().compareTo(new java.math.BigDecimal("183.5")));

        OddsLine teamTotal = find(lines, "TEAM_TOTAL", "OVER");
        assertNotNull(teamTotal);
        // T2 — командный тотал гостей.
        assertEquals("AWAY", teamTotal.getTeamRef());

        OddsLine handicap = find(lines, "HANDICAP", "AWAY");
        assertNotNull(handicap);
        // Фора гостей +4.5 от лица хозяев — это −4.5.
        assertEquals(0, handicap.getLine().compareTo(new java.math.BigDecimal("-4.5")));
    }

    @Test
    void unknownModelsAreIgnored() throws Exception {
        Game game = new Game();
        game.setId(1L);
        List<OddsLine> lines = service.parseMarkets(MAPPER.readTree("""
                {"markets": {"1": {"model": "MTCH_OUTRIGHT", "selections": {
                  "1": {"name": "Фильбао", "coeff": {"price": {"n": 95, "d": 100}}}
                }}}}
                """), game);
        assertTrue(lines.isEmpty());
    }

    @Test
    void brokenCoefficientIsIgnored() {
        assertNull(MarathonBasketballFeedService.parseNumber("Без числа"));
        assertNull(MarathonBasketballFeedService.parseHandicap("Без скобок"));
    }

    private static OddsLine find(List<OddsLine> lines, String market, String side) {
        return lines.stream()
                .filter(l -> market.equals(l.getMarket()) && side.equals(l.getSide()))
                .findFirst()
                .orElse(null);
    }
}