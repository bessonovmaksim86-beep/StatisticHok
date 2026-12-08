package ru.hockey.stats.service;

import java.util.List;

/**
 * Разобранный из текста матч. Периоды опциональны: если их нет, считается только общий счёт.
 */
public record ParsedMatch(String date,
                          String home,
                          String away,
                          Integer homeScore,
                          Integer awayScore,
                          List<int[]> periods,
                          List<String> warnings) {

    public boolean hasPeriods() {
        return periods != null && !periods.isEmpty();
    }

    public int totalHome() {
        if (homeScore != null) {
            return homeScore;
        }
        return hasPeriods() ? periods.stream().mapToInt(p -> p[0]).sum() : 0;
    }

    public int totalAway() {
        if (awayScore != null) {
            return awayScore;
        }
        return hasPeriods() ? periods.stream().mapToInt(p -> p[1]).sum() : 0;
    }
}
