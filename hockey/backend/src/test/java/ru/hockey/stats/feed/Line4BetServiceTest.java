package ru.hockey.stats.feed;

import org.junit.jupiter.api.Test;
import ru.hockey.stats.calc.Pricing;
import ru.hockey.stats.calc.ScorePicks;
import ru.hockey.stats.domain.OddsLine;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Разбор страницы архива line4bet.ru. Фрагменты взяты из реальной выдачи эндпоинта
 * action_sport.php (хоккей, дата 15.01.2026) без изменений структуры.
 */
class Line4BetServiceTest {

    /** Парсер не трогает базу, поэтому репозитории в тесте не нужны. */
    private final Line4BetService service = new Line4BetService(null, null);

    private static final String HEAD = """
            <table>   <tr> <th> Дата-время скана линии </th>
            <th > П1 </th><th > П2 </th><th > 1Х </th><th > 2Х </th><th > Х </th><th > 12 </th>
            <th > ТМ </th><th > ТМ бол </th><th > ТМ мен </th>
            <th > ФОРА 1 </th><th > Коэф Ф1 </th><th > ФОРА 2 </th><th > Коэф Ф2 </th>
            <th > Инд ТОТ 1 </th><th > ИТ1 бол </th><th > ИТ1 мен </th>
            <th > Инд ТОТ 2 </th><th > ИТ2 бол </th><th > ИТ2 мен </th>
            <th > ОЗ (Да) </th><th > ОЗ (Нет) </th>
            </tr>""";

    private static String row(String scan, String... cells) {
        StringBuilder sb = new StringBuilder("<tr>  <td>" + scan + " </td>");
        for (String c : cells) {
            sb.append("<td>").append(c).append("</td>");
        }
        return sb.append(" </tr>").toString();
    }

    private static String event(String when, String pair, String liga) {
        return """
                <table class="event">
                <tr>
                <td>%s   %s;      (ID=2024)</td> <td > Хоккей :  %s </td> </tr>
                <td colspan = "2">Итог матча:	     Счет: 2:2 (1:1, 1:1, 0:0),  НИЧЬЯ,  Тотал Матча: 4   </td>
                </tr> </table>""".formatted(when, pair, liga);
    }

    /** Матч начинается в 03:00 по Москве; скан 12 янв — последний до стартового свистка. */
    private static final String MATCH = """
            <table class="liga">
            <tr>
            <td>NHL. Регулярный чемпионат.</td>
            </tr>
            </table>
            """;

    @Test
    void readsEventHeaderAndTeams() {
        String html = MATCH + event("15.01.2026 03:00", "Нью-Джерси Девилз - Сиэтл Кракен", "NHL. Регулярный чемпионат.");
        List<Line4BetService.MatchLines> parsed = service.parse(html);

        assertEquals(1, parsed.size());
        Line4BetService.MatchLines ml = parsed.get(0);
        assertEquals("нью джерси девилз", ml.home);
        assertEquals("сиэтл кракен", ml.away);
        assertEquals("2026-01-15T03:00", ml.kickoffMsk.toString());
        assertEquals("NHL", Line4BetService.leagueCode(ml.leagueName));
    }

    /**
     * Линия двигается каждые 10 минут, играть можно по последней линии ДО начала матча.
     * Возврат: скан «15 янв 04:00» — это уже live, его брать нельзя.
     */
    @Test
    void takesLastScanBeforeKickoffAndIgnoresLiveScans() {
        String html = MATCH
                + event("15.01.2026 03:00", "Нью-Джерси Девилз - Сиэтл Кракен", "NHL. Регулярный чемпионат.")
                + HEAD
                + row("12 янв 11:50", "2,14", "3", "1,37", "1,66", "4,2", "1,21",
                        "5,5", "1,70", "2,18", "0", "1,65", "0", "2,27",
                        "3", "1,78", "1,98", "2,5", "1,77", "1,98", "1,04", "8,2")
                + row("13 янв 19:30", "2,02", "3,1", "1,33", "1,74", "4,3", "1,19",
                        "5,5", "1,76", "2,08", "-1,5", "1,57", "1,5", "2,44",
                        "3", "1,76", "2,00", "2,5", "1,90", "1,85", "1,05", "8,5")
                + row("15 янв 04:00", "9,9", "9,9", "9,9", "9,9", "9,9", "9,9",
                        "6,5", "3,00", "3,00", "-2,5", "3,00", "2,5", "3,00",
                        "3,5", "3,00", "3,00", "3,5", "3,00", "3,00", "3,00", "3,00")
                + "</table>";

        Line4BetService.MatchLines ml = service.parse(html).get(0);

        // Тотал взят из скана 13 янв (1,76 / 2,08), а не из live-скана (3,00).
        assertEquals(new BigDecimal("1.76"), coef(ml, "TOTAL", "OVER", "5.50", null));
        assertEquals(new BigDecimal("2.08"), coef(ml, "TOTAL", "UNDER", "5.50", null));
        // Фора −1,5 со стороны хозяев и она же у гостей — из того же скана.
        assertEquals(new BigDecimal("1.57"), coef(ml, "HANDICAP", "HOME", "-1.50", null));
        assertEquals(new BigDecimal("2.44"), coef(ml, "HANDICAP", "AWAY", "-1.50", null));
    }

