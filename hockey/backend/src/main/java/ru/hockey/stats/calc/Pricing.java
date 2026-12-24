package ru.hockey.stats.calc;

import ru.hockey.stats.domain.OddsLine;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Коэффициент ставки: реальный котировка из odds_line, иначе синтетическая.
 *
 * Единая точка для расчёта истории (RoiCalculator) и подбора ставок (PickService),
 * чтобы «проходимость» и «коэффициент» в интерфейсе всегда относились к одной и той же линии.
 */
public final class Pricing {

    private static final BigDecimal FALLBACK = new BigDecimal("1.900");
    private static final BigDecimal HALF = new BigDecimal("0.50");

    private Pricing() {
    }

    /** Реальная котировка с округлением: точная линия, иначе соседняя (line − 0.5). */
    public record Quote(BigDecimal coef, BigDecimal line) {}

    /**
     * Котировка с маппингом целых линий Marathon → наши .5-линии.
     *
     * <p>Правило: если у Marathon линия целая (например 2.0), а наша ставка требует 2.5,
     * то берём Marathon-линию 2.0 как ближайшее совпадение. Для отрицательных линий
     * тоже округляем в сторону нуля: фора −1.0 → наша −0.5.
     *
     * <p>Если точная линия есть — возвращаем её (приоритет). Иначе ищем line − 0.5.
     * Если нет ни той ни другой — {@code null}.
     */
    public static Quote quoteWithRounding(List<OddsLine> odds, ScorePicks.Pick pick) {
        BigDecimal exact = real(odds, pick);
        if (exact != null) {
            return new Quote(exact, pick.line());
        }
        if (!hasLine(pick.market())) {
            return null;
        }
        BigDecimal neighbor = pick.line().subtract(HALF);
        BigDecimal coef = realAtLine(odds, pick, neighbor);
        return coef == null ? null : new Quote(coef, neighbor);
    }

    /** Рынки с линией (не бинарные). */
    private static boolean hasLine(String market) {
        return MarketParams.TOTAL.equals(market)
                || MarketParams.TEAM_TOTAL.equals(market)
                || MarketParams.HANDICAP.equals(market);
    }

    public static BigDecimal coef(List<OddsLine> odds, ScorePicks.Pick pick) {
        BigDecimal real = real(odds, pick);
        return real != null ? real : synthetic(pick);
    }

    /**
     * Реальная котировка на эту ставку — та линия, что была на сайте последней перед
     * матчем (максимальный {@code capturedAt}): именно по ней можно было поставить, и
     * именно её мы зафиксировали при загрузке. Если на один момент котировку дали
     * несколько контор, берется наименьшая из них — более осторожная оценка.
     *
     * <p>Возвращает {@code null}, если котировки нет вовсе — тогда ставка не должна
     * участвовать в анализе (её нельзя ни оценить, ни разыграть).
     */
    public static BigDecimal real(List<OddsLine> odds, ScorePicks.Pick pick) {
        return realAtLine(odds, pick, pick.line());
    }

    /** Та же логика, но линия задаётся явно — нужно для подбора с округлением линий. */
    private static BigDecimal realAtLine(List<OddsLine> odds, ScorePicks.Pick pick, BigDecimal line) {
        List<OddsLine> quotes = odds.stream()
                .filter(o -> pick.market().equals(o.getMarket())
                        && pick.side().equals(o.getSide())
                        && line.compareTo(o.getLine()) == 0
                        && java.util.Objects.equals(o.getTeamRef(), pick.teamRef()))
                .filter(o -> o.getCoef() != null && o.getCoef().compareTo(BigDecimal.ZERO) > 0)
                .toList();
        if (quotes.isEmpty()) {
            return null;
        }
        // Самое свежее наблюдение и есть «текущая линия сайта»: при повторной загрузке
        // оно перезаписывает прежнее, а для ещё не начавшегося матча остаётся актуальным.
        LocalDateTime lastSeen = quotes.stream()
                .map(OddsLine::getCapturedAt)
                .filter(java.util.Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .orElse(null);
        return quotes.stream()
                .filter(o -> lastSeen == null || lastSeen.equals(o.getCapturedAt()))
                .map(OddsLine::getCoef)
                .min(BigDecimal::compareTo)
                .orElse(null);
    }

    public static BigDecimal synthetic(ScorePicks.Pick pick) {
        return switch (pick.market()) {
            case MarketParams.TOTAL, MarketParams.TEAM_TOTAL ->
                    SyntheticOdds.forLine(pick.line(), MarketParams.OVER.equals(pick.side()));
            case MarketParams.HANDICAP -> SyntheticOdds.forHandicap(pick.line());
            case MarketParams.BOTH_SCORE -> SyntheticOdds.forBothScore(MarketParams.OVER.equals(pick.side()));
            case MarketParams.MATCH_RESULT -> SyntheticOdds.forMatchResult(pick.side());
            case MarketParams.DOUBLE_CHANCE -> SyntheticOdds.forDoubleChance(pick.side());
            default -> FALLBACK;
        };
    }
}
