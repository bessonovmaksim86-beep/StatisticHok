package ru.hockey.stats.calc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Стратегии ставок на НБА, перенесённые из публичных источников и проверенные на истории.
 *
 * <p>Отличия от хоккейных {@link StrategyCalculator}, вытекающие из специфики НБА:
 * <ul>
 *   <li>ничьих не бывает, поэтому рынок «исход» бинарный и серия побед/поражений
 *       рвётся только поражением, а не овертаймом;</li>
 *   <li>главный фактор усталости — <b>дни отдыха</b>: команда на второй игре за два дня
 *       (back-to-back) исторически слабее, и это самый частый сигнал в НБА;</li>
 *   <li>счёт высокий (100+), поэтому тотал — осмысленный рынок, а «обе забьют» нет.</li>
 * </ul>
 *
 * <p>Как и в хоккее, сигнал считается по данным <b>строго до</b> даты матча: серия,
 * дни отдыха и средний тотал берутся из завершившихся игр. Ставка никогда не видит
 * результат того матча, на который ставится.
 */
public final class NbaStrategies {

    /** Названия стратегий в порядке вывода в интерфейсе. */
    public static final List<String> STRATEGIES = List.of(
            "Отдых", "Back-to-back", "Три за четыре", "Выездная серия",
            "Горячая рука", "Против серии", "Отскок", "Летдаун", "Ответ после разгрома",
            "Реванш", "Дом", "Тотал", "Командный тотал", "Аутсайдер дома");

    /** Серия побед/поражений для «Горячей руки», «Отскока» и «Против серии». */
    public static final int STREAK = 3;

    /** Порог преимущества в днях отдыха для стратегии «Отдых». */
    public static final int REST_EDGE = 2;

    /** Сколько последних матчей смотрим для среднего тотала. */
    public static final int TOTAL_WINDOW = 10;

    /** Порог среднего тотала матча для стратегии «Тотал». */
    public static final double TOTAL_LINE = 224.5;

    /** С какой игры выездной серии срабатывает «Выездная серия» (включая текущую). */
    public static final int TRIP_GAMES = 3;

    /** Разгром: победа/поражение с разницей не менее этого числа очков. */
    public static final int BLOWOUT = 15;

    /** Через сколько дней после разгрома «Летдаун» и «Ответ» ещё актуальны. */
    public static final int SPOT_WINDOW_DAYS = 5;

    /** Минимум матчей в окне для стратегии «Командный тотал». */
    public static final int TEAM_TOTAL_MIN_GAMES = 5;

    /** Минимальное отклонение среднего очка команда-линии, чтобы ставить «Командный тотал». */
    public static final double TEAM_TOTAL_EDGE = 3.0;

    private NbaStrategies() {
    }

    /**
     * Сигнал стратегии: на какую сторону ставить и почему.
     *
     * @param strategy название стратегии
     * @param market   рынок ставки ({@link MarketParams})
     * @param side     сторона: HOME/AWAY для исхода и форы, OVER/UNDER для тотала
     * @param line     линия рынка (для MATCH_RESULT — служебная 0.50)
     * @param teamRef  команда, к которой относится индивидуальная линия (для тотала — null)
     * @param reason   человекочитаемое обоснование для интерфейса
     */
    public record Signal(String strategy, String market, String side, BigDecimal line,
                         String teamRef, String reason, Double expectedTotal) {

        /** Сигнал без ожидаемого тотала: все рынки, кроме «Тотал». */
        public Signal(String strategy, String market, String side, BigDecimal line,
                      String teamRef, String reason) {
            this(strategy, market, side, line, teamRef, reason, null);
        }
    }

