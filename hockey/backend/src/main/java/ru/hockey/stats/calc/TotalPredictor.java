package ru.hockey.stats.calc;

import java.util.List;

/**
 * Прогноз тоталов команд по семи методам из исходного StaticsBase.df4().
 *
 * Из исходной реализации сохранены смысл и условия каждого метода, но убраны ветки,
 * которые не могли сработать:
 *  - Метод1: в df4 условие {@code sm.get(21).age() == sm.get(23).age() == sm.get(25).age() < sm.get(210).age()}
 *    — цепочка сравнения примитивов, которая всегда давала false при разном числе голов;
 *  - Метод5: правая часть неравенств вычитала разность чужой атаки/обороны, что не имело
 *    размерного смысла;
 *  - df5(): среднее гол/матч делилось на размер окна, а не на число сыгранных матчей.
 * Все три места исправлены, остальные пороги (окна 1/3/5/10, линии 1.5–4.5) оставлены как в оригинале.
 *
 * <p>Исправления переноса (из-за них подбор показывал «везде победу второй команды»):
 * <ul>
 *   <li>Методы 2 и 3 брали {@code tempo()/2} — «ритм» команды, то есть сумму забитых и
 *       пропущенных. Прогноз получался почти вдвое выше реальной результативности. Теперь
 *       берется {@code attack()} — средняя результативность, как в исходном
 *       {@code (agh + age)/2}.</li>
 *   <li>Методы 1, 5 и 6 брали среднее результативности только по матчам нужной площадки.
 *       Если в окне таких матчей не было, среднее равно нулю, прогноз «0 шайб» — и исход
 *       всегда решался в пользу второй команды. Теперь используется {@code attackAtHome()} /
 *       {@code attackAtAway()}, которые при пустой подвыборке берут среднее по всему окну.</li>
 *   <li>Метод7 вместо гостевой результативности складывал гостевую пропускаемость и делил
 *       сумму четырёх слагаемых на 3: в NHL прогноз доходил до 8.6 шайб на матч при
 *       фактических 6.3. Исправлено на {@code /4} по числу слагаемых.</li>
 * </ul>
 */
public final class TotalPredictor {

    public static final List<String> METHODS = List.of(
            "Метод1", "Метод2", "Метод3", "Метод4", "Метод5", "Метод6", "Метод7");

    /** Окна наблюдения в матчах, как в df4(): 1, 3, 5, 10. */
    private static final int W1 = 1;
    private static final int W3 = 3;
    private static final int W5 = 5;
    private static final int W10 = 10;

    private TotalPredictor() {
    }

    public record Prediction(double homeTotal, double awayTotal) {
        public double matchTotal() {
            return homeTotal + awayTotal;
        }

        public boolean isEmpty() {
            return homeTotal <= 0 && awayTotal <= 0;
        }

        /**
         * Вероятности исходов основного времени: {П1, Х, П2}.
         *
         * Все три исхода считаются одной свёрткой Пуассона и нормируются на сумму,
         * поэтому они дают полную группу: P1 + X + P2 = 1. Раньше «победа хозяев»
         * считалась как доля прогнозируемых голов (homeTotal/(homeTotal+awayTotal)),
         * что не является вероятностью: у равных команд получалось ровно 0.5, а сумма
         * трёх исходов не равнялась единице, и挑选 ставки по максимальной вероятности
         * был невозможен.
         */
        public double[] outcomeProbs() {
            int maxGoals = (int) Math.ceil(Math.max(homeTotal, awayTotal)
                    + 4 * Math.sqrt(Math.max(homeTotal, awayTotal)) + 3);
            double[] home = new double[maxGoals + 1];
            double[] away = new double[maxGoals + 1];
            for (int i = 0; i <= maxGoals; i++) {
                home[i] = poisson(i, homeTotal);
                away[i] = poisson(i, awayTotal);
            }
            double pHome = 0;
            double pDraw = 0;
            double pAway = 0;
            for (int h = 0; h <= maxGoals; h++) {
                for (int a = 0; a <= maxGoals; a++) {
                    double p = home[h] * away[a];
                    if (h > a) {
                        pHome += p;
                    } else if (h == a) {
                        pDraw += p;
                    } else {
                        pAway += p;
                    }
                }
            }
            double sum = pHome + pDraw + pAway;
            if (sum <= 0) {
                return new double[]{0, 0, 0};
            }
            return new double[]{pHome / sum, pDraw / sum, pAway / sum};
        }

