package ru.hockey.stats.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.hockey.stats.calc.MarketLabels;
import ru.hockey.stats.calc.MarketParams;
import ru.hockey.stats.domain.CalcRun;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.MarketStat;
import ru.hockey.stats.repo.CalcRunRepository;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.MarketStatRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Алерты «просадка на исходе»: у выбранного метода на рынке текущая серия непопаданий
 * сравнялась с худшей за историю или отстала от неё на одну.
 *
 * <p>Считаются именно <b>серии непопаданий</b> ({@link MarketStat#getCurrentStreak()} и
 * {@link MarketStat#getMaxStreak()}), а не падение счёта в единицах ставки: условие
 * «текущая ≥ максимум − 1» для дробной просадки зависело бы от коэффициентов и не
 * читалось бы как «3 из 3».
 *
 * <p>Смысл порога: если сейчас не зайдёт эта ставка, серия станет на единицу длиннее
 * предыдущего рекорда. Это не «ставка плохая», а «метод в худшем за историю провале —
 * следи за следующей игрой».
 *
 * <p>Список матчей берётся из {@link PredictionService}: те же ближайшие матчи, что
 * попадают в подбор ставок, но отфильтрованные по методу алерта.
 */
@Service
public class DrawdownAlertService {

    /** Насколько текущая просадка может отставать от максимальной и всё ещё считаться сигналом. */
    public static final int NEAR_MAX_GAP = 1;

    /** Сколько ближайших дней матчей показывать в алерте. */
    private static final int HORIZON_DAYS = 7;

    /** Сколько ставок показывать на один матч: у рынка методов их много, уведомление не резиновое. */
    private static final int MAX_PICKS_PER_GAME = 5;

    private final GameRepository gameRepo;
    private final MarketStatRepository marketStatRepo;
    private final CalcRunRepository calcRunRepo;

    public DrawdownAlertService(GameRepository gameRepo,
                                MarketStatRepository marketStatRepo,
                                CalcRunRepository calcRunRepo) {
        this.gameRepo = gameRepo;
        this.marketStatRepo = marketStatRepo;
        this.calcRunRepo = calcRunRepo;
    }

    /**
     * Один рынок метода, дошедший до порога: текущая серия, рекорд и ставки на матчи,
     * где этот рынок может быть сыгран.
     */
    public record Alert(
            String method,
            String market,
            String side,
            java.math.BigDecimal line,
            String teamRef,
            String bet,
            int currentStreak,
            int maxStreak,
            String status,
            List<Match> matches) {
    }

    /** Матч, на который можно поставить этим рынком. */
    public record Match(
            Long gameId,
            String league,
            LocalDate playDate,
            String home,
            String away,
            String bet,
            String status) {
    }

    /**
     * Алерты по методу: все его рынки, у которых {@code current >= max - 1}.
     *
     * @param league код чемпионата
     * @param method источник («Метод1», «ОМетод1», «Март», …)
     */
    @Transactional(readOnly = true)
    public List<Alert> alerts(String league, String method) {
        CalcRun run = latestRun(league, method);
        if (run == null) {
            return List.of();
        }
        // Серия ведётся по всей хронологии метода и не режется сезоном, поэтому строки
        // разных сезонов одного рынка несут одинаковые current/max. Берём самый свежий
        // срез, чтобы не показать один и тот же рынок дважды.
        Map<String, MarketStat> byMarket = new LinkedHashMap<>();
        for (MarketStat s : marketStatRepo.findLatestFor(run.getLeagueCode(), method)) {
            byMarket.putIfAbsent(marketKey(s), s);
        }

        List<Alert> out = new ArrayList<>();
        for (MarketStat s : byMarket.values()) {
            int max = s.getMaxStreak();
            int current = s.getCurrentStreak();
            // Рынок без истории или с единичной серией — не провал, а обычное начало.
            if (max < 2) {
                continue;
            }
            if (current < max - NEAR_MAX_GAP) {
                continue;
            }
            out.add(toAlert(s, current == max));
        }
        out.sort(Comparator.comparingInt(Alert::currentStreak).reversed());
        return out;
    }

    private Alert toAlert(MarketStat s, boolean reachedMax) {
        String bet = MarketLabels.label(s.getMarket(), s.getSide(), s.getLine(), s.getTeamRef());
        return new Alert(s.getMethod(), s.getMarket(), s.getSide(), s.getLine(), s.getTeamRef(),
                bet, s.getCurrentStreak(), s.getMaxStreak(),
                reachedMax ? "MAX" : "NEAR_MAX",
                matchesFor(s, bet));
    }

    /**
     * Ближайшие матчи, на которых этот рынок вообще может быть сыгран: рынок тотала
     * команды привязан к команде ({@code teamRef}), остальные — к матчу целиком.
     */
    private List<Match> matchesFor(MarketStat s, String bet) {
        LocalDate from = LocalDate.now().minusDays(1);
        LocalDate to = LocalDate.now().plusDays(HORIZON_DAYS);
        List<Match> out = new ArrayList<>();
        for (Game g : gameRepo.findUpcomingBetween(s.getLeagueCode(), from, to)) {
            if (s.getTeamRef() != null && !involves(g, s.getTeamRef())) {
                continue;
            }
            out.add(new Match(g.getId(), g.getLeague().getCode(), g.getPlayDate(),
                    g.getHomeTeam().getName(), g.getAwayTeam().getName(), bet, g.getStatus()));
            if (out.size() >= MAX_PICKS_PER_GAME) {
                break;
            }
        }
        return out;
    }

    /**
     * Подходит ли матч под рынок.
     *
     * <p>У тотала команды в {@code teamRef} хранится сторона ({@code HOME}/{@code AWAY}),
     * а не имя клуба, поэтому «командный» рынок разрешён каждому матчу — какая из команд
     * будет хозяином, для алерта не важно. Рынки матча ({@code teamRef == null}) тоже
     * подходят всегда. Ветка по имени клуба оставлена на случай импорта, где {@code teamRef}
     * может содержать именно название.
     */
    private boolean involves(Game g, String teamRef) {
        if (MarketParams.HOME.equals(teamRef) || MarketParams.AWAY.equals(teamRef)) {
            return true;
        }
        return g.getHomeTeam().getName().equalsIgnoreCase(teamRef)
                || g.getAwayTeam().getName().equalsIgnoreCase(teamRef);
    }

    private CalcRun latestRun(String league, String method) {
        return calcRunRepo.findDoneByLeagueAndMethod(league, method, PageRequest.of(0, 1))
                .stream().findFirst().orElse(null);
    }

    private String marketKey(MarketStat s) {
        return s.getMarket() + "|" + s.getSide() + "|" + s.getLine()
                + "|" + (s.getTeamRef() == null ? "" : s.getTeamRef());
    }
}