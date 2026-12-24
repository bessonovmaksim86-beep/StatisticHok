package ru.hockey.stats.calc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Превращает предсказанный методом счёт в набор конкретных ставок.
 *
 * Пользовательская постановка: «13.09.2026 матч лиги А, по Методу 4 счёт 2:3 — берём этот
 * счёт, сравниваем с настоящим и анализируем». Значит метод обязан выдать не вероятность,
 * а целочисленный счёт, и каждая ставка выводится из этого счёта:
 *
 * <ul>
 *   <li>тотал матча: 2+3 = 5 → играем «меньше» линий 5.5 и 6.5, «больше» линии 4.5;</li>
 *   <li>тотал команды: 2 шайбы хозяев → «больше» 1.5, «меньше» 2.5;</li>
 *   <li>фора: разница −1 → проходит «−0.5» у гостей и «+1.5» у хозяев;</li>
 *   <li>обе забьют: обе забили → играем «да»;</li>
 *   <li>исход: 2:3 → играем П2.</li>
 * </ul>
 *
 * Линии половинные (.5), поэтому предсказанный счёт никогда не попадает ровно в линию:
 * возвратов в этих рынках нет, и каждая ставка либо проходит, либо нет. Именно это
 * отличает такую статистику от прежней, где в каждую сторону рынка складывались все
 * матчи лиги подряд и «проходимость» превращалась в частоту события.
 */
public final class ScorePicks {

    /** Линии индивидуальных тоталов, как в оригинале: 1.5, 2.5, 3.5, 4.5. */
    public static final List<BigDecimal> TEAM_TOTAL_LINES = List.of(
            new BigDecimal("1.50"), new BigDecimal("2.50"),
            new BigDecimal("3.50"), new BigDecimal("4.50"));

    /** Линии общих тоталов матча: 4.5, 5.5, 6.5. */
    public static final List<BigDecimal> MATCH_TOTAL_LINES = List.of(
            new BigDecimal("4.50"), new BigDecimal("5.50"), new BigDecimal("6.50"));

    /** Форы: −1.5, −0.5, +0.5, +1.5 со стороны хозяев. */
    public static final List<BigDecimal> HANDICAP_LINES = List.of(
            new BigDecimal("-1.50"), new BigDecimal("-0.50"),
            new BigDecimal("0.50"), new BigDecimal("1.50"));

    /** Линия «Обе забьют» — 0.5 (обе команды должны забить ≥1). */
    public static final BigDecimal BOTH_SCORE_LINE = new BigDecimal("0.50");

    /** Служебная линия бинарных рынков: «исход матча» линии не имеет. */
    public static final BigDecimal BINARY_LINE = new BigDecimal("0.50");

    private ScorePicks() {
    }

    /**
     * Одна ставка, которую диктует предсказанный счёт.
     *
     * @param predicted величина, на основании которой выбран исход: сумма шайб,
     *                  разница шайб либо 1/0 для бинарных рынков
     */
    public record Pick(String market, String side, BigDecimal line, String teamRef, double predicted) {
    }

    /** Прогноз метода (вещественный) → целой счёт голов. */
    public static int goals(double predictedGoals) {
        return predictedGoals <= 0 ? 0 : (int) Math.round(predictedGoals);
    }

