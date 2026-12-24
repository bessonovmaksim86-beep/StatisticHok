package ru.hockey.stats.calc;

import java.util.Optional;

/**
 * Обратный расчёт метода: та же ставка, но с противоположной стороны.
 *
 * <p>Постановка пользователя: «если метод показывает ТБ 5,5 — ставим ТМ 5,5 и считаем
 * плюсом матч, который закончился ТМ 5,5». Выборка матчей остаётся той же, что и у
 * базового метода (эти же матчи, которые {@code Метод1} оценил так же), меняется только
 * направление ставки. Имя варианта — {@code ОМетод1} … {@code ОМетод7}.
 *
 * <p>Что инвертируется:
 * <ul>
 *   <li>тотал матча и тотал команды: больше ↔ меньше, линия и команда те же;</li>
 *   <li>фора: хозяева ↔ гости, линия та же (линия хранится от лица хозяев);</li>
 *   <li>«обе забьют»: да ↔ нет;</li>
 *   <li>исход: П1 ↔ П2. У ничьей противоположного исхода нет — «не ничья» это не один
 *       рынок, а сразу два, поэтому ничья в обратный метод не переходит;</li>
 *   <li>двойной шанс: 1X ↔ 2X.</li>
 * </ul>
 *
 * <p>Коэффициент берётся из архива по новой стороне: у «меньше» своя цена, а не средняя
 * из двух. Если котировки на противоположную сторону нет, матч в статистику не попадает —
 * то же правило, что и у страховки.
 */
public final class Inverse {

    /** Префикс обратного метода. */
    public static final String PREFIX = "О";

    private Inverse() {
    }

    /** Имя обратного метода: «Метод1» → «ОМетод1». */
    public static String name(String method) {
        return PREFIX + method;
    }

    /** Обратный это метод или нет: «ОМетод1» → true. */
    public static boolean isInverse(String method) {
        return method != null && method.startsWith(PREFIX);
    }

    /** Базовый метод без префикса: «ОМетод1» → «Метод1». */
    public static String strip(String method) {
        return isInverse(method) ? method.substring(PREFIX.length()) : method;
    }

    /** Все обратные источники: ОМетод1 … ОМетод7. */
    public static java.util.List<String> allMethods() {
        return TotalPredictor.METHODS.stream().map(Inverse::name).toList();
    }

    /**
     * Инверсия одной ставки: противоположная сторона на той же линии.
     *
     * @return пустой результат, если противоположной стороны не существует (ничья)
     */
    public static Optional<ScorePicks.Pick> flip(ScorePicks.Pick pick) {
        return switch (pick.market()) {
            case MarketParams.TOTAL, MarketParams.TEAM_TOTAL -> Optional.of(new ScorePicks.Pick(
                    pick.market(), oppositeSide(pick.side()), pick.line(), pick.teamRef(), pick.predicted()));
            case MarketParams.HANDICAP -> Optional.of(new ScorePicks.Pick(
                    pick.market(), oppositeSide(pick.side()), pick.line(), null, pick.predicted()));
            case MarketParams.BOTH_SCORE -> Optional.of(new ScorePicks.Pick(
                    pick.market(), oppositeSide(pick.side()), pick.line(), null, pick.predicted()));
            case MarketParams.MATCH_RESULT -> MarketParams.DRAW.equals(pick.side())
                    ? Optional.empty()
                    : Optional.of(new ScorePicks.Pick(pick.market(), oppositeSide(pick.side()),
                    pick.line(), null, pick.predicted()));
            case MarketParams.DOUBLE_CHANCE -> Optional.of(new ScorePicks.Pick(
                    pick.market(), oppositeSide(pick.side()), pick.line(), null, pick.predicted()));
            default -> Optional.empty();
        };
    }

    /** Ставки обратного метода: те же матчи, что и у базового, но на противоположной стороне. */
    public static java.util.List<ScorePicks.Pick> picksFor(String baseMethod, int home, int away) {
        java.util.List<ScorePicks.Pick> out = new java.util.ArrayList<>();
        for (ScorePicks.Pick pick : ScorePicks.forScore(home, away)) {
            flip(pick).ifPresent(out::add);
        }
        return out;
    }

    private static String oppositeSide(String side) {
        if (MarketParams.OVER.equals(side)) {
            return MarketParams.UNDER;
        }
        if (MarketParams.UNDER.equals(side)) {
            return MarketParams.OVER;
        }
        if (MarketParams.HOME.equals(side)) {
            return MarketParams.AWAY;
        }
        if (MarketParams.AWAY.equals(side)) {
            return MarketParams.HOME;
        }
        if (MarketParams.HOME_WIN.equals(side)) {
            return MarketParams.AWAY_WIN;
        }
        if (MarketParams.AWAY_WIN.equals(side)) {
            return MarketParams.HOME_WIN;
        }
        return side;
    }
}