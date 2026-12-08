package ru.hockey.stats.calc;

import java.time.LocalDate;

/**
 * Матч в виде, достаточном для расчётов: только даты, команды и голы.
 * Отделяет математику от JPA-сущностей, чтобы расчёт можно было тестировать на любом массиве данных.
 *
 * {@code homeGoals}/{@code awayGoals} — итоговый счёт (включая овертайм/буллиты).
 * {@code homeGoalsReg}/{@code awayGoalsReg} — счёт после основных 3 периодов.
 * В хоккее рынок «ничья» (MATCH_RESULT) имеет смысл только по основным 3 периодам,
 * поэтому {@code homeGoalsReg}/{@code awayGoalsReg} используются для расчёта исхода.
 */
public record SimpleGame(LocalDate date,
                         long gameId,
                         long homeId,
                         long awayId,
                         String homeName,
                         String awayName,
                         int homeGoals,
                         int awayGoals,
                         int homeGoalsReg,
                         int awayGoalsReg,
                         String season) {

    /** Матч без разбивки по периодам: основное время совпадает с итоговым счётом. */
    public SimpleGame(LocalDate date, long gameId, long homeId, long awayId,
                      String homeName, String awayName, int homeGoals, int awayGoals) {
        this(date, gameId, homeId, awayId, homeName, awayName, homeGoals, awayGoals,
                homeGoals, awayGoals, "");
    }

    public int scoredByHome() {
        return homeGoals;
    }

    public int scoredByAway() {
        return awayGoals;
    }

    public int total() {
        return homeGoals + awayGoals;
    }

    /**
     * Был ли матч решён в овертайме/буллитах: по основным трём периодам ничья,
     * а итоговый счёт разный. Именно такие матчи «прячут» ничью от рынка исхода.
     */
    public boolean decidedInOvertime() {
        return homeGoalsReg == awayGoalsReg && homeGoals != awayGoals;
    }

    /** Команда играла в этом матче дома? */
    public boolean isHome(long teamId) {
        return homeId == teamId;
    }

    public boolean involves(long teamId) {
        return homeId == teamId || awayId == teamId;
    }
}