    /** Все ставки, которые метод делает на матч с предсказанным счётом {@code home}:{@code away}. */
    public static List<Pick> forScore(int home, int away) {
        List<Pick> picks = new ArrayList<>();
        int total = home + away;

        for (BigDecimal line : MATCH_TOTAL_LINES) {
            double l = line.doubleValue();
            if (total > l) {
                picks.add(new Pick(MarketParams.TOTAL, MarketParams.OVER, line, null, total));
            } else if (total < l) {
                picks.add(new Pick(MarketParams.TOTAL, MarketParams.UNDER, line, null, total));
            }
        }

        for (BigDecimal line : TEAM_TOTAL_LINES) {
            double l = line.doubleValue();
            if (home > l) {
                picks.add(new Pick(MarketParams.TEAM_TOTAL, MarketParams.OVER, line, MarketParams.HOME, home));
            } else if (home < l) {
                picks.add(new Pick(MarketParams.TEAM_TOTAL, MarketParams.UNDER, line, MarketParams.HOME, home));
            }
            if (away > l) {
                picks.add(new Pick(MarketParams.TEAM_TOTAL, MarketParams.OVER, line, MarketParams.AWAY, away));
            } else if (away < l) {
                picks.add(new Pick(MarketParams.TEAM_TOTAL, MarketParams.UNDER, line, MarketParams.AWAY, away));
            }
        }

        int diff = home - away;
        for (BigDecimal line : HANDICAP_LINES) {
            // Линия задаётся со стороны хозяев. Проходит та сторона, для которой
            // «скорректированная прогнозом разница» положительна.
            double l = line.doubleValue();
            boolean homeCovers = (diff + l) > 0;
            boolean awayCovers = (diff - l) < 0;

            if (homeCovers) {
                picks.add(new Pick(MarketParams.HANDICAP, MarketParams.HOME, line, null, diff));
            } else if (awayCovers) {
                picks.add(new Pick(MarketParams.HANDICAP, MarketParams.AWAY, line, null, diff));
            } else {
                // Ни одна сторона не покрывает линию (разрыв между порогами).
                // Выбираем сторону, ближе к порогу покрытия.
                double homeDist = Math.abs(diff + l);
                double awayDist = Math.abs(diff - l);
                if (homeDist <= awayDist) {
                    picks.add(new Pick(MarketParams.HANDICAP, MarketParams.HOME, line, null, diff));
                } else {
                    picks.add(new Pick(MarketParams.HANDICAP, MarketParams.AWAY, line, null, diff));
                }
            }
        }

        boolean both = home >= 1 && away >= 1;
        picks.add(new Pick(MarketParams.BOTH_SCORE, both ? MarketParams.OVER : MarketParams.UNDER,
                BOTH_SCORE_LINE, null, both ? 1 : 0));

        String outcome = home > away ? MarketParams.HOME_WIN
                : home < away ? MarketParams.AWAY_WIN : MarketParams.DRAW;
        picks.add(new Pick(MarketParams.MATCH_RESULT, outcome, BINARY_LINE, null, 1));

        return picks;
    }

    /** Фактический результат ставки по матчу. */
    public static BetEvaluator.Outcome settle(Pick pick, SimpleGame game) {
        return switch (pick.market()) {
            case MarketParams.TEAM_TOTAL -> BetEvaluator.settle(pick.market(), pick.side(), pick.line(),
                    pick.predicted(), MarketParams.HOME.equals(pick.teamRef())
                            ? game.scoredByHome() : game.scoredByAway());
            case MarketParams.TOTAL -> BetEvaluator.settle(pick.market(), pick.side(), pick.line(),
                    pick.predicted(), game.total());
            case MarketParams.HANDICAP -> BetEvaluator.settle(pick.market(), pick.side(), pick.line(),
                    pick.predicted(), game.scoredByHome() - game.scoredByAway());
            case MarketParams.BOTH_SCORE -> BetEvaluator.settle(pick.market(), pick.side(), pick.line(),
                    pick.predicted(), game.scoredByHome() >= 1 && game.scoredByAway() >= 1 ? 1 : 0);
            case MarketParams.MATCH_RESULT -> {
                // Исход играется по основным трём периодам: после овертайма ничьих не бывает.
                int h = game.homeGoalsReg();
                int a = game.awayGoalsReg();
                boolean hit = switch (pick.side()) {
                    case MarketParams.HOME_WIN -> h > a;
                    case MarketParams.AWAY_WIN -> h < a;
                    default -> h == a;
                };
                yield hit ? BetEvaluator.Outcome.WIN : BetEvaluator.Outcome.LOSE;
            }
            // Страховка исхода: «1X» — хозяева не проиграли, «2X» — не проиграли гости.
            // Считается по основным трём периодам, как и сам исход.
            case MarketParams.DOUBLE_CHANCE -> BetEvaluator.settle(pick.market(), pick.side(),
                    pick.line(), pick.predicted(), game.homeGoalsReg() - game.awayGoalsReg());
            default -> BetEvaluator.Outcome.PUSH;
        };
    }
}
