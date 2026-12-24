package ru.hockey.stats.calc;

import java.math.BigDecimal;

/** Человекочитаемая расшифровка ставки. Используется и в прогнозах, и в подборе ставок. */
public final class MarketLabels {

    private MarketLabels() {
    }

    public static String line(BigDecimal line) {
        return line == null ? "" : line.stripTrailingZeros().toPlainString().replace('.', ',');
    }

    public static String label(String market, String side, BigDecimal line, String teamRef) {
        return switch (market) {
            case MarketParams.TEAM_TOTAL -> "тотал "
                    + (MarketParams.AWAY.equals(teamRef) ? "гостей" : "хозяев") + " "
                    + (MarketParams.OVER.equals(side) ? "больше" : "меньше") + " (" + line(line) + ")";
            case MarketParams.TOTAL -> "тотал матча "
                    + (MarketParams.OVER.equals(side) ? "больше" : "меньше") + " (" + line(line) + ")";
            case MarketParams.HANDICAP -> "фора "
                    + (MarketParams.AWAY.equals(side) ? "гостей" : "хозяев") + " (" + line(line) + ")";
            case MarketParams.BOTH_SCORE -> "обе забьют "
                    + (MarketParams.OVER.equals(side) ? "да" : "нет");
            case MarketParams.MATCH_RESULT -> switch (side) {
                // Исход играется по основным трём периодам — в хоккее после ОТ ничьих нет.
                case MarketParams.HOME_WIN -> "победа хозяев (П1, осн. время)";
                case MarketParams.DRAW -> "ничья (Х, осн. время)";
                case MarketParams.AWAY_WIN -> "победа гостей (П2, осн. время)";
                default -> "исход " + side;
            };
            case MarketParams.DOUBLE_CHANCE -> MarketParams.AWAY.equals(side)
                    ? "гости не проиграют (2X, осн. время)"
                    : "хозяева не проиграют (1X, осн. время)";
            default -> market + " " + side + " (" + line(line) + ")";
        };
    }

    /** Короткая сторона для колонок таблицы. */
    public static String side(String market, String side) {
        if (MarketParams.MATCH_RESULT.equals(market)) {
            return switch (side) {
                case MarketParams.HOME_WIN -> "П1";
                case MarketParams.DRAW -> "Х";
                case MarketParams.AWAY_WIN -> "П2";
                default -> side;
            };
        }
        if (MarketParams.HANDICAP.equals(market)) {
            return MarketParams.AWAY.equals(side) ? "гости" : "хозяева";
        }
        if (MarketParams.BOTH_SCORE.equals(market)) {
            return MarketParams.OVER.equals(side) ? "да" : "нет";
        }
        if (MarketParams.DOUBLE_CHANCE.equals(market)) {
            return MarketParams.AWAY.equals(side) ? "2X" : "1X";
        }
        return MarketParams.OVER.equals(side) ? "больше" : "меньше";
    }
}