    /**
     * Всё, что нужно стратегии о матче, собранное по состоянию «до игры».
     *
     * @param homeRestDays дней отдыха хозяев перед матчем (0 — вторая игра за два дня)
     * @param awayRestDays дней отдыха гостей перед матчем
     * @param homeResults  исходы хозяев от старых к новым: W/L
     * @param awayResults  исходы гостей от старых к новым: W/L
     * @param homeAvgTotal средний суммарный тотал матчей хозяев в окне
     * @param awayAvgTotal средний суммарный тотал матчей гостей в окне
     * @param homeGames    сколько матчей учтено в среднем хозяев
     * @param awayGames    сколько матчей учтено в среднем гостей
     * @param homeGames4  сколько игр хозяев за последние четыре дня до матча
     * @param awayGames4  сколько игр гостей за последние четыре дня до матча
     * @param homeRevenge true, если хозяева проигрывали последнюю очную встречу
     * @param awayRevenge true, если гости проигрывали последнюю очную встречу
     * @param homeTripGames подряд сыгранных гостевых матчей хозяев до текущего (0 — не в серии)
     * @param awayTripGames подряд сыгранных гостевых матчей гостей до текущего (0 — не в серии)
     * @param homeLetdown true, если хозяева выиграли прошлый матч с разгромом недавно
     * @param awayLetdown true, если гости выиграли прошлый матч с разгромом недавно
     * @param homeBounce true, если хозяева недавно проиграли прошлый матч с разгромом
     * @param awayBounce true, если гости недавно проиграли прошлый матч с разгромом
     * @param homeAvgPoints среднее личное очко хозяев в окне
     * @param awayAvgPoints среднее личное очко гостей в окне
     * @param homeTtLine линия тотала хозяев у букмекера (null, если не котировался)
     * @param awayTtLine линия тотала гостей у букмекера (null, если не котировался)
     */
    public record Context(boolean isHomeGame,
                          int homeRestDays, int awayRestDays,
                          List<String> homeResults, List<String> awayResults,
                          double homeAvgTotal, double awayAvgTotal,
                          int homeGames, int awayGames,
                          int homeGames4, int awayGames4,
                          boolean homeRevenge, boolean awayRevenge,
                          int homeTripGames, int awayTripGames,
                          boolean homeLetdown, boolean awayLetdown,
                          boolean homeBounce, boolean awayBounce,
                          double homeAvgPoints, double awayAvgPoints,
                          Double homeTtLine, Double awayTtLine) {

        /** Дней отдыха у каждой стороны: 0 означает back-to-back. */
        public boolean homeOnBackToBack() {
            return homeRestDays <= 0;
        }

        public boolean awayOnBackToBack() {
            return awayRestDays <= 0;
        }

        /** Средняя оценка тотала матча по обеим командам. */
        public double expectedTotal() {
            int n = homeGames + awayGames;
            if (n == 0) {
                return 0;
            }
            return (homeAvgTotal * homeGames + awayAvgTotal * awayGames) / n;
        }

        private long wins(List<String> results) {
            return results.stream().filter("W"::equals).count();
        }

        /** Победа ли у команды в последних {@code n} играх подряд. */
        private boolean streakIs(List<String> results, String outcome) {
            if (results.size() < STREAK) {
                return false;
            }
            List<String> last = results.subList(results.size() - STREAK, results.size());
            return last.stream().allMatch(outcome::equals);
        }

        public boolean homeHot() {
            return streakIs(homeResults, "W");
        }

        public boolean homeCold() {
            return streakIs(homeResults, "L");
        }

        public boolean awayHot() {
            return streakIs(awayResults, "W");
        }

        public boolean awayCold() {
            return streakIs(awayResults, "L");
        }
    }

    /** Служебная линия бинарных рынков: у исхода линии нет. */
    public static final BigDecimal BINARY_LINE = new BigDecimal("0.50");

    /**
     * Сигнал одной стратегии по контексту матча.
     *
     * @return пустой Optional, если условие стратегии не выполнено
     */
    public static Optional<Signal> signal(String strategy, Context ctx) {
        return switch (strategy) {
            case "Отдых" -> rest(ctx);
            case "Back-to-back" -> b2b(ctx);
            case "Три за четыре" -> thirdInFour(ctx);
            case "Выездная серия" -> roadTrip(ctx);
            case "Горячая рука" -> hot(ctx);
            case "Против серии" -> fadeStreak(ctx);
            case "Отскок" -> bounce(ctx);
            case "Летдаун" -> letdown(ctx);
            case "Ответ после разгрома" -> bounceback(ctx);
            case "Реванш" -> revenge(ctx);
            case "Дом" -> homeEdge(ctx);
            case "Тотал" -> total(ctx);
            case "Командный тотал" -> teamTotal(ctx);
            case "Аутсайдер дома" -> homeUnderdog(ctx);
            default -> Optional.empty();
        };
    }

    /**
     * ВЫЕЗДНАЯ СЕРИЯ: гости в третьей и следующей игре подряд выездной серии.
     *
     * <p>Усталость от дорог накапливается: чем дальше серия, тем ниже защита и бросок
     * гостевой команды, а домашняя сторона этим пользуется. Порог — {@value #TRIP_GAMES}-я
     * игра серии: с неё усталость уже измерима, а линия букмекера компенсирует её не полностью.
     */
    private static Optional<Signal> roadTrip(Context ctx) {
        if (ctx.awayTripGames() >= TRIP_GAMES - 1) {
            return Optional.of(new Signal("Выездная серия", MarketParams.MATCH_RESULT,
                    MarketParams.HOME, BINARY_LINE, null,
                    "Гости в " + (ctx.awayTripGames() + 1) + "-й игре выездной серии — ставим на хозяев"));
        }
        return Optional.empty();
    }

    /**
     * LETDOWN (спад после пика): команда недавно разгромила соперника и играет следующую игру.
     *
     * <p>Эмоциональный пик выдыхается: после разгрома команда теряет концентрацию,
     * а рынок недооценивает этот спад. Ставим на соперника разогравшей стороны.
     */
    private static Optional<Signal> letdown(Context ctx) {
        if (ctx.homeLetdown() && !ctx.awayLetdown()) {
            return Optional.of(new Signal("Летдаун", MarketParams.MATCH_RESULT,
                    MarketParams.AWAY, BINARY_LINE, null,
                    "Хозяева недавно разгромили соперника — ждём спад после пика"));
        }
        if (ctx.awayLetdown() && !ctx.homeLetdown()) {
            return Optional.of(new Signal("Летдаун", MarketParams.MATCH_RESULT,
                    MarketParams.HOME, BINARY_LINE, null,
                    "Гости недавно разгромили соперника — ждём спад после пика"));
        }
        return Optional.empty();
    }

    /**
     * ОТВЕТ ПОСЛЕ РАЗГРОМА: команда недавно проиграла с разгромом и играет следующую игру.
     *
     * <p>Зеркало «Летдауна»: разгромное поражение мобилизует команду, и в следующей игре
     * она играет собраннее соперника. Ставим на разбитую сторону.
     */
    private static Optional<Signal> bounceback(Context ctx) {
        if (ctx.homeBounce() && !ctx.awayBounce()) {
            return Optional.of(new Signal("Ответ после разгрома", MarketParams.MATCH_RESULT,
                    MarketParams.HOME, BINARY_LINE, null,
                    "Хозяева недавно проиграли с разгромом — ждём ответную реакцию"));
        }
        if (ctx.awayBounce() && !ctx.homeBounce()) {
            return Optional.of(new Signal("Ответ после разгрома", MarketParams.MATCH_RESULT,
                    MarketParams.AWAY, BINARY_LINE, null,
                    "Гости недавно проиграли с разгромом — ждём ответную реакцию"));
        }
        return Optional.empty();
    }

    /**
     * ПРОТИВ СЕРИИ: три победы подряд — ставим на соперника.
     *
     * <p>Контр-гипотеза к «Горячей руке»: рынок часто переоценивает серии, и фаворит
     * после трёх побед переоценён. Стратегия-детектор: если она приносит больше,
     * чем «Горячая рука», значит серии работают против поставщиков линий, а не на них.
     */
    private static Optional<Signal> fadeStreak(Context ctx) {
        if (ctx.homeHot() && !ctx.awayHot()) {
            return Optional.of(new Signal("Против серии", MarketParams.MATCH_RESULT,
                    MarketParams.AWAY, BINARY_LINE, null,
                    STREAK + " победы хозяев подряд — контр-ставка против серии"));
        }
        if (ctx.awayHot() && !ctx.homeHot()) {
            return Optional.of(new Signal("Против серии", MarketParams.MATCH_RESULT,
                    MarketParams.HOME, BINARY_LINE, null,
                    STREAK + " победы гостей подряд — контр-ставка против серии"));
        }
        return Optional.empty();
    }

    /**
     * КОМАНДНЫЙ ТОТАЛ: среднее личное очко команды в последних играх против её линии
     * у букмекера.
     *
     * <p>Берётся сторона с наибольшим отклонением: если команда в форме забивает заметно
     * больше (меньше) своей линии — ставим больше (меньше) её индивидуальный тотал.
     * Отклонение меньше {@value #TEAM_TOTAL_EDGE} очка — сигнала нет: это шум, а не край.
     */
    private static Optional<Signal> teamTotal(Context ctx) {
        if (ctx.homeGames() < TEAM_TOTAL_MIN_GAMES || ctx.awayGames() < TEAM_TOTAL_MIN_GAMES) {
            return Optional.empty();
        }
        Double homeDev = ctx.homeTtLine() == null ? null
                : Math.abs(ctx.homeAvgPoints() - ctx.homeTtLine());
        Double awayDev = ctx.awayTtLine() == null ? null
                : Math.abs(ctx.awayAvgPoints() - ctx.awayTtLine());
        if (homeDev == null && awayDev == null) {
            return Optional.empty();
        }
        boolean home = awayDev == null || (homeDev != null && homeDev >= awayDev);
        double dev = home ? homeDev : awayDev;
        if (dev < TEAM_TOTAL_EDGE) {
            return Optional.empty();
        }
        double avg = home ? ctx.homeAvgPoints() : ctx.awayAvgPoints();
        double line = home ? ctx.homeTtLine() : ctx.awayTtLine();
        boolean over = avg > line;
        String teamRef = home ? MarketParams.HOME : MarketParams.AWAY;
        // Сторона и линия предварительные: реальную котировку сервис ищет по линии
        // букмекера для этой же команды (см. NbaStrategyService.teamTotalQuote).
        return Optional.of(new Signal("Командный тотал", MarketParams.TEAM_TOTAL,
                over ? MarketParams.OVER : MarketParams.UNDER,
                new BigDecimal(String.valueOf(Math.rint(line * 2) / 2)), teamRef,
                (home ? "Хозяева" : "Гости") + " в среднем " + String.format("%.1f", avg)
                        + " очков при линии " + String.format("%.1f", line), avg));
    }

    /**
     * ТРИ ЗА ЧЕТЫРЕ: команда отыграла три и более игр за последние четыре дня.
     *
     * <p>Это уже не «вторая игра за вечер», а накопленная усталость: при плотном отрезке
     * падает и защита, и бросок. Ставим на сторону с отдыхом, если разрыв в нагрузке
     * явный, а не на один матч.
     */
    private static Optional<Signal> thirdInFour(Context ctx) {
        boolean homeTired = ctx.homeGames4() >= 3 && ctx.awayGames4() <= 1;
        boolean awayTired = ctx.awayGames4() >= 3 && ctx.homeGames4() <= 1;
        if (homeTired && !awayTired) {
            return Optional.of(new Signal("Три за четыре", MarketParams.MATCH_RESULT,
                    MarketParams.AWAY, BINARY_LINE, null,
                    "Хозяева отыграли " + ctx.homeGames4() + " из 4 дней — ставим на гостей"));
        }
        if (awayTired && !homeTired) {
            return Optional.of(new Signal("Три за четыре", MarketParams.MATCH_RESULT,
                    MarketParams.HOME, BINARY_LINE, null,
                    "Гости отыграли " + ctx.awayGames4() + " из 4 дней — ставим на хозяев"));
        }
        return Optional.empty();
    }

