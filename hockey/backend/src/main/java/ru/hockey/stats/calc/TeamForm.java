package ru.hockey.stats.calc;

/**
 * Форма команды: средние забитые/пропущенные дома и в гостях по последним N матчам.
 *
 * В исходном StaticsBase.df5() среднее делилось на заданное окно (day), а не на реальное
 * число сыгранных матчей, из-за чего команде с 3 матчами на окле 10 приписывался недобор втрое.
 * Здесь среднее считается по фактическому числу матчей (поле games), а окно N используется
 * только как ограничение выборки.
 *
 * <p>Поля {@code scoredHome}/{@code scoredAway}/{@code concededHome}/{@code concededAway} —
 * «чистые» средние только по матчам соответствующей площадки; если таких матчей в окне не было,
 * они равны нулю. Поэтому в расчётах прогноза следует брать методы {@code attackAtHome()},
 * {@code attackAtAway()} и т. п.: они подставляют среднее по всем матчам окна, когда матчей
 * нужной площадки не набралось. Без этого команда, у которой в окне не было домашних игр,
 * получала прогноз «0 заброшенных», и все методы выдавали победу второй команды.
 */
public record TeamForm(int games,
                       int homeGames,
                       int awayGames,
                       double scoredAll,
                       double concededAll,
                       double scoredHome,
                       double concededHome,
                       double scoredAway,
                       double concededAway,
                       int minScored,
                       int maxScored,
                       int minConceded,
                       int maxConceded) {

    public static TeamForm empty() {
        return new TeamForm(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    public boolean hasData() {
        return games > 0;
    }

    /** Средняя результативность команды по всем матчам окна. */
    public double attack() {
        return scoredAll;
    }

    /** Сколько в среднем пропускает команда по всем матчам окна. */
    public double defence() {
        return concededAll;
    }

    /** Результативность в домашних матчах; при их отсутствии в окне — средняя по окну. */
    public double attackAtHome() {
        return homeGames > 0 ? scoredHome : scoredAll;
    }

    /** Результативность в гостевых матчах; при их отсутствии в окне — средняя по окну. */
    public double attackAtAway() {
        return awayGames > 0 ? scoredAway : scoredAll;
    }

    /** Пропускаемость домашних матчей; при их отсутствии в окне — средняя по окну. */
    public double concededAtHome() {
        return homeGames > 0 ? concededHome : concededAll;
    }

    /** Пропускаемость гостевых матчей; при их отсутствии в окне — средняя по окну. */
    public double concededAtAway() {
        return awayGames > 0 ? concededAway : concededAll;
    }

    /**
     * Средняя результативность «как раньше»: полусумма домашних и гостевых средних.
     *
     * Оставлено только для совместимости со старыми тестами — корректное среднее даёт
     * {@link #attack()}, потому что полусумма игнорирует разное число домашних и гостевых
     * матчей в окне.
     */
    @Deprecated
    public double avgScored() {
        return (scoredHome + scoredAway) / 2;
    }

    /** См. {@link #avgScored()}: корректное значение — {@link #defence()}. */
    @Deprecated
    public double avgConceded() {
        return (concededHome + concededAway) / 2;
    }

    /** Суммарный «ритм» команды: сколько шайб проходит через её матчи. */
    public double tempo() {
        return attack() + defence();
    }
}
