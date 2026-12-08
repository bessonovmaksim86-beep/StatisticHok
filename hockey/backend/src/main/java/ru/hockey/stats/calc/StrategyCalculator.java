package ru.hockey.stats.calc;

import java.util.List;
import java.util.Optional;

/**
 * Четыре стратегии на сериях результатов — перенос расчёта из JavaFX-версии
 * ({@code StaticsBase.martSim/zaslonSim/kacheliSim/trendSim}).
 *
 * <p>Сигнал всегда вычисляется по исходам команды **строго до** рассматриваемого матча,
 * поэтому ставка никогда не использует результат самого этого матча (нет подглядывания
 * в будущее).
 *
 * <p>Исход берётся по основным трём периодам: в хоккее после овертайма ничьей не бывает,
 * и проигрыш в овертайме иначе разрывал бы серию побед так же, как разгром.
 */
public final class StrategyCalculator {

    /** Названия стратегий в порядке вывода. */
    public static final List<String> STRATEGIES = List.of("Март", "Заслон", "Качели", "Трендовая");

    /** Длина серии для «Март», «Заслон» и «Качели». */
    public static final int SERIA = 3;

    /** Окно и порог для «Трендовой»: 4 результата из 5. */
    public static final int TREND_WINDOW = 5;
    public static final int TREND_MIN = 4;

    /** Базовая ставка в условных единицах. */
    public static final double BASE_STAKE = 1.00;

    private StrategyCalculator() {
    }

    /**
     * Сигнал стратегии.
     *
     * @param strategy название стратегии
     * @param onTeam   {@code true} — ставить на команду, у которой считали серию;
     *                 {@code false} — ставить на её соперника
     * @param reason   человекочитаемое объяснение для интерфейса
     */
    public record Signal(String strategy, boolean onTeam, String reason) {
    }

    /**
     * Сигнал по последним исходам команды.
     *
     * @param results исходы команды от старых к новым («W»/«L»/«D»), как отдаёт
     *                {@link TeamFormCalculator#results}
     */
    public static Optional<Signal> signal(String strategy, List<String> results) {
        return switch (strategy) {
            case "Март" -> mart(results);
            case "Заслон" -> zaslon(results);
            case "Качели" -> kacheli(results);
            case "Трендовая" -> trend(results);
            default -> Optional.empty();
        };
    }

    /** МАРТ: три победы подряд — на команду, три поражения подряд — на её соперника. */
    private static Optional<Signal> mart(List<String> results) {
        if (results.size() < SERIA) {
            return Optional.empty();
        }
        List<String> last = results.subList(results.size() - SERIA, results.size());
        if (last.stream().allMatch("W"::equals)) {
            return Optional.of(new Signal("Март", true, SERIA + " победы подряд — на команду"));
        }
        if (last.stream().allMatch("L"::equals)) {
            return Optional.of(new Signal("Март", false, SERIA + " поражения подряд — на соперника"));
        }
        return Optional.empty();
    }

    /** ЗАСЛОН: три поражения подряд — верим, что команда перестанет проигрывать. */
    private static Optional<Signal> zaslon(List<String> results) {
        if (results.size() < SERIA) {
            return Optional.empty();
        }
        List<String> last = results.subList(results.size() - SERIA, results.size());
        return last.stream().allMatch("L"::equals)
                ? Optional.of(new Signal("Заслон", true, SERIA + " поражения подряд — ждём непроигрыша"))
                : Optional.empty();
    }

    /** КАЧЕЛИ: три победы подряд — ждём спада, играем против команды. */
    private static Optional<Signal> kacheli(List<String> results) {
        if (results.size() < SERIA) {
            return Optional.empty();
        }
        List<String> last = results.subList(results.size() - SERIA, results.size());
        return last.stream().allMatch("W"::equals)
                ? Optional.of(new Signal("Качели", false, SERIA + " победы подряд — играем против"))
                : Optional.empty();
    }

    /** ТРЕНДОВАЯ: 4 победы из 5 — на команду, 4 поражения из 5 — на соперника. */
    private static Optional<Signal> trend(List<String> results) {
        if (results.size() < TREND_WINDOW) {
            return Optional.empty();
        }
        List<String> last = results.subList(results.size() - TREND_WINDOW, results.size());
        int w = (int) last.stream().filter("W"::equals).count();
        int l = (int) last.stream().filter("L"::equals).count();
        if (w >= TREND_MIN) {
            return Optional.of(new Signal("Трендовая", true, w + " побед из " + TREND_WINDOW + " — на команду"));
        }
        if (l >= TREND_MIN) {
            return Optional.of(new Signal("Трендовая", false, l + " поражений из " + TREND_WINDOW + " — на соперника"));
        }
        return Optional.empty();
    }

    /**
     * Следующая ставка мартингейла: такая, чтобы при выигрыше отыграть проигранное
     * и остаться в плюсе на базовую ставку.
     *
     * @param lost   сумма проигрышей текущей цепочки
     * @param coef   коэффициент следующей ставки
     * @return ставка, округлённая вверх до centов; {@code null}, если коэффициент не годится
     */
    public static double nextStake(double lost, double coef) {
        if (coef <= 1) {
            return Double.NaN;
        }
        return Math.ceil((lost + BASE_STAKE) / (coef - 1) * 100) / 100.0;
    }
}