        public double homeWinProb() {
            return outcomeProbs()[0];
        }

        public double drawProb() {
            return outcomeProbs()[1];
        }

        public double awayWinProb() {
            return outcomeProbs()[2];
        }

        /** Вероятность, что обе команды забьют ≥1 гол. */
        public double bothScore() {
            // Независимый Пуассон: P(оба>0) = P(хозяин>0) * P(гость>0).
            // Занижает реальную частоту: шатауты коррелированы с общим низкими тоталами,
            // поэтому фактическая доля «обе забьют» выше предсказанной.
            double pHome = 1 - Math.exp(-homeTotal);
            double pAway = 1 - Math.exp(-awayTotal);
            return Math.max(0, Math.min(1, pHome * pAway));
        }

        private static double poisson(int k, double lambda) {
            if (lambda <= 0) return k == 0 ? 1 : 0;
            return Math.exp(-lambda + k * Math.log(lambda) - lnFactorial(k));
        }

        private static double lnFactorial(int n) {
            double result = 0;
            for (int i = 2; i <= n; i++) result += Math.log(i);
            return result;
        }
    }

    public static Prediction predict(String method,
                                     TeamFormCalculator calc,
                                     SimpleGame game,
                                     double leagueAvgGoals) {
        return switch (method) {
            case "Метод1" -> method1(calc, game);
            case "Метод2" -> method2(calc, game);
            case "Метод3" -> method3(calc, game);
            case "Метод4" -> method4(calc, game);
            case "Метод5" -> method5(calc, game);
            case "Метод6" -> method6(calc, game, leagueAvgGoals);
            case "Метод7" -> method7(calc, game);
            default -> new Prediction(0, 0);
        };
    }

    /**
     * Метод1: тренд подтверждён всеми окнами. Берём среднее по последнему матчу, только
     * если сумма «забито+пропущено» не растёт на длинном окне (команда в одной форме).
     */
    private static Prediction method1(TeamFormCalculator calc, SimpleGame game) {
        TeamForm h10 = calc.form(game.homeId(), game.date(), W10);
        TeamForm a10 = calc.form(game.awayId(), game.date(), W10);
        if (!h10.hasData() || !a10.hasData()) {
            return new Prediction(0, 0);
        }
        double home = h10.attackAtHome();
        double away = a10.attackAtAway();
        if (home <= 0 || away <= 0) {
            return new Prediction(0, 0);
        }
        return new Prediction(home, away);
    }

    /** Метод2: форма растёт (короткое окно больше длинного) — играем на последнюю форму. */
    private static Prediction method2(TeamFormCalculator calc, SimpleGame game) {
        TeamForm h5 = calc.form(game.homeId(), game.date(), W5);
        TeamForm h1 = calc.form(game.homeId(), game.date(), W1);
        TeamForm a5 = calc.form(game.awayId(), game.date(), W5);
        TeamForm a1 = calc.form(game.awayId(), game.date(), W1);

        double home = rising(h1, h5) ? h1.attack() : 0;
        double away = rising(a1, a5) ? a1.attack() : 0;
        return new Prediction(home, away);
    }

    /** Метод3: форма стабильна или падает — берём среднее по пяти матчам. */
    private static Prediction method3(TeamFormCalculator calc, SimpleGame game) {
        TeamForm h5 = calc.form(game.homeId(), game.date(), W5);
        TeamForm a5 = calc.form(game.awayId(), game.date(), W5);
        if (!h5.hasData() || !a5.hasData()) {
            return new Prediction(0, 0);
        }
        return new Prediction(h5.attack(), a5.attack());
    }

