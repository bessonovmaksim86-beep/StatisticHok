package ru.hockey.stats.calc;

import org.springframework.stereotype.Service;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.OddsLineRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Статистика стратегий НБА по истории матчей лиги.
 *
 * <p>Котировки берутся из {@code odds_line} — те же реальные линии BetCity и Marathon,
 * что и в хоккее (архив line4bet, вид спорта «basketball»). Поэтому ROI здесь честный:
 * ставка разыгрывается по той цене, которая реально была на сайте до старта матча.
 * Матч без котировки в анализ не попадает — ставка по выдуманному коэффициенту исказила бы
 * картину. Поле {@code realOddsBets} показывает, какая доля ставок разыграна по живой линии.
 *
 * <p>Контекст сигнала (дни отдыха, серии, средний тотал) собирается одним проходом по
 * хронологии матчей: для каждой команды помнится дата последней игры и окно последних
 * тоталов с исходами. Так ни один матч не видит результат последующих.
 */
@Service
public class NbaStrategyService {

    /** Минимум матчей в сезоне, чтобы статистика была осмысленной. */
    private static final int MIN_SEASON_GAMES = 20;

    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;

    public NbaStrategyService(GameRepository gameRepo, OddsLineRepository oddsRepo) {
        this.gameRepo = gameRepo;
        this.oddsRepo = oddsRepo;
    }

    /**
     * Итог одной стратегии за сезон.
     *
     * @param realOddsBets сколько ставок разыграно по реальной линии (остальные выпали из анализа)
     * @param avgCoef      средний коэффициент сыгранных ставок
     */
    public record StrategyStat(String strategy, String season, int bets, int wins, int losses,
                               double hitRate, double turnover, double profit, double roi,
                               int realOddsBets, double avgCoef, double drawdown, double neededBank) {
    }

    /** Сигнал стратегии на конкретный матч. */
    public record MatchSignal(String strategy, String side, String market, BigDecimal line,
                              String reason, String team) {
    }

    /** Сигналы на один будущий матч. */
    public record GameSignals(long gameId, LocalDate date, String home, String away,
                              List<MatchSignal> signals) {
    }

    /** Матч истории в компактном виде. */
    public record MatchRow(LocalDate date, long gameId, long homeId, long awayId,
                           String homeName, String awayName,
                           int homeScore, int awayScore, String season,
                           List<OddsLine> odds) {

        public int total() {
            return homeScore + awayScore;
        }

        public int diff() {
            return homeScore - awayScore;
        }

        public boolean homeWon() {
            return homeScore > awayScore;
        }
    }

    // ===================== расчёт =====================

    /**
     * Прогон всех стратегий по истории лиги с разрезом по сезонам.
     *
     * @param seasons сколько последних сезонов взять (0 — все)
     */
    public List<StrategyStat> simulate(String league, int seasons) {
        List<MatchRow> games = history(league);
        if (games.size() < MIN_SEASON_GAMES) {
            return List.of();
        }
        Set<String> wanted = recentSeasons(games, seasons);

        Map<String, Map<String, Acc>> bySeason = new TreeMap<>(Comparator.reverseOrder());
        History st = new History();
        String prevSeason = null;
        for (MatchRow m : games) {
            boolean inSeason = wanted.isEmpty() || wanted.contains(m.season());

            // На границе сезонов состояние обнуляется: серии и дни отдыха прошлого сезона
            // не должны протекать в первый матч нового (летная пауза — не «отдых на 150 дней»).
            if (!m.season().equals(prevSeason)) {
                st.reset();
                prevSeason = m.season();
            }

            // Контекст считается до обновления истории: сигнал опирается только на прошлое.
            if (inSeason) {
                NbaStrategies.Context ctx = st.context(m);
                for (String strategy : NbaStrategies.STRATEGIES) {
                    Optional<NbaStrategies.Signal> sig = NbaStrategies.signal(strategy, ctx);
                    if (sig.isEmpty()) {
                        continue;
                    }
                    NbaStrategies.Signal s = sig.get();
                    Quote q = quote(m, s);
                    // Без живой котировки ставку считать нельзя: она выпадает из анализа.
                    if (q == null) {
                        continue;
                    }
                    Outcome outcome = settle(s.market(), q.side(), q.line(), s.teamRef(), m);
                    if (outcome == Outcome.PUSH) {
                        continue;
                    }
                    bySeason.computeIfAbsent(m.season(), k -> new LinkedHashMap<>())
                            .computeIfAbsent(strategy, k -> new Acc())
                            .add(outcome == Outcome.WIN, q.coef().doubleValue());
                }
            }
            st.observe(m);
        }

        List<StrategyStat> out = new ArrayList<>();
        bySeason.forEach((season, map) -> map.forEach((strategy, acc) -> {
            if (acc.bets > 0) {
                out.add(acc.toStat(strategy, season));
            }
        }));
        return out;
    }

