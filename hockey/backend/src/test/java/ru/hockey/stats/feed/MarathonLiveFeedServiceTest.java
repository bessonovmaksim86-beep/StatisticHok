package ru.hockey.stats.feed;

import org.junit.jupiter.api.Test;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.domain.Team;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Разбор страницы линии Marathon (https://marathonbet.ru/su/betting/Ice+Hockey/).
 * Фрагменты повторяют реальную разметку: событие — {@code div.bg.coupon-row} с
 * атрибутами data-event-*, время — {@code div.date-wrapper}, коэффициенты —
 * {@code td} с {@code data-selection-key} и {@code data-selection-price}.
 */
class MarathonLiveFeedServiceTest {

    /** Парсер не трогает базу, поэтому репозитории в тесте не нужны. */
    private final MarathonLiveFeedService service =
            new MarathonLiveFeedService(null, null, null, null);

    /** Событие ровно в том виде, в каком оно приходит с главной страницы линии. */
    private static final String EVENT = """
            <div class="bg coupon-row" data-event-eventId="30008072" data-event-treeId="33024079"
             data-event-name="Авангард - Амур" data-live="false"
             data-event-path="Ice+Hockey/KHL/Avangard+vs+Amur+-+33024079">
                <table class="coupon-row-item">
             <tbody>
                   <tr  data-mutable-id="sub-row-2" class="sub-row" >
            <td class="first  member-area   ">
            <div class="event-grid event-grid_default event-grid_prematch">
               <div class="multiple-row">
               <div class="player-row player1">
             <div data-members="true" class="command">
              <b class="member-number">1.</b>
             <div class="member-name today-member-name  nowrap ">
              <a class="member-link" href="/su/betting/Ice+Hockey/KHL/Avangard+vs+Amur+-+33024079">
              <span data-member-link="true">Авангард</span>
              </a>
              </div>
             </div>
             </div>
               <div class="date date-short">
             <div class="date-wrapper">14:00</div>
             </div>
                 <div class="player-row player2">
             <div data-members="true" class="command">
              <b class="member-number">2.</b>
             <div class="member-name today-member-name  nowrap ">
              <a class="member-link" href="/su/betting/Ice+Hockey/KHL/Avangard+vs+Amur+-+33024079">
              <span data-member-link="true">Амур</span>
              </a>
              </div>
             </div>
             </div>
                <div class="date date-short">
             <div class="date-wrapper">14:00</div>
             </div>
              </div>
            </td>
            <td colspan="1" class="price height-column-with-price" data-market-type="RESULT" >
                   <span class="selection-link active-selection"
              data-selection-price="1.57"
             data-selection-key="30008072@Result.1"
            >1.57</span>
                </td>
            <td colspan="1" class="price height-column-with-price" data-market-type="RESULT" >
                   <span class="selection-link active-selection"
              data-selection-price="4.8"
             data-selection-key="30008072@Result.draw"
            >4.80</span>
                </td>
            <td colspan="1" class="price height-column-with-price" data-market-type="RESULT" >
                   <span class="selection-link active-selection"
              data-selection-price="4.9"
             data-selection-key="30008072@Result.3"
            >4.90</span>
                </td>
            <td colspan="1" class="price height-column-with-price" data-market-type="HANDICAP" >
                 (-1.0)<br/>  <span class="selection-link active-selection"
              data-selection-price="1.727"
             data-selection-key="30008072@To_Win_Match_With_Handicap.HB_H"
            >1.727</span>
                </td>
            <td colspan="1" class="price height-column-with-price" data-market-type="TOTAL"  >
                 (4.5)<br/>  <span class="selection-link active-selection"
              data-selection-price="2.12"
             data-selection-key="30008072@Total_Goals0.Under_4.5"
            >2.12</span>
                </td>
            <td colspan="1" class="price height-column-with-price" data-market-type="TOTAL"  >
                 (4.5)<br/>  <span class="selection-link active-selection"
              data-selection-price="1.72"
             data-selection-key="30008072@Total_Goals0.Over_4.5"
            >1.72</span>
                </td>
               </tr>    </tbody>
            </table>
            </div>""";

    @Test
    void readsEventFromListPage() {
        List<MarathonLiveFeedService.EventInfo> events = service.parseList(EVENT);

        assertEquals(1, events.size());
        var ev = events.get(0);
        assertEquals("авангард", ev.home());
        assertEquals("амур", ev.away());
        assertEquals("KHL", ev.league());
        assertEquals("/su/betting/Ice+Hockey/KHL/Avangard+vs+Amur+-+33024079", ev.eventPagePath());
        // 14:00 МСК = 11:00 UTC
        assertEquals(11, ev.kickoffUtc().getHour());
    }

    @Test
    void ignoresLiveEvents() {
        String live = EVENT.replace("data-live=\"false\"", "data-live=\"true\"");
        assertTrue(service.parseList(live).isEmpty());
    }

    @Test
    void readsResultAndTotalFromListPage() {
        var ev = service.parseList(EVENT).get(0);
        List<OddsLine> lines = service.parseSelections(ev.block(), null);

        Map<String, OddsLine> byKey = lines.stream()
                .collect(java.util.stream.Collectors.toMap(
                        l -> l.getMarket() + "|" + l.getSide() + "|" + l.getLine().toPlainString(),
                        l -> l, (a, b) -> a));

        assertEquals(1.570, byKey.get("MATCH_RESULT|HOME_WIN|0.50").getCoef().doubleValue(), 0.0001);
        assertEquals(4.800, byKey.get("MATCH_RESULT|DRAW|0.50").getCoef().doubleValue(), 0.0001);
        assertEquals(4.900, byKey.get("MATCH_RESULT|AWAY_WIN|0.50").getCoef().doubleValue(), 0.0001);
        assertEquals(1.720, byKey.get("TOTAL|OVER|4.50").getCoef().doubleValue(), 0.0001);
        assertEquals(2.120, byKey.get("TOTAL|UNDER|4.50").getCoef().doubleValue(), 0.0001);
        // Фора на главной целая (-1.0) — пишется как есть, в подбор она не попадёт,
        // потому что ScorePicks играет только половинные линии.
        assertEquals(1.727, byKey.get("HANDICAP|HOME|-1.00").getCoef().doubleValue(), 0.0001);
    }

    /** Фрагмент страницы матча: там фора уже половинная, есть «обе забьют». */
    private static final String EVENT_PAGE = """
            <td colspan="1" class="price" data-market-type="HANDICAP" >
                 (-1.5)<br/>  <span class="selection-link active-selection"
              data-selection-price="1.92"
             data-selection-key="30008072@To_Win_Match_With_Handicap0.HB_H"
            >1.92</span>
                </td>
            <td colspan="1" class="price" data-market-type="HANDICAP" >
                 (+1.5)<br/>  <span class="selection-link active-selection"
              data-selection-price="1.86"
             data-selection-key="30008072@To_Win_Match_With_Handicap0.HB_A"
            >1.86</span>
                </td>
            <td class="price" data-market-type="TOTAL" >
                 (5.5)<br/>  <span class="selection-link active-selection"
              data-selection-price="1.65"
             data-selection-key="30008072@Total_Goals1.Over_5.5"
            >1.65</span>
                </td>
            <td class="price" data-market-type="TOTAL" >
                 (5.5)<br/>  <span class="selection-link active-selection"
              data-selection-price="2.25"
             data-selection-key="30008072@Total_Goals1.Under_5.5"
            >2.25</span>
                </td>
            <td class="price" data-market-type="OTHER" >
               <span class="selection-link active-selection"
              data-selection-price="1.177"
             data-selection-key="30008072@Both_Teams_To_Score.yes"
            >1.177</span>
                </td>
            <td class="price" data-market-type="OTHER" >
               <span class="selection-link active-selection"
              data-selection-price="4.20"
             data-selection-key="30008072@Both_Teams_To_Score.no"
            >4.20</span>
                </td>
            <td class="price" data-market-type="OTHER" >
               <span class="selection-link active-selection"
              data-selection-price="2.50"
             data-selection-key="30008072@Both_Teams_To_Score_-_1st_Period.yes"
            >2.50</span>
                </td>
            <td class="price" data-market-type="OTHER" >
               <span class="selection-link active-selection"
              data-selection-price="1.50"
             data-selection-key="30008072@Match_Winner.HB_H"
            >1.50</span>
                </td>
            <td class="price" data-market-type="HANDICAP" >
                 (-1.5)<br/>  <span class="selection-link active-selection"
              data-selection-price="1.95"
             data-selection-key="30008072@To_Win_Match_With_Asian_Handicap.HB_ASN_H"
            >1.95</span>
                </td>""";

    @Test
    void readsHalfHandicapsAndBothScoreFromEventPage() {
        List<OddsLine> lines = service.parseSelections(EVENT_PAGE, null);

        Map<String, OddsLine> byKey = lines.stream()
                .collect(java.util.stream.Collectors.toMap(
                        l -> l.getMarket() + "|" + l.getSide() + "|" + l.getLine().toPlainString(),
                        l -> l, (a, b) -> a));

        assertEquals(1.920, byKey.get("HANDICAP|HOME|-1.50").getCoef().doubleValue(), 0.0001);
        // На сайте у гостей линия «(+1.5)», но в базе хранится фора хозяев — знак развёрнут.
        assertEquals(1.860, byKey.get("HANDICAP|AWAY|-1.50").getCoef().doubleValue(), 0.0001);
        assertEquals(1.650, byKey.get("TOTAL|OVER|5.50").getCoef().doubleValue(), 0.0001);
        assertEquals(2.250, byKey.get("TOTAL|UNDER|5.50").getCoef().doubleValue(), 0.0001);
        assertEquals(1.177, byKey.get("BOTH_SCORE|OVER|0.50").getCoef().doubleValue(), 0.0001);
        assertEquals(4.200, byKey.get("BOTH_SCORE|UNDER|0.50").getCoef().doubleValue(), 0.0001);

        // Периодный «обе забьют», азиатская фора и победитель с учётом овертайма
        // в наших рынках не участвуют — их в выдаче быть не должно.
        assertEquals(6, lines.size());
    }

    /**
     * Индивидуальные тоталы команд на странице матча: у Marathon они выставлены и
     * половинными, и целыми линиями. Целая линия (2) — это та самая «тотал больше 2»,
     * для которой подбор затем берёт статистику нашей линии 2.5.
     */
    @Test
    void readsTeamTotalsIncludingWholeLines() {
        String html = """
                <td class="price" data-market-type="TOTAL" >
                     (2.5)<br/>  <span class="selection-link active-selection"
                  data-selection-price="1.90"
                 data-selection-key="30008072@Total_Goals_(First_Team).Over_2.5"
                >1.90</span>
                    </td>
                <td class="price" data-market-type="TOTAL" >
                     (2)<br/>  <span class="selection-link active-selection"
                  data-selection-price="1.62"
                 data-selection-key="30008072@Total_Goals_(First_Team)0.Over_2"
                >1.62</span>
                    </td>
                <td class="price" data-market-type="TOTAL" >
                     (3)<br/>  <span class="selection-link active-selection"
                  data-selection-price="2.05"
                 data-selection-key="30008072@Total_Goals_(Second_Team)1.Under_3"
                >2.05</span>
                    </td>
                <td class="price" data-market-type="TOTAL" >
                     (0.5)<br/>  <span class="selection-link active-selection"
                  data-selection-price="1.30"
                 data-selection-key="30008072@Total_Goals_(First_Team)_-_From_1_to_{1}_Min..Over_0.5"
                >1.30</span>
                    </td>""";

        List<OddsLine> lines = service.parseSelections(html, null);
        Map<String, OddsLine> byKey = lines.stream()
                .collect(java.util.stream.Collectors.toMap(
                        l -> l.getMarket() + "|" + l.getTeamRef() + "|" + l.getSide() + "|" + l.getLine().toPlainString(),
                        l -> l, (a, b) -> a));

        assertEquals(1.900, byKey.get("TEAM_TOTAL|HOME|OVER|2.50").getCoef().doubleValue(), 0.0001);
        assertEquals(1.620, byKey.get("TEAM_TOTAL|HOME|OVER|2.00").getCoef().doubleValue(), 0.0001);
        assertEquals(2.050, byKey.get("TEAM_TOTAL|AWAY|UNDER|3.00").getCoef().doubleValue(), 0.0001);
        // Тотал команды по первому отрезку времени — другой рынок, его быть не должно.
        assertEquals(3, lines.size());
    }

    @Test
    void parsesDateWithMonthAndAdjustsYear() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 12, 0);
        assertEquals(LocalDateTime.of(2026, 12, 7, 1, 0), service.parseDateWrapper("07 дек 01:00", now));
        // Декабрьская дата на январской странице — это следующий год.
        LocalDateTime january = LocalDateTime.of(2027, 1, 3, 12, 0);
        assertEquals(LocalDateTime.of(2027, 12, 7, 1, 0), service.parseDateWrapper("07 дек 01:00", january));
    }

    @Test
    void parsesTimeOnlyAsToday() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 10, 0);
        assertEquals(LocalDateTime.of(2026, 12, 6, 14, 30), service.parseDateWrapper("14:30", now));
        // Время уже прошло больше двух часов — страница показывает завтрашний матч.
        assertEquals(LocalDateTime.of(2026, 12, 7, 1, 0), service.parseDateWrapper("01:00", now));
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

    /** Событие с фиксированным временем: тесты матчинга не должны зависеть от даты запуска. */
    private static MarathonLiveFeedService.EventInfo event(String home, String away, LocalDateTime kickoffUtc) {
        return new MarathonLiveFeedService.EventInfo("1", "1",
                MarathonLiveFeedService.normalize(home), MarathonLiveFeedService.normalize(away),
                "KHL", kickoffUtc.plusHours(3), kickoffUtc, "/su/betting/Ice+Hockey/KHL/x", home + " - " + away, "");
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
