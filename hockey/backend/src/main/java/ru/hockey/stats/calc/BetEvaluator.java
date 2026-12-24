package ru.hockey.stats.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Расчёт одного исхода ставки и накопление ROI.
 *
 * Логика перенесена из StaticsBase.all_total()/ind_total(): там ROI накапливался как
 * сумма прибыли в единицах ставки (+coef-1 при выигрыше, -1 при проигрыше) и затем
 * делился на число исходов. Разница: возврат (push) в исходном коде попадал в
 * знаменатель и размывал ROI; здесь возврат исключается из расчёта, как это принято
 * в flat-ставках.
 */
public final class BetEvaluator {

    public enum Outcome { WIN, LOSE, PUSH }

    private BetEvaluator() {
    }

    /**
     * Проходит ли ставка, если мы прогнозируем {@code predicted} и играем {@code side} линии {@code line}.
     *
     * @param market    TOTAL, TEAM_TOTAL, HANDICAP, BOTH_SCORE, MATCH_RESULT
     * @param predicted ожидаемое значение: тотал, разница шайб либо вероятность события (0..1)
     * @param actual    фактическое значение того же показателя по итогам матча
     */
    public static Outcome settle(String market, String side, BigDecimal line,
                                 double predicted, double actual) {
        double lineValue = line.doubleValue();
        return switch (market) {
            case MarketParams.TOTAL, MarketParams.TEAM_TOTAL -> compare(side, predicted, actual, lineValue);

            // Фора: линия задаётся со стороны хозяев (как «Ф1 (-1.5)» в линии букмекера).
            // actual — фактическая разница шайб «хозяева минус гости». Ставка на хозяев
            // проходит, когда diff + line > 0; ставка на гостей — когда diff + line < 0
            // (это эквивалент «гости с обратной форой»). Прогноз влияет только на выбор
            // стороны (см. ScorePicks.forScore), а не на расчёт уже выбранной ставки.
            case MarketParams.HANDICAP -> {
                double adjusted = actual + lineValue;
                if (adjusted == 0) {
                    yield Outcome.PUSH;
                }
                boolean home = MarketParams.HOME.equals(side);
                yield (adjusted > 0) == home ? Outcome.WIN : Outcome.LOSE;
            }

            // «Обе забьют» устроено как бинарное событие: actual = 1 если случилось,
            // 0 если нет, а line = 0.5 — порог. Тогда compare(OVER/UNDER, ...) даёт
            // WIN при actual=1 для «да» и при actual=0 для «нет».
            case MarketParams.BOTH_SCORE -> compare(side, predicted, actual, lineValue);

            // Исход матча — не «больше/меньше», а три взаимоисключающих события:
            // П1, Х, П2. Здесь сравнивать со стороной OVER/UNDER нельзя (иначе ставка
            // на ничью выигрывала бы при отсутствии ничьей), поэтому исход читается напрямую.
            case MarketParams.MATCH_RESULT -> actual > 0.5 ? Outcome.WIN : Outcome.LOSE;

            // Двойной шанс — страховка исхода: «1X» проходит, если хозяева не проиграли,
            // «2X» — если не проиграли гости. actual здесь — фактическая разница шайб
            // «хозяева минус гости» по основным трём периодам, поэтому ничья устраивает обе стороны.
            case MarketParams.DOUBLE_CHANCE -> {
                boolean home = MarketParams.HOME.equals(side);
                yield (home ? actual >= 0 : actual <= 0) ? Outcome.WIN : Outcome.LOSE;
            }

            default -> Outcome.PUSH;
        };
    }

    private static Outcome compare(String side, double predicted, double actual, double lineValue) {        boolean actualOver = actual > lineValue;
        boolean actualUnder = actual < lineValue;

        // Прогноз решает, на какую сторону ставим, но исход ставки определяется только
        // фактическим результатом относительно линии. В исходном all_total() эти две вещи
        // были смешаны: ставка «больше» при фактическом результате ниже линии могла
        // засчитаться выигрышной, если прогноз был «меньше».
        if (predicted == lineValue) {
            return Outcome.PUSH;
        }

        boolean over = MarketParams.OVER.equals(side);
        if (over) {
            if (actualOver) {
                return Outcome.WIN;
            }
            if (actualUnder) {
                return Outcome.LOSE;
            }
            return Outcome.PUSH;
        }

        if (actualUnder) {
            return Outcome.WIN;
        }
        if (actualOver) {
            return Outcome.LOSE;
        }
        return Outcome.PUSH;
    }

    /**
     * Изменяемый накопитель исходов по одному рынку.
     */
    public static final class Accumulator {
        private BigDecimal profit = BigDecimal.ZERO;
        private BigDecimal coefSum = BigDecimal.ZERO;
        private int wins;
        private int losses;
        private int pushes;

        public void add(Outcome outcome, BigDecimal coef) {
            switch (outcome) {
                case WIN -> {
                    wins++;
                    profit = profit.add(coef).subtract(BigDecimal.ONE);
                }
                case LOSE -> {
                    losses++;
                    profit = profit.subtract(BigDecimal.ONE);
                }
                case PUSH -> pushes++;
            }
            coefSum = coefSum.add(coef);
        }

        public BetResult toResult() {
            int settled = wins + losses;
            BigDecimal roi = settled == 0
                    ? BigDecimal.ZERO
                    : profit.divide(BigDecimal.valueOf(settled), 6, RoundingMode.HALF_UP);
            BigDecimal avgCoef = (wins + losses + pushes) == 0
                    ? BigDecimal.ZERO
                    : coefSum.divide(BigDecimal.valueOf(wins + losses + pushes), 3, RoundingMode.HALF_UP);
            return new BetResult(roi, wins, losses, pushes, avgCoef);
        }
    }
}
