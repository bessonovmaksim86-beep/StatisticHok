package ru.hockey.stats.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MatchTextParserTest {

    private final MatchTextParser parser = new MatchTextParser();

    @Test
    void parsesTableWithPeriods() {
        String text = """
                05.10.2025 Ак Барс - Авангард 3:1 (1:0, 1:1, 1:0)
                07.10.2025 ЦСКА - СКА 2:4 (0:2, 1:1, 1:1)
                """;
        var out = parser.parse(text);

        assertEquals(2, out.matches().size());
        var first = out.matches().getFirst();
        assertEquals("2025-10-05", first.date());
        assertEquals("Ак Барс", first.home());
        assertEquals("Авангард", first.away());
        assertEquals(3, first.totalHome());
        assertEquals(1, first.totalAway());
        assertTrue(first.hasPeriods());
        assertEquals(3, first.periods().size());
        assertEquals(1, first.periods().get(1)[1], "второй период, шайбы гостей");
    }

    @Test
    void parsesIsoTableFormat() {
        String text = "2025-10-05 | Ак Барс | Авангард | 1:0 1:1 1:0";
        var out = parser.parse(text);

        assertEquals(1, out.matches().size());
        assertEquals(3, out.matches().getFirst().totalHome());
        assertEquals(1, out.matches().getFirst().totalAway());
    }

    @Test
    void seasonDateWithoutYearRollsOverNewYear() {
        // Январь относится ко второй половине сезона, то есть к следующему календарному году.
        String text = """
                2025
                15.01.2026 Ак Барс - Авангард 2:1
                """;
        var out = parser.parse(text);

        assertEquals(1, out.matches().size());
        assertEquals("2026-01-15", out.matches().getFirst().date());
    }

    @Test
    void parsesLegacyLineDump() {
        // Формат, который разбирал newSetMatches1(): дата отдельной строкой, затем команды и периоды.
        String text = """
                2025
                05.10 19:00
                Ак Барс
                -
                Авангард
                1
                0
                1
                1
                1
                0
                """;
        var out = parser.parse(text);

        assertEquals(1, out.matches().size(), "легендарный построчный формат должен распознаваться");
        var m = out.matches().getFirst();
        assertEquals("Ак Барс", m.home());
        assertEquals("Авангард", m.away());
        assertEquals(3, m.totalHome());
        assertEquals(1, m.totalAway());
    }

    @Test
    void reportsUnparsableBlockInsteadOfThrowing() {
        // В оригинале здесь был IndexOutOfBoundsException.
        String text = """
                2025
                05.10 19:00
                Только одна команда
                """;
        var out = parser.parse(text);

        assertTrue(out.matches().isEmpty());
        assertFalse(out.errors().isEmpty(), "проблема должна вернуться списком, а не исключением");
    }

    @Test
    void parsesOvertimeSuffix() {
        // Таблицы помечают исход матча суффиксом: без его учёта строка терялась молча.
        String text = """
                11.10.2025 Металлург - Северсталь 4:3 ОТ (2:1, 1:1, 0:1)
                12.10.2025 Локомотив - Спартак 2:1 OT (0:0, 1:1, 1:0)
                """;
        var out = parser.parse(text);

        assertEquals(2, out.matches().size(), "матч в овертайме должен импортироваться");
        assertEquals(4, out.matches().getFirst().totalHome());
        assertEquals(3, out.matches().getFirst().totalAway());
        assertEquals(3, out.matches().getFirst().periods().size());
        assertTrue(out.errors().isEmpty(), "разобранные строки не должны давать предупреждений");
    }

    @Test
    void warnsAboutLinesThatLookLikeMatchesButWereSkipped() {
        // Из сорока вставленных строк молча импортировалось тридцать пять.
        String text = """
                05.10.2025 Ак Барс - Авангард 3:1
                07.10.2025 ЦСКА
                """;
        var out = parser.parse(text);

        assertEquals(1, out.matches().size());
        assertEquals(1, out.errors().size(), "о пропущенной строке нужно сказать");
        assertTrue(out.errors().getFirst().contains("строка 2"), out.errors().toString());
    }

    @Test
    void emptyInputIsHandled() {
        assertTrue(parser.parse("   ").hasErrors());
    }
}
