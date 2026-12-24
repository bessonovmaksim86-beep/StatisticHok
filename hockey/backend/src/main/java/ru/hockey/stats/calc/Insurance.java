package ru.hockey.stats.calc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Страховка методов: та же ставка, но на линии, сдвинутой в безопасную сторону.
 *
 * <p>Постановка пользователя: «метод показал ТБ 5,5 — подстрахуем его ТБ 4,5, а затем
 * ТБ 3,5; если победа 1 — страховкой будет “команда 1 не проиграет”». Значит страховка —
 * это не вторая противоположная ставка, а <b>пересчёт той же выборки метода на соседней,
 * более проходимой линии</b>: матчи те же, оценка — по линии, сдвинутой на 1 ({@code _1})
 * или на 2 ({@code _2}) шайбы.
 *
 * <p>Сдвиг всегда в сторону «проходит чаще», поэтому для «больше» линия уменьшается,
 * для «меньше» — увеличивается, а для форы линия растёт в пользу той стороны, на которую
 * ставим:
 * <ul>
 *   <li>тотал матча и тотал команды: больше 5,5 → 4,5 → 3,5; меньше 5,5 → 6,5 → 7,5;</li>
 *   <li>фора: линия хранится от лица хозяев, поэтому она всегда сдвигается в сторону,
 *       где ставка проходит чаще: хозяева −1,5 → −0,5 → +0,5, гости −1,5 (линия хозяев
 *       +1,5) → −0,5 (линия +0,5) → +0,5 (линия −0,5);</li>
 *   <li>исход: П1 → «двойной шанс 1X» (хозяева не проиграют в основное время),
 *       П2 → «2X». Второй ступени у исхода нет: «не проиграет» уже крайняя мягкая линия;</li>
 *   <li>«обе забьют» — бинарный рынок, сдвигать нечего.</li>
 * </ul>
 *
 * <p>Коэффициент страховочной ставки берётся из архива <b>по новой линии</b>. Если
 * котировки на неё нет, матч в статистику не попадает (правило пользователя: «выкидываем»)
 * — ROI по выдуманной цене искажал бы картину.
 */
public final class Insurance {

    /** Ступени страховки: {@code Метод1_1} и {@code Метод1_2}. */
    public static final List<Integer> LEVELS = List.of(1, 2);

    /** Служебная линия бинарных рынков — та же, что у {@link ScorePicks}. */
    private static final BigDecimal BINARY_LINE = new BigDecimal("0.50");

    private Insurance() {
    }

    /** Имя варианта метода: уровень 0 — базовый, иначе «Метод1_1» / «Метод1_2». */
    public static String name(String method, int level) {
        return level <= 0 ? method : method + "_" + level;
    }

    /** Уровень страховки, зашитый в имя: «Метод1_2» → 2, «Метод1» → 0. */
    public static int levelOf(String method) {
        if (method == null) {
            return 0;
        }
        int at = method.lastIndexOf('_');
        if (at < 0 || at == method.length() - 1) {
            return 0;
        }
        String suffix = method.substring(at + 1);
        for (int level : LEVELS) {
            if (String.valueOf(level).equals(suffix)) {
                return level;
            }
        }
        return 0;
    }

    /** Базовый метод без суффикса страховки: «Метод1_2» → «Метод1». */
    public static String base(String method) {
        return levelOf(method) == 0 ? method : method.substring(0, method.lastIndexOf('_'));
    }

    /** Все источники прогноза счёта: семь методов и их две ступени страховки. */
    public static List<String> allMethods() {
        List<String> out = new ArrayList<>();
        for (String method : TotalPredictor.METHODS) {
            out.add(method);
            for (int level : LEVELS) {
                out.add(name(method, level));
            }
        }
        return out;
    }

    /**
     * Страховочная ставка: та же сторона, линия сдвинута на {@code level} шагов.
     *
     * @return пустой результат, если у рынка нет второй ступени (исход, «обе забьют»)
     */
    public static Optional<ScorePicks.Pick> shift(ScorePicks.Pick pick, int level) {
        if (level <= 0) {
            return Optional.of(pick);
        }
        BigDecimal step = BigDecimal.valueOf(level);
        return switch (pick.market()) {
            case MarketParams.TOTAL, MarketParams.TEAM_TOTAL -> Optional.of(new ScorePicks.Pick(
                    pick.market(), pick.side(),
                    MarketParams.OVER.equals(pick.side())
                            ? pick.line().subtract(step) : pick.line().add(step),
                    pick.teamRef(), pick.predicted()));
            case MarketParams.HANDICAP -> Optional.of(new ScorePicks.Pick(
                    pick.market(), pick.side(),
                    MarketParams.HOME.equals(pick.side())
                            ? pick.line().add(step) : pick.line().subtract(step),
                    null, pick.predicted()));
            // Исход: П1 → «1X», П2 → «2X». Ничью страховать нечем — «не проиграет»
            // для неё не существует, а «обе забьют» — бинарный рынок.
            case MarketParams.MATCH_RESULT -> level == 1 && !MarketParams.DRAW.equals(pick.side())
                    ? Optional.of(new ScorePicks.Pick(MarketParams.DOUBLE_CHANCE,
                    MarketParams.HOME_WIN.equals(pick.side()) ? MarketParams.HOME : MarketParams.AWAY,
                    BINARY_LINE, null, pick.predicted()))
                    : Optional.empty();
            default -> Optional.empty();
        };
    }

    /** Все ставки метода с учётом ступени страховки: базовая и, если есть, сдвинутая. */
    public static List<ScorePicks.Pick> picksFor(String method, int home, int away) {
        List<ScorePicks.Pick> out = new ArrayList<>();
        for (ScorePicks.Pick pick : ScorePicks.forScore(home, away)) {
            shift(pick, levelOf(method)).ifPresent(out::add);
        }
        return out;
    }
}