    /**
     * РЕВАНШ: команда проиграла последнюю очную встречу с этим соперником.
     *
     * <p>Классический «спот» из аналитики НБА: проигравшая сторона в такой игре
     * мотивирована сильнее, и рынок этот фактор учитывает не полностью. Ставим только
     * когда реванш есть у одной стороны, иначе сигнал ничего не выбирает.
     */
    private static Optional<Signal> revenge(Context ctx) {
        if (ctx.homeRevenge() && !ctx.awayRevenge()) {
            return Optional.of(new Signal("Реванш", MarketParams.MATCH_RESULT,
                    MarketParams.HOME, BINARY_LINE, null,
                    "Хозяева проигрывали последнюю очную встречу — ждём реванш"));
        }
        if (ctx.awayRevenge() && !ctx.homeRevenge()) {
            return Optional.of(new Signal("Реванш", MarketParams.MATCH_RESULT,
                    MarketParams.AWAY, BINARY_LINE, null,
                    "Гости проигрывали последнюю очную встречу — ждём реванш"));
        }
        return Optional.empty();
    }

    /**
     * ОТДЫХ: берём сторону с большим преимуществом в днях отдыха.
     *
     * <p>Каждый день отдыха в НБА стоит примерно половины очка, поэтому разрыв в два и
     * более дня — это уже заметное преимущество, которое рынок учитывает не полностью.
     */
    private static Optional<Signal> rest(Context ctx) {
        int diff = ctx.homeRestDays() - ctx.awayRestDays();
        if (Math.abs(diff) < REST_EDGE) {
            return Optional.empty();
        }
        boolean home = diff > 0;
        int edge = Math.abs(diff);
        return Optional.of(new Signal("Отдых", MarketParams.MATCH_RESULT,
                home ? MarketParams.HOME : MarketParams.AWAY, BINARY_LINE, null,
                (home ? "Хозяева" : "Гости") + " отдохнули на " + edge
                        + (edge == 1 ? " день" : edge < 5 ? " дня" : " дней")));
    }

    /**
     * BACK-TO-BACK: ставим на отдохнувшего соперника команды, играющей вторую игру за два дня.
     *
     * <p>Усталость — самый измеримый фактор в НБА: на второй игре за вечер команда теряет
     * и защиту, и бросок, а линия букмекера компенсирует это не всегда полностью.
     */
    private static Optional<Signal> b2b(Context ctx) {
        if (ctx.homeOnBackToBack() && !ctx.awayOnBackToBack()) {
            return Optional.of(new Signal("Back-to-back", MarketParams.MATCH_RESULT,
                    MarketParams.AWAY, BINARY_LINE, null,
                    "Хозяева на второй игре за два дня — ставим на гостей"));
        }
        if (ctx.awayOnBackToBack() && !ctx.homeOnBackToBack()) {
            return Optional.of(new Signal("Back-to-back", MarketParams.MATCH_RESULT,
                    MarketParams.HOME, BINARY_LINE, null,
                    "Гости на второй игре за два дня — ставим на хозяев"));
        }
        return Optional.empty();
    }

    /** ГОРЯЧАЯ РУКА: три победы подряд — ставим на продолжение серии. */
    private static Optional<Signal> hot(Context ctx) {
        if (ctx.homeHot()) {
            return Optional.of(new Signal("Горячая рука", MarketParams.MATCH_RESULT,
                    MarketParams.HOME, BINARY_LINE, null,
                    STREAK + " победы хозяев подряд"));
        }
        if (ctx.awayHot()) {
            return Optional.of(new Signal("Горячая рука", MarketParams.MATCH_RESULT,
                    MarketParams.AWAY, BINARY_LINE, null,
                    STREAK + " победы гостей подряд"));
        }
        return Optional.empty();
    }

