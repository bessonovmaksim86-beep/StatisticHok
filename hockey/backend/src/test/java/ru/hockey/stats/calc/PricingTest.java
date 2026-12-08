package ru.hockey.stats.calc;

import org.junit.jupiter.api.Test;
import ru.hockey.stats.domain.OddsLine;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Выбор котировки для расчёта: берётся линия, актуальная на момент загрузки
 * (самый свежий скан до матча), а не минимум за всю историю наблюдений.
 */
class PricingTest {

    private static final LocalDateTime KICKOFF = LocalDateTime.of(2026, 1, 15, 0, 0);

    private static OddsLine quote(String bookmaker, String coef, LocalDateTime capturedAt) {
        OddsLine o = new OddsLine(null, bookmaker, "TOTAL", "OVER",
                new BigDecimal("5.50"), new BigDecimal(coef), null);
        o.setCapturedAt(capturedAt);
        return o;
    }

    private static ScorePicks.Pick totalOver() {
        return new ScorePicks.Pick("TOTAL", "OVER", new BigDecimal("5.50"), null, 6.0);
    }

    /**
     * Линия двигается перед матчем: 1.80 → 1.72 → 1.65. Ставить можно по последней,
     * она и должна идти в расчёт, а не самая первая или средняя.
     */
    @Test
    void takesTheLatestLineBeforeKickoff() {
        List<OddsLine> odds = List.of(
                quote("BetCity", "1.800", KICKOFF.minusDays(3)),
                quote("BetCity", "1.720", KICKOFF.minusDays(1)),
                quote("BetCity", "1.650", KICKOFF.minusHours(2)));

        assertEquals(new BigDecimal("1.650"), Pricing.real(odds, totalOver()));
    }

    /** Если на один момент цену дали несколько контор, берется наименьшая из них. */
    @Test
    void lowestCoefAmongBookmakersOfTheSameScan() {
        LocalDateTime scan = KICKOFF.minusHours(2);
        List<OddsLine> odds = List.of(
                quote("BetCity", "1.690", scan),
                quote("Marathon", "1.670", scan),
                quote("Fonbet", "1.740", scan));

        assertEquals(new BigDecimal("1.670"), Pricing.real(odds, totalOver()));
    }

    /**
     * Более ранний скан другой конторы не перебивает более свежую линию: важна
     * актуальность наблюдения, а не сам факт, что контора существует.
     */
    @Test
    void olderQuoteOfAnotherBookmakerDoesNotWin() {
        List<OddsLine> odds = List.of(
                quote("Marathon", "1.610", KICKOFF.minusDays(2)),
                quote("BetCity", "1.700", KICKOFF.minusHours(1)));

        assertEquals(new BigDecimal("1.700"), Pricing.real(odds, totalOver()));
    }

    /** Нет котировки на эту линию — ставка выпадает из анализа, синтетика не подставляется. */
    @Test
    void noQuoteMeansNoBet() {
        assertNull(Pricing.real(List.of(), totalOver()));
        assertNull(Pricing.real(List.of(quote("BetCity", "1.700", KICKOFF)),
                new ScorePicks.Pick("TOTAL", "OVER", new BigDecimal("6.50"), null, 7.0)));
    }

    /** Для подбора ставок без реальной цены по-прежнему доступна синтетика. */
    @Test
    void syntheticUsedOnlyWhenRealMissing() {
        List<OddsLine> odds = List.of(quote("BetCity", "1.650", KICKOFF));
        assertEquals(new BigDecimal("1.650"), Pricing.coef(odds, totalOver()));
        assertTrue(Pricing.coef(List.of(), totalOver()).compareTo(BigDecimal.ONE) > 0);
    }

    // ---------- Подбор с округлением линии (постановка: целая линия букмекера,
    //            статистика нашей половинной) ----------

    private static OddsLine quote(String bookmaker, String market, String side,
                                  String line, String coef) {
        return quote(bookmaker, market, side, line, coef, null);
    }

    private static OddsLine quote(String bookmaker, String market, String side,
                                  String line, String coef, String teamRef) {
        OddsLine o = new OddsLine(null, bookmaker, market, side,
                new BigDecimal(line), new BigDecimal(coef), teamRef);
        o.setCapturedAt(KICKOFF);
        return o;
    }

    private static ScorePicks.Pick pick(String market, String side, String line, String teamRef) {
        return new ScorePicks.Pick(market, side, new BigDecimal(line), teamRef, 0);
    }

    /**
     * «В Marathon есть тотал больше 2 — показываем её и статистику на тотал больше 2.5»:
     * коэффициент берётся по линии букмекера 2.0, а линия статистики остаётся 2.5.
     */
    @Test
    void takesWholeLineOddsForOurHalfLine() {
        List<OddsLine> odds = List.of(
                quote("Marathon", "TEAM_TOTAL", "OVER", "2.00", "1.62", "HOME"));
        Pricing.Quote q = Pricing.quoteWithRounding(odds,
                pick("TEAM_TOTAL", "OVER", "2.50", "HOME"));

        assertNotNull(q);
        assertEquals(new BigDecimal("1.62"), q.coef());
        assertEquals(new BigDecimal("2.00"), q.line());
    }

    /** Фора +1 у Marathon закрывает нашу ставку +1.5. */
    @Test
    void wholeHandicapCoversOurHigherHalfHandicap() {
        List<OddsLine> odds = List.of(quote("Marathon", "HANDICAP", "HOME", "1.00", "1.85"));
        Pricing.Quote q = Pricing.quoteWithRounding(odds,
                pick("HANDICAP", "HOME", "1.50", null));

        assertNotNull(q);
        assertEquals(new BigDecimal("1.85"), q.coef());
        assertEquals(new BigDecimal("1.00"), q.line());
    }

    /** Точная линия важнее соседней: если букмекер даёт 5.5, округление не применяется. */
    @Test
    void exactLineWinsOverNeighbor() {
        List<OddsLine> odds = List.of(
                quote("Marathon", "TOTAL", "OVER", "5.00", "1.50"),
                quote("Marathon", "TOTAL", "OVER", "5.50", "1.72"));

        Pricing.Quote q = Pricing.quoteWithRounding(odds, totalOver());

        assertEquals(new BigDecimal("1.72"), q.coef());
        assertEquals(new BigDecimal("5.50"), q.line());
    }

    /**
     * Нет ни своей, ни соседней линии — ставки нет. Бинарные рынки (исход, обе забьют)
     * линии не имеют, поэтому для них округления нет вовсе.
     */
    @Test
    void noLineAndNoNeighborMeansNoBet() {
        assertNull(Pricing.quoteWithRounding(
                List.of(quote("Marathon", "TOTAL", "OVER", "7.00", "1.40")), totalOver()));
        assertNull(Pricing.quoteWithRounding(
                List.of(quote("Marathon", "MATCH_RESULT", "HOME_WIN", "0.00", "1.57")),
                pick("MATCH_RESULT", "HOME_WIN", "0.50", null)));
    }

    /** Соседняя линия ищется только у своей команды: тотал хозяев не берётся по гостям. */
    @Test
    void neighborLineKeepsTeamSide() {
        List<OddsLine> odds = List.of(
                quote("Marathon", "TEAM_TOTAL", "OVER", "2.00", "1.62", "HOME"));

        assertNull(Pricing.quoteWithRounding(odds, pick("TEAM_TOTAL", "OVER", "2.50", "AWAY")));
    }
}
