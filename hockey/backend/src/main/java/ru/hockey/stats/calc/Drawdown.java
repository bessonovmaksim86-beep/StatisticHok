package ru.hockey.stats.calc;

/**
 * Просадка кривой прибыли flat-ставок.
 *
 * <p>Ставка всегда одна и та же (1 единица), поэтому счёт меняется на {@code coef − 1}
 * при выигрыше и на {@code −1} при проигрыше. Пик — максимум счёта за историю,
 * просадка — насколько счёт ниже пика. В отличие от серии поражений подряд просадка
 * учитывает коэффициенты: десять поражений по 2.5 дороже десяти по 1.2.
 *
 * <p>{@link #current()} — просадка на конец истории («где счёт сидит сейчас»),
 * {@link #max()} — худшее падение за историю. Обе величины неотрицательны.
 */
public final class Drawdown {

    private double equity;
    private double peak;
    private double max;

    /** Добавить исход одной ставки: {@code coef − 1} при выигрыше, {@code −1} при проигрыше. */
    public void add(double pnl) {
        equity += pnl;
        if (equity > peak) {
            peak = equity;
        }
        if (peak - equity > max) {
            max = peak - equity;
        }
    }

    /** Счёт на конец истории в единицах ставки. */
    public double equity() {
        return equity;
    }

    /** Просадка на конец истории. */
    public double current() {
        return Math.max(0, peak - equity);
    }

    /** Худшая просадка за историю. */
    public double max() {
        return max;
    }
}