    /** ОТКОК: три поражения подряд — ставим на команду, которая серии не прекращалась. */
    private static Optional<Signal> bounce(Context ctx) {
        if (ctx.homeCold()) {
            return Optional.of(new Signal("Отскок", MarketParams.MATCH_RESULT,
                    MarketParams.HOME, BINARY_LINE, null,
                    STREAK + " поражения хозяев подряд — ждём отскок"));
        }
        if (ctx.awayCold()) {
            return Optional.of(new Signal("Отскок", MarketParams.MATCH_RESULT,
                    MarketParams.AWAY, BINARY_LINE, null,
                    STREAK + " поражения гостей подряд — ждём отскок"));
        }
        return Optional.empty();
    }

    /** ДОМ: базовая стратегия «всегда на хозяев» — нужна как точка отсчёта для сравнения. */
    private static Optional<Signal> homeEdge(Context ctx) {
        return Optional.of(new Signal("Дом", MarketParams.MATCH_RESULT,
                MarketParams.HOME, BINARY_LINE, null, "Победа хозяев по факту домашнего преимущества"));
    }

    /**
     * ТОТАЛ: по среднему суммарному счёту обеих команд в последних играх.
     *
     * <p>Порог {@value #TOTAL_LINE} выбран близким к средней линии НБА: выше него играем
     * «больше», ниже — «меньше». Так стратегия не всегда указывает в одну сторону.
     */
    private static Optional<Signal> total(Context ctx) {
        if (ctx.homeGames() < 3 || ctx.awayGames() < 3) {
            return Optional.empty();
        }
        double expected = ctx.expectedTotal();
        if (expected <= 0) {
            return Optional.empty();
        }
        boolean over = expected > TOTAL_LINE;
        // Сторона и линия здесь — предварительные: реальную линию даёт букмекер, а сторону
        // сервис пересчитывает сравнением ожидаемого тотала с ней (см. NbaStrategyService).
        return Optional.of(new Signal("Тотал", MarketParams.TOTAL,
                over ? MarketParams.OVER : MarketParams.UNDER,
                new BigDecimal(String.valueOf(TOTAL_LINE)), null,
                "Ожидаемый тотал " + String.format("%.1f", expected)
                        + " при линии " + TOTAL_LINE, expected));
    }

    /**
     * АУТСАЙДЕР ДОМА: домашняя команда в серии поражений против гостя в серии побед.
     *
     * <p>Контр-интуитивная ставка: рынок недооценивает мотивацию проигрывающей команды
     * на своей площадке против гостей, идущих по серии побед.
     */
    private static Optional<Signal> homeUnderdog(Context ctx) {
        if (!ctx.homeCold() || !ctx.awayHot()) {
            return Optional.empty();
        }
        return Optional.of(new Signal("Аутсайдер дома", MarketParams.MATCH_RESULT,
                MarketParams.HOME, BINARY_LINE, null,
                "Хозяева в серии поражений, гости в серии побед — ставим на хозяев дома"));
    }

    /**
     * Сортирует названия стратегий так, чтобы в интерфейсе они шли в заявленном порядке.
     */
    public static List<String> ordered(List<String> names) {
        List<String> out = new ArrayList<>(names);
        out.sort(Comparator.comparingInt(s -> {
            int i = STRATEGIES.indexOf(s);
            return i < 0 ? STRATEGIES.size() : i;
        }));
        return out;
    }

    /**
     * Полные дни отдыха перед матчем: 0 — игра была вчера (back-to-back), 1 — игра через день.
     *
     * <p>Между играми подряд календарных дней проходит один, поэтому из разницы дат
     * вычитается единица: без этого back-to-back читался бы как «день отдыха» и стратегия
     * никогда не срабатывала бы на настоящую вторую игру за два дня.
     */
    public static int restDays(LocalDate lastGame, LocalDate before) {
        if (lastGame == null || before == null) {
            return 0;
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(lastGame, before) - 1;
        return (int) Math.max(days, 0);
    }
}