    /**
     * Если до старта котировок не было вовсе (в таблице только live), матч остаётся без
     * котировок: сыграть по цене, которой не существовало до матча, нельзя.
     */
    @Test
    void liveOnlyMatchGetsNoLines() {
        String html = MATCH
                + event("15.01.2026 03:00", "Нью-Джерси Девилз - Сиэтл Кракен", "NHL. Регулярный чемпионат.")
                + HEAD
                + row("15 янв 03:20", "9,9", "9,9", "9,9", "9,9", "9,9", "9,9",
                        "6,5", "3,00", "3,00", "-2,5", "3,00", "2,5", "3,00",
                        "3,5", "3,00", "3,00", "3,5", "3,00", "3,00", "3,00", "3,00")
                + "</table>";

        assertTrue(service.parse(html).get(0).lines.isEmpty(), "live-цена не должна попадать в котировки");
    }

    /** Время взятого скана сохраняется в UTC — по нему расчёт берёт актуальную линию. */
    @Test
    void recordsScanTimeOfChosenLine() {
        String html = MATCH
                + event("15.01.2026 03:00", "Нью-Джерси Девилз - Сиэтл Кракен", "NHL. Регулярный чемпионат.")
                + HEAD
                + row("13 янв 19:30", "2,02", "3,1", "1,33", "1,74", "4,3", "1,19",
                        "5,5", "1,76", "2,08", "-1,5", "1,57", "1,5", "2,44",
                        "3", "1,76", "2,00", "2,5", "1,90", "1,85", "1,05", "8,5")
                + "</table>";

        Line4BetService.MatchLines ml = service.parse(html).get(0);

        // Скан 13 янв 19:30 по Москве = 16:30 UTC.
        assertEquals("2026-01-13T16:30", ml.scanAtUtc.toString());
    }

    /** Пустая ячейка = котировки нет: такой ставки в анализе быть не должно. */
    @Test
    void missingQuoteProducesNoBet() {
        String html = MATCH
                + event("15.01.2026 03:00", "Нью-Джерси Девилз - Сиэтл Кракен", "NHL. Регулярный чемпионат.")
                + HEAD
                // Индивидуальные тоталы и «обе забьют» не котировались (пустые ячейки).
                + row("12 янв 11:50", "2,14", "3", "1,37", "1,66", "4,2", "1,21",
                        "5,5", "1,70", "2,18", "-1,5", "1,65", "1,5", "2,27",
                        "", "", "", "", "", "", "", "")
                + "</table>";

        Line4BetService.MatchLines ml = service.parse(html).get(0);

        assertTrue(has(ml, "TOTAL", "OVER", "5.50", null));
        assertFalse(has(ml, "TEAM_TOTAL", "OVER", "3.00", "HOME"), "индивидуальный тотал без котировки");
        assertFalse(has(ml, "BOTH_SCORE", "OVER", "0.50", null), "обе забьют без котировки");
        assertFalse(has(ml, "HANDICAP", "HOME", "0.00", null), "фору 0 не играем: у нас только линии .5");
    }

    /** Исход и «обе забьют» должны попадать в те же ключи, что генерирует ScorePicks. */
    @Test
    void mapsOutcomeAndBothScoreToOurKeys() {
        String html = MATCH
                + event("15.01.2026 03:00", "Нью-Джерси Девилз - Сиэтл Кракен", "NHL. Регулярный чемпионат.")
                + HEAD
                + row("12 янв 11:50", "2,14", "3", "1,37", "1,66", "4,2", "1,21",
                        "5,5", "1,70", "2,18", "-1,5", "1,65", "1,5", "2,27",
                        "2,5", "1,78", "1,98", "3,5", "1,77", "1,98", "1,04", "8,2")
                + "</table>";

        Line4BetService.MatchLines ml = service.parse(html).get(0);

        assertEquals(new BigDecimal("2.14"), coef(ml, "MATCH_RESULT", "HOME_WIN", "0.50", null));
        assertEquals(new BigDecimal("4.20"), coef(ml, "MATCH_RESULT", "DRAW", "0.50", null));
        assertEquals(new BigDecimal("3.00"), coef(ml, "MATCH_RESULT", "AWAY_WIN", "0.50", null));
        assertEquals(new BigDecimal("1.04"), coef(ml, "BOTH_SCORE", "OVER", "0.50", null));
        assertEquals(new BigDecimal("8.20"), coef(ml, "BOTH_SCORE", "UNDER", "0.50", null));
        assertEquals(new BigDecimal("1.78"), coef(ml, "TEAM_TOTAL", "OVER", "2.50", "HOME"));
        assertEquals(new BigDecimal("1.77"), coef(ml, "TEAM_TOTAL", "OVER", "3.50", "AWAY"));
    }

    /** Несколько лиг на одной странице: каждая таблица сканов относится к своему матчу. */
    @Test
    void splitsSeveralLeaguesAndMatches() {
        String html = MATCH
                + event("15.01.2026 03:00", "Нью-Джерси Девилз - Сиэтл Кракен", "NHL. Регулярный чемпионат.")
                + HEAD + row("12 янв 11:50", "2,14", "3", "1,37", "1,66", "4,2", "1,21",
                        "5,5", "1,70", "2,18", "-1,5", "1,65", "1,5", "2,27",
                        "2,5", "1,78", "1,98", "3,5", "1,77", "1,98", "1,04", "8,2") + "</table>"
                + "<table class=\"liga\"><tr><td>КХЛ. Регулярный чемпионат.</td></tr></table>"
                + event("15.01.2026 19:30", "Ак Барс - Локомотив", "КХЛ. Регулярный чемпионат.")
                + HEAD + row("14 янв 20:00", "2,6", "2,4", "1,5", "1,4", "4,0", "1,2",
                        "4,5", "1,9", "1,9", "-1,5", "2,0", "1,5", "1,8",
                        "2,5", "1,9", "1,9", "2,5", "1,8", "2,0", "1,7", "2,1") + "</table>";

        List<Line4BetService.MatchLines> parsed = service.parse(html);

        assertEquals(2, parsed.size());
        assertEquals("ак барс - локомотив", parsed.get(1).key());
        assertEquals("KHL", Line4BetService.leagueCode(parsed.get(1).leagueName));
        assertEquals(new BigDecimal("1.90"), coef(parsed.get(1), "TOTAL", "OVER", "4.50", null));
        assertEquals("2026-01-15T19:30", parsed.get(1).kickoffMsk.toString());
    }

    /**
     * Года в строке скана архив не печатает. Декабрьский скан январского матча — из
     * прошлого года; если достроить текущий, скан окажется «после» матча и линия
     * возьмётся неверная.
     */
    @Test
    void scanYearIsBuiltFromKickoff() {
        var kickoff = java.time.LocalDateTime.parse("2026-01-10T03:00");
        assertEquals("2025-12-28T12:00", service.scanTime("28 дек 12:00", kickoff).toString());
        assertEquals("2026-01-09T20:00", service.scanTime("9 янв 20:00", kickoff).toString());
        assertNull(service.scanTime("какой-то мусор", kickoff));
    }

    @Test
    void mapsLeagueNames() {
        assertEquals("NHL", Line4BetService.leagueCode("NHL. Регулярный чемпионат."));
        assertEquals("KHL", Line4BetService.leagueCode("КХЛ. Регулярный чемпионат."));
        assertEquals("VHL", Line4BetService.leagueCode("Россия. ВХЛ. Регулярный чемпионат."));
        assertEquals("AHL", Line4BetService.leagueCode("США. AHL. Регулярный чемпионат."));
        assertEquals("DEL", Line4BetService.leagueCode("Германия. DEL."));
        assertEquals("KAZ", Line4BetService.leagueCode("Казахстан. Pro Hokei Ligasy."));
        // Молодёжные и женские лиги в анализ клубной формы не идут.
        assertNull(Line4BetService.leagueCode("МХЛ. Регулярный чемпионат."));
        assertNull(Line4BetService.leagueCode("Россия. ЖХЛ. Женщины. Регулярный чемпионат."));
    }

    /**
     * Архив подписывает команды с городом, дамп — без него; дефисы, «ХК» и сокращения
     * городов расходятся. Матчинг обязан это переживать, иначе КХЛ и ВХЛ не получат
     * котировок вовсе.
     */
    @Test
    void matchesTeamNamesAcrossArchiveAndDumpSpelling() {
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("Амур Хабаровск"),
                Line4BetService.normalize("Амур")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("ХК Рязань-ВДВ"),
                Line4BetService.normalize("Рязань-ВДВ")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("Динамо-Алтай"),
                Line4BetService.normalize("Динамо Алтай")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("Динамо Санкт-Петербург"),
                Line4BetService.normalize("Динамо СПб")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("«Ак Барс» Казань"),
                Line4BetService.normalize("Ак Барс")));
        // Разные клубы с общим первым словом путать нельзя.
        assertFalse(Line4BetService.sameTeam(Line4BetService.normalize("Динамо Минск"),
                Line4BetService.normalize("Динамо Москва")));
        assertFalse(Line4BetService.sameTeam(Line4BetService.normalize("Динамо Москва"),
                Line4BetService.normalize("Динамо Минск")));
    }

    /** Историческую NHL дамп хранит под кириллическим кодом — котировки должны находить и её. */
    @Test
    void leagueAliasesCoverCyrillicCodes() throws Exception {
        var m = Line4BetService.class.getDeclaredMethod("leagueMatches", String.class, String.class);
        m.setAccessible(true);
        assertEquals(true, m.invoke(null, "NHL", "NHL"));
        assertEquals(true, m.invoke(null, "NHL", "НХЛ"));
        assertEquals(true, m.invoke(null, "KHL", "KHL"));
        assertEquals(false, m.invoke(null, "NHL", "KHL"));
        assertEquals(false, m.invoke(null, "AHL", "NHL"));
    }

    /**
     * Финская Liiga: архив пишет «КооКоо» слитно, JYP — городом «Ювяскюля», HPK —
     * «ХПК», Sport — то «Спорт», то «Ваасан Спорт», Kiekko-Espoo — «К-Эспоо».
     * Всё это должно сводиться к именам, под которыми клубы лежат в базе.
     */
    @Test
    void matchesFinnishTeamNamesFromArchive() {
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("КооКоо"),
                Line4BetService.normalize("Коо Коо")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("Ювяскюля"),
                Line4BetService.normalize("ЮП")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("ХПК"),
                Line4BetService.normalize("Хамеенлина")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("Спорт"),
                Line4BetService.normalize("Ваасан Спорт")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("К-Эспоо"),
                Line4BetService.normalize("Киекко-Эспоо")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("Эссят"),
                Line4BetService.normalize("Яссят")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("Юкурит"),
                Line4BetService.normalize("Йукурит")));
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("Глун Кярпят"),
                Line4BetService.normalize("Кярпят")));
        // Совпадающие имена не должны ломаться.
        assertTrue(Line4BetService.sameTeam(Line4BetService.normalize("Таппара"),
                Line4BetService.normalize("Таппара")));
    }

    /**
     * Несколько контор на один матч: котировки каждой остаются под своим именем, а в расчёт
     * идёт наименьший коэффициент между ними — та цена, по которой реально выгоднее играть.
     */
    @Test
    void keepsBookmakerOnLinesAndTakesLowestCoefAcrossBookmakers() {
        String html = MATCH
                + event("15.01.2026 03:00", "Нью-Джерси Девилз - Сиэтл Кракен", "NHL. Регулярный чемпионат.")
                + HEAD
                + row("12 янв 11:50", "2,14", "3", "1,37", "1,66", "4,2", "1,21",
                        "5,5", "1,70", "2,18", "-1,5", "1,65", "1,5", "2,27",
                        "2,5", "1,78", "1,98", "3,5", "1,77", "1,98", "1,04", "8,2")
                + "</table>";

        Line4BetService.MatchLines city = service.parse(html, "BetCity").get(0);
        Line4BetService.MatchLines marathon = service.parse(html, "Marathon").get(0);

        assertEquals("BetCity", city.lines.get(0).getBookmaker());
        assertEquals("Marathon", marathon.lines.get(0).getBookmaker());

        // Marathon занизил тотал больше — брать надо его, а не первую попавшуюся контору.
        marathon.lines.stream()
                .filter(o -> "TOTAL".equals(o.getMarket()) && "OVER".equals(o.getSide()))
                .forEach(o -> o.setCoef(new BigDecimal("1.61")));

        List<OddsLine> all = new java.util.ArrayList<>(city.lines);
        all.addAll(marathon.lines);
        var pick = new ScorePicks.Pick("TOTAL", "OVER", new BigDecimal("5.50"), null, 6.0);

        assertEquals(new BigDecimal("1.61"), Pricing.real(all, pick));
    }

    private static BigDecimal coef(Line4BetService.MatchLines ml, String market, String side,
                                   String line, String teamRef) {
        Optional<OddsLine> found = ml.lines.stream().filter(o -> matches(o, market, side, line, teamRef))
                .findFirst();
        assertTrue(found.isPresent(), "нет ставки " + market + "/" + side + "/" + line + "/" + teamRef);
        return found.get().getCoef();
    }

    private static boolean has(Line4BetService.MatchLines ml, String market, String side,
                               String line, String teamRef) {
        return ml.lines.stream().anyMatch(o -> matches(o, market, side, line, teamRef));
    }

    private static boolean matches(OddsLine o, String market, String side, String line, String teamRef) {
        return market.equals(o.getMarket()) && side.equals(o.getSide())
                && new BigDecimal(line).compareTo(o.getLine()) == 0
                && java.util.Objects.equals(teamRef, o.getTeamRef());
    }
}