    /** Итог по всем выбранным сезонам сразу: одна строка на стратегию. */
    public List<StrategyStat> simulateMerged(String league, int seasons) {
        Map<String, Acc> merged = new LinkedHashMap<>();
        for (StrategyStat s : simulate(league, seasons)) {
            merged.computeIfAbsent(s.strategy(), k -> new Acc()).merge(s);
        }
        List<StrategyStat> out = new ArrayList<>();
        merged.forEach((strategy, acc) -> out.add(acc.toStat(strategy, "итого")));
        return out;
    }

    /** Строки для таблицы, отсортированные по ROI. */
    public List<StrategyStat> ranked(String league, int seasons) {
        List<StrategyStat> all = new ArrayList<>(simulateMerged(league, seasons));
        all.sort(Comparator.comparingDouble(StrategyStat::roi).reversed());
        return all;
    }

    /** Сезоны, по которым у лиги есть сыгранные матчи. */
    public List<String> seasons(String league) {
        return history(league).stream().map(MatchRow::season)
                .filter(s -> s != null && !s.isEmpty())
                .distinct().sorted(Comparator.reverseOrder()).toList();
    }

    // ===================== сигналы на будущие матчи =====================

    /**
     * Сигналы стратегий на ближайшие матчи: состояние команд досчитывается по играм,
     * завершившимся строго до начала выборки, поэтому сигнал не подглядывает в будущее.
     */
    public List<GameSignals> upcomingSignals(String league, LocalDate from, LocalDate to, int limit) {
        List<MatchRow> past = history(league);
        if (past.size() < MIN_SEASON_GAMES) {
            return List.of();
        }
        List<Game> upcoming = gameRepo.findUpcoming(league, from);
        List<GameSignals> out = new ArrayList<>();

        History st = new History();
        String prevSeason = null;
        for (MatchRow m : past) {
            if (from != null && !m.date().isBefore(from)) {
                break;
            }
            if (!m.season().equals(prevSeason)) {
                st.reset();
                prevSeason = m.season();
            }
            st.observe(m);
        }

        for (Game g : upcoming) {
            if (to != null && g.getPlayDate().isAfter(to)) {
                continue;
            }
            // Матч нового сезона не наследует серию и форму прошлого: состояние обнуляется.
            if (!g.getSeason().equals(prevSeason)) {
                st.reset();
                prevSeason = g.getSeason();
            }
            MatchRow probe = new MatchRow(g.getPlayDate(), g.getId(),
                    g.getHomeTeam().getId(), g.getAwayTeam().getId(),
                    g.getHomeTeam().getName(), g.getAwayTeam().getName(), 0, 0,
                    g.getSeason(), List.of());
            NbaStrategies.Context ctx = st.context(probe);
            List<MatchSignal> signals = new ArrayList<>();
            for (String strategy : NbaStrategies.STRATEGIES) {
                NbaStrategies.signal(strategy, ctx).ifPresent(s -> signals.add(new MatchSignal(
                        s.strategy(), s.side(), s.market(), s.line(), s.reason(),
                        signalTeam(g, s))));
            }
            if (!signals.isEmpty()) {
                out.add(new GameSignals(g.getId(), g.getPlayDate(),
                        g.getHomeTeam().getName(), g.getAwayTeam().getName(), signals));
            }
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    /**
     * Команда, о которой сигнал: у индивидуального тотала это команда {@code teamRef},
     * у остальных — сторона ставки (хозяева или гости).
     */
    private static String signalTeam(Game g, NbaStrategies.Signal s) {
        if (MarketParams.HOME.equals(s.teamRef())) {
            return g.getHomeTeam().getName();
        }
        if (MarketParams.AWAY.equals(s.teamRef())) {
            return g.getAwayTeam().getName();
        }
        return MarketParams.HOME.equals(s.side())
                ? g.getHomeTeam().getName() : g.getAwayTeam().getName();
    }

    // ===================== состояние истории =====================

    /**
     * Накопленное состояние по матчам, сыгранным до текущего: дата последней игры каждой
     * команды и окно последних матчей с тоталами, исходами и личными очками.
     *
     * <p>Окно нужно и для среднего тотала, и для серии исходов, и для среднего личного
     * очка («Командный тотал»), поэтому хранит все значения одним списком — отдельная
     * история исходов не требуется.
     *
     * <p>Состояние сбрасывается на границе сезонов ({@link #reset()}): иначе серии и
     * «дни отдыха» прошлого сезона протекали бы в первый матч нового, и «Отдых» срабатывал
     * бы на летней паузе в 150 дней, а «Выездная серия» — на гостевых играх прежнего сезона.
     */
    private static final class History {
        private final Map<Long, LocalDate> lastGame = new HashMap<>();
        private final Map<Long, Deque<Played>> window = new HashMap<>();

        /**
         * Последняя очная встреча пары: ключ — ids команд по возрастанию, значение — id
         * победителя. Нужен стратегии «Реванш», который ставит на проигравшую сторону.
         */
        private final Map<String, Long> lastMeeting = new HashMap<>();

        /**
         * Одна игра команды в окне: суммарный тотал матча, исход, дата, личные очки,
         * разница очков (личное минус соперник) и признак гостевой игры.
         */
        private record Played(int total, String result, LocalDate date,
                              int points, int margin, boolean away) {
        }

        void reset() {
            lastGame.clear();
            window.clear();
            lastMeeting.clear();
        }

        void observe(MatchRow m) {
            lastGame.put(m.homeId(), m.date());
            lastGame.put(m.awayId(), m.date());
            push(m.homeId(), m.total(), m.homeWon() ? "W" : "L", m.date(),
                    m.homeScore(), m.diff(), false);
            push(m.awayId(), m.total(), m.homeWon() ? "L" : "W", m.date(),
                    m.awayScore(), -m.diff(), true);
            lastMeeting.put(pairKey(m.homeId(), m.awayId()), m.homeWon() ? m.homeId() : m.awayId());
        }

        private static String pairKey(long a, long b) {
            return Math.min(a, b) + "-" + Math.max(a, b);
        }

        private void push(long teamId, int total, String result, LocalDate date,
                          int points, int margin, boolean away) {
            Deque<Played> q = window.computeIfAbsent(teamId, k -> new ArrayDeque<>());
            q.addLast(new Played(total, result, date, points, margin, away));
            while (q.size() > NbaStrategies.TOTAL_WINDOW) {
                q.removeFirst();
            }
        }

        /** Контекст матча по состоянию «строго до его даты». */
        NbaStrategies.Context context(MatchRow m) {
            Deque<Played> hw = window.get(m.homeId());
            Deque<Played> aw = window.get(m.awayId());
            Long winner = lastMeeting.get(pairKey(m.homeId(), m.awayId()));
            Boolean homeSpot = blowout(hw, m.date());
            Boolean awaySpot = blowout(aw, m.date());
            return new NbaStrategies.Context(
                    true,
                    NbaStrategies.restDays(lastGame.get(m.homeId()), m.date()),
                    NbaStrategies.restDays(lastGame.get(m.awayId()), m.date()),
                    results(hw), results(aw),
                    average(hw), average(aw),
                    hw == null ? 0 : hw.size(), aw == null ? 0 : aw.size(),
                    gamesInLastDays(hw, m.date(), 4), gamesInLastDays(aw, m.date(), 4),
                    // Реванш: команда проиграла последнюю встречу пары. Если победитель
                    // неизвестен (первая игра в базе), реванша нет у обеих сторон.
                    winner != null && winner != m.homeId(),
                    winner != null && winner != m.awayId(),
                    tripGames(hw), tripGames(aw),
                    // Летдаун — разгромная победа, «Ответ» — разгромное поражение.
                    homeSpot != null && homeSpot, awaySpot != null && awaySpot,
                    homeSpot != null && !homeSpot, awaySpot != null && !awaySpot,
                    averagePoints(hw), averagePoints(aw),
                    teamTotalLine(m, MarketParams.HOME), teamTotalLine(m, MarketParams.AWAY));
        }

        /**
         * Разгром последней игры команды: true — победа с разницей не менее BLOWOUT
         * («Летдаун»), false — поражение с разницей не менее BLOWOUT («Ответ после
         * разгрома»), null — недавнего разгрома нет или он был слишком давно.
         */
        private static Boolean blowout(Deque<Played> q, LocalDate before) {
            if (q == null || q.isEmpty()) {
                return null;
            }
            Played last = q.peekLast();
            if (last == null
                    || ChronoUnit.DAYS.between(last.date(), before) > NbaStrategies.SPOT_WINDOW_DAYS) {
                return null;
            }
            if (last.margin() >= NbaStrategies.BLOWOUT) {
                return Boolean.TRUE;
            }
            if (last.margin() <= -NbaStrategies.BLOWOUT) {
                return Boolean.FALSE;
            }
            return null;
        }

        /** подряд гостевых игр в хвосте окна: длина текущей выездной серии до текущего матча. */
        private static int tripGames(Deque<Played> q) {
            if (q == null) {
                return 0;
            }
            int n = 0;
            var it = q.descendingIterator();
            while (it.hasNext() && it.next().away()) {
                n++;
            }
            return n;
        }

        /** Линия индивидуального тотала команды у букмекера: первая найденная котировка. */
        private static Double teamTotalLine(MatchRow m, String teamRef) {
            for (OddsLine o : m.odds()) {
                if (MarketParams.TEAM_TOTAL.equals(o.getMarket())
                        && teamRef.equals(o.getTeamRef()) && o.getLine() != null) {
                    return o.getLine().doubleValue();
                }
            }
            return null;
        }

        /** Сколько игр команды прошло за {@code days} дней до {@code before} (не включая его). */
        private static int gamesInLastDays(Deque<Played> q, LocalDate before, int days) {
            if (q == null) {
                return 0;
            }
            LocalDate from = before.minusDays(days);
            int n = 0;
            for (Played p : q) {
                if (!p.date().isBefore(from) && p.date().isBefore(before)) {
                    n++;
                }
            }
            return n;
        }

        private static List<String> results(Deque<Played> q) {
            if (q == null) {
                return List.of();
            }
            List<String> out = new ArrayList<>(q.size());
            q.forEach(p -> out.add(p.result()));
            return out;
        }

        private static double average(Deque<Played> q) {
            if (q == null || q.isEmpty()) {
                return 0;
            }
            int sum = 0;
            for (Played p : q) {
                sum += p.total();
            }
            return (double) sum / q.size();
        }

        /** Среднее личное очко команды в окне — для стратегии «Командный тотал». */
        private static double averagePoints(Deque<Played> q) {
            if (q == null || q.isEmpty()) {
                return 0;
            }
            int sum = 0;
            for (Played p : q) {
                sum += p.points();
            }
            return (double) sum / q.size();
        }
    }

    // ===================== расчёт исхода =====================

    private enum Outcome { WIN, LOSE, PUSH }

    /**
     * Найденная ставка: коэффициент, фактическая линия рынка и сторона.
     *
     * <p>Линия и сторона приходят от букмекера, а не из сигнала: стратегия «Тотал» знает
     * только ожидаемый тотал по форме команд, а ставить надо по той линии, которую
     * действительно выставил буки, — и сторону выбирать уже относительно неё.
     */
    private record Quote(BigDecimal coef, BigDecimal line, String side) {
    }

    /** Разбирает ставку по фактическому результату матча. */
    private Outcome settle(String market, String side, BigDecimal line, String teamRef, MatchRow m) {
        return switch (market) {
            case MarketParams.MATCH_RESULT -> {
                // В НБА ничьих не бывает, поэтому исход бинарный.
                boolean home = MarketParams.HOME.equals(side);
                yield home == m.homeWon() ? Outcome.WIN : Outcome.LOSE;
            }
            case MarketParams.TOTAL -> {
                double t = line.doubleValue();
                boolean over = m.total() > t;
                boolean under = m.total() < t;
                if (!over && !under) {
                    yield Outcome.PUSH;
                }
                boolean wantOver = MarketParams.OVER.equals(side);
                yield wantOver == over ? Outcome.WIN : Outcome.LOSE;
            }
            case MarketParams.TEAM_TOTAL -> {
                // Индивидуальный тотал: личные очки той команды, к которой относится линия.
                int points = MarketParams.HOME.equals(teamRef) ? m.homeScore() : m.awayScore();
                double t = line.doubleValue();
                boolean over = points > t;
                boolean under = points < t;
                if (!over && !under) {
                    yield Outcome.PUSH;
                }
                boolean wantOver = MarketParams.OVER.equals(side);
                yield wantOver == over ? Outcome.WIN : Outcome.LOSE;
            }
            case MarketParams.HANDICAP -> {
                double adjusted = m.diff() + line.doubleValue();
                if (adjusted == 0) {
                    yield Outcome.PUSH;
                }
                boolean home = MarketParams.HOME.equals(side);
                yield (adjusted > 0) == home ? Outcome.WIN : Outcome.LOSE;
            }
            default -> Outcome.PUSH;
        };
    }

    /**
     * Реальная котировка на рынок сигнала. Из нескольких контор берётся наименьшая —
     * более осторожная оценка, ровно как в хоккее.
     *
     * @return null, если на эту ставку линии не было: матч не участвует в анализе
     */
    private Quote quote(MatchRow m, NbaStrategies.Signal s) {
        return switch (s.market()) {
            case MarketParams.MATCH_RESULT -> matchResultQuote(m, s.side());
            case MarketParams.TOTAL -> totalQuote(m, s);
            case MarketParams.TEAM_TOTAL -> teamTotalQuote(m, s);
            case MarketParams.HANDICAP -> handicapQuote(m, s);
            default -> null;
        };
    }

    /**
     * Исход матча. Архив подписывает сторону исхода как {@code HOME_WIN}/{@code AWAY_WIN}
     * (так же, как в хоккее), а стратегии оперируют {@code HOME}/{@code AWAY}, поэтому
     * стороны приводятся к виду базы; линия у исхода служебная и не сверяется.
     */
    private Quote matchResultQuote(MatchRow m, String side) {
        String stored = MarketParams.HOME.equals(side) ? MarketParams.HOME_WIN : MarketParams.AWAY_WIN;
        BigDecimal best = null;
        for (OddsLine o : m.odds()) {
            if (!MarketParams.MATCH_RESULT.equals(o.getMarket()) || !stored.equals(o.getSide())) {
                continue;
            }
            BigDecimal c = coefOf(o);
            if (c == null) {
                continue;
            }
            if (best == null || c.compareTo(best) < 0) {
                best = c;
            }
        }
        return best == null ? null : new Quote(best, NbaStrategies.BINARY_LINE, side);
    }

    /**
     * Тотал по линии букмекера. Из всех выставленных линий та, что ближе к ожидаемому
     * тоталу матча, а сторона — «больше», если ожидаемый тотал выше линии, иначе «меньше».
     */
    private Quote totalQuote(MatchRow m, NbaStrategies.Signal s) {
        Double expected = s.expectedTotal();
        if (expected == null || expected <= 0) {
            return null;
        }
        BigDecimal bestLine = null;
        BigDecimal bestCoef = null;
        boolean bestOver = false;
        for (OddsLine o : m.odds()) {
            if (!MarketParams.TOTAL.equals(o.getMarket()) || o.getLine() == null) {
                continue;
            }
            BigDecimal c = coefOf(o);
            if (c == null) {
                continue;
            }
            boolean over = MarketParams.OVER.equals(o.getSide());
            if ((expected > o.getLine().doubleValue()) != over) {
                continue;
            }
            if (bestLine == null
                    || Math.abs(o.getLine().doubleValue() - expected)
                    < Math.abs(bestLine.doubleValue() - expected)) {
                bestLine = o.getLine();
                bestCoef = c;
                bestOver = over;
            }
        }
        if (bestCoef == null) {
            return null;
        }
        return new Quote(bestCoef, bestLine, bestOver ? MarketParams.OVER : MarketParams.UNDER);
    }

    /**
     * Индивидуальный тотал команды по линии букмекера. Как и у матчевый тотал: из всех
     * линий этой команды берётся та, что ближе к ожидаемому личному очку, а сторона —
     * «больше», если ожидаемое очко выше линии, иначе «меньше».
     */
    private Quote teamTotalQuote(MatchRow m, NbaStrategies.Signal s) {
        Double expected = s.expectedTotal();
        if (expected == null || expected <= 0 || s.teamRef() == null) {
            return null;
        }
        BigDecimal bestLine = null;
        BigDecimal bestCoef = null;
        boolean bestOver = false;
        for (OddsLine o : m.odds()) {
            if (!MarketParams.TEAM_TOTAL.equals(o.getMarket()) || o.getLine() == null
                    || !s.teamRef().equals(o.getTeamRef())) {
                continue;
            }
            BigDecimal c = coefOf(o);
            if (c == null) {
                continue;
            }
            boolean over = MarketParams.OVER.equals(o.getSide());
            if ((expected > o.getLine().doubleValue()) != over) {
                continue;
            }
            if (bestLine == null
                    || Math.abs(o.getLine().doubleValue() - expected)
                    < Math.abs(bestLine.doubleValue() - expected)) {
                bestLine = o.getLine();
                bestCoef = c;
                bestOver = over;
            }
        }
        if (bestCoef == null) {
            return null;
        }
        return new Quote(bestCoef, bestLine, bestOver ? MarketParams.OVER : MarketParams.UNDER);
    }

    /** Фора: линия сверяется точно, как и в хоккее. */
    private Quote handicapQuote(MatchRow m, NbaStrategies.Signal s) {
        BigDecimal best = null;
        for (OddsLine o : m.odds()) {
            if (!MarketParams.HANDICAP.equals(o.getMarket()) || o.getLine() == null) {
                continue;
            }
            if (!o.getSide().equals(s.side()) || o.getLine().compareTo(s.line()) != 0) {
                continue;
            }
            BigDecimal c = coefOf(o);
            if (c == null) {
                continue;
            }
            if (best == null || c.compareTo(best) < 0) {
                best = c;
            }
        }
        return best == null ? null : new Quote(best, s.line(), s.side());
    }

    private static BigDecimal coefOf(OddsLine o) {
        BigDecimal c = o.getCoef();
        return c == null || c.doubleValue() <= 1 ? null : c;
    }

    // ===================== данные =====================

    private final Map<String, List<MatchRow>> cache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Long> cachedAt = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long CACHE_TTL_MS = 10 * 60 * 1000L;

    /** История лиги: сыгранные матчи с котировками, от старых к новым. */
    public List<MatchRow> history(String league) {
        Long at = cachedAt.get(league);
        List<MatchRow> cached = cache.get(league);
        if (cached != null && at != null && System.currentTimeMillis() - at < CACHE_TTL_MS) {
            return cached;
        }
        List<Game> games = gameRepo.findFinalByLeague(league);
        List<Long> ids = games.stream().map(Game::getId).toList();
        Map<Long, List<OddsLine>> odds = ids.isEmpty() ? Map.of()
                : oddsRepo.findByGameIdIn(ids).stream()
                .collect(Collectors.groupingBy(o -> o.getGame().getId()));

        List<MatchRow> rows = new ArrayList<>(games.size());
        for (Game g : games) {
            rows.add(new MatchRow(g.getPlayDate(), g.getId(),
                    g.getHomeTeam().getId(), g.getAwayTeam().getId(),
                    g.getHomeTeam().getName(), g.getAwayTeam().getName(),
                    g.totalHome(), g.totalAway(), g.getSeason(),
                    odds.getOrDefault(g.getId(), List.of())));
        }
        rows.sort(Comparator.comparing(MatchRow::date).thenComparingLong(MatchRow::gameId));
        cache.put(league, rows);
        cachedAt.put(league, System.currentTimeMillis());
        return rows;
    }

    /** Сброс кэша после загрузки новых матчей или котировок. */
    public void invalidate() {
        cache.clear();
        cachedAt.clear();
    }

    private Set<String> recentSeasons(List<MatchRow> games, int seasons) {
        if (seasons <= 0) {
            return Set.of();
        }
        List<String> all = games.stream().map(MatchRow::season)
                .filter(s -> s != null && !s.isEmpty())
                .distinct().sorted(Comparator.reverseOrder()).toList();
        return new HashSet<>(all.size() > seasons ? all.subList(0, seasons) : all);
    }

    /** Накопитель ставок одной стратегии. */
    private static final class Acc {
        int bets, wins, losses;
        double turnover, profit, coefSum, peak, drawdown;

        void add(boolean win, double coef) {
            bets++;
            turnover += 1;
            coefSum += coef;
            if (win) {
                wins++;
                profit += coef - 1;
            } else {
                losses++;
                profit -= 1;
            }
            peak = Math.max(peak, profit);
            drawdown = Math.min(drawdown, profit - peak);
        }

        void merge(StrategyStat s) {
            double before = profit;
            bets += s.bets();
            wins += s.wins();
            losses += s.losses();
            turnover += s.turnover();
            profit = before + s.profit();
            coefSum += s.avgCoef() * s.bets();
            peak = Math.max(peak, before + Math.max(0, s.profit()));
            drawdown = Math.min(drawdown, before + s.drawdown());
        }

        StrategyStat toStat(String strategy, String season) {
            double roi = turnover == 0 ? 0 : profit / turnover;
            return new StrategyStat(strategy, season, bets, wins, losses,
                    round(bets == 0 ? 0 : wins * 100.0 / bets, 1),
                    round(turnover, 2), round(profit, 2), round(roi * 100, 2),
                    bets,
                    round(bets == 0 ? 0 : coefSum / bets, 3),
                    round(drawdown, 2),
                    round(Math.max(0, -drawdown) + 1, 2));
        }

        private static double round(double v, int digits) {
            double f = Math.pow(10, digits);
            return Math.round(v * f) / f;
        }
    }
}