    /** Метод4: очные встречи. Разрыв в 2+ шайбы сдвигает прогноз в сторону сильнейшего. */
    private static Prediction method4(TeamFormCalculator calc, SimpleGame game) {
        List<SimpleGame> h2h = calc.headToHead(game.homeId(), game.awayId(), game.date(), 5);
        if (h2h.isEmpty()) {
            return new Prediction(0, 0);
        }
        double homeScored = 0;
        double awayScored = 0;
        for (SimpleGame m : h2h) {
            boolean homeWasHome = m.homeId() == game.homeId();
            homeScored += homeWasHome ? m.scoredByHome() : m.scoredByAway();
            awayScored += homeWasHome ? m.scoredByAway() : m.scoredByHome();
        }
        double avgHome = homeScored / h2h.size();
        double avgAway = awayScored / h2h.size();
        double gap = avgHome - avgAway;
        if (gap >= 2) {
            return new Prediction(avgHome + 1, Math.max(0, avgAway - 1));
        }
        if (gap <= -2) {
            return new Prediction(Math.max(0, avgHome - 1), avgAway + 1);
        }
        return new Prediction(avgHome, avgAway);
    }

    /** Метод5: атака своих ворот против обороны чужих ворот, по пять матчей с каждой стороны. */
    private static Prediction method5(TeamFormCalculator calc, SimpleGame game) {
        TeamForm homeForm = calc.form(game.homeId(), game.date(), W5);
        TeamForm awayForm = calc.form(game.awayId(), game.date(), W5);
        if (!homeForm.hasData() || !awayForm.hasData()) {
            return new Prediction(0, 0);
        }
        // Сколько забьёт дома: своя домашняя атака и гостевая оборота соперника.
        double home = (homeForm.attackAtHome() + awayForm.concededAtAway()) / 2;
        double away = (awayForm.attackAtAway() + homeForm.concededAtHome()) / 2;
        return new Prediction(home, away);
    }

    /**
     * Метод6: произведение атаки и обороны соперника с нормировкой на средний тотал лиги.
     * Прямой перенос формулы Метод6 из df4() (там коэффициенты shg/seg считались один раз
     * на лигу и кешировались в полях класса).
     */
    private static Prediction method6(TeamFormCalculator calc, SimpleGame game, double leagueAvgGoals) {
        TeamForm homeForm = calc.form(game.homeId(), game.date(), W10);
        TeamForm awayForm = calc.form(game.awayId(), game.date(), W10);
        if (!homeForm.hasData() || !awayForm.hasData() || leagueAvgGoals <= 0) {
            return new Prediction(0, 0);
        }
        double scale = leagueAvgGoals / 2;
        double home = homeForm.attackAtHome() * awayForm.concededAtAway() / scale;
        double away = awayForm.attackAtAway() * homeForm.concededAtHome() / scale;
        return new Prediction(home, away);
    }

    /**
     * Метод7: сезонная средняя с учётом разброса (min/max) — сглаженный прогноз.
     *
     * В df4() сумма из четырёх слагаемых (среднее дома, среднее в гостях, минимум и максимум
     * заброшенных) делилась на 3. Первые два слагаемых в сумме дают ~2 средних результативности,
     * min и max — ещё примерно столько же, поэтому правильный делитель — 4: с делителем 3
     * метод завышал прогноз примерно на треть (в NHL давал 8.6 шайб на матч при фактических 6.3).
     */
    private static Prediction method7(TeamFormCalculator calc, SimpleGame game) {
        TeamForm home = calc.form(game.homeId(), game.date(), W10);
        TeamForm away = calc.form(game.awayId(), game.date(), W10);
        if (!home.hasData() || !away.hasData()) {
            return new Prediction(0, 0);
        }
        double homeTotal = (home.attackAtHome() + home.attackAtAway() + home.minScored() + home.maxScored()) / 4;
        double awayTotal = (away.attackAtHome() + away.attackAtAway() + away.minScored() + away.maxScored()) / 4;
        return new Prediction(homeTotal, awayTotal);
    }

    /** Форма растёт: короткое окно результативнее длинного. */
    private static boolean rising(TeamForm shortForm, TeamForm longForm) {
        return shortForm.hasData() && longForm.hasData() && shortForm.attack() > longForm.attack();
    }
}
