package ru.hockey.stats.calc;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Синтетические коэффициенты для расчёта, когда реальных котировок в БД нет.
 *
 * В исходном StaticsBase.raschStat() коэффициенты были захардкожены как «уровни ценности»
 * сигнала, а не как реальные котировки букмекера:
 *   roi_for_tb_1 = 1.14, roi_for_tb_2 = 1.40, roi_for_tb_3 = 2.05, roi_for_tb_4 = 4.00
 *   roi_for_tm_1 = 4.00, roi_for_tm_2 = 2.05, roi_for_tm_3 = 1.40, roi_for_tm_4 = 1.14
 * То есть ставка на «больше 1.5» считалась с коэффициентом 1.14, а на «больше 4.5» — с 4.00.
 * Это метрика качества сигнала, а не ожидаемая доходность на реальных котировках.
 *
 * Значения сохранены, чтобы новые прогоны можно было сопоставить со старыми. Как только
 * в odds_line появятся настоящие коэффициенты (ручной импорт или the-odds-api), они
 * будут использованы вместо этих.
 */
public final class SyntheticOdds {

    private static final Map<String, BigDecimal> OVER_BY_LINE = Map.of(
            "1.50", new BigDecimal("1.140"),
            "2.50", new BigDecimal("1.400"),
            "3.50", new BigDecimal("2.050"),
            "4.50", new BigDecimal("4.000"),
            "5.50", new BigDecimal("1.850"),
            "6.50", new BigDecimal("2.600"));

    private static final Map<String, BigDecimal> UNDER_BY_LINE = Map.of(
            "1.50", new BigDecimal("4.000"),
            "2.50", new BigDecimal("2.050"),
            "3.50", new BigDecimal("1.400"),
            "4.50", new BigDecimal("1.140"),
            "5.50", new BigDecimal("1.850"),
            "6.50", new BigDecimal("1.450"));

    /**
     * Синтетические коэффициенты фор. Хоккейные форы платят примерно так: фavourite -1.5
     * около 2.0, аутсайдер +1.5 около 1.7. Знак линии — со стороны хозяев.
     */
    private static final Map<String, BigDecimal> HANDICAP_BY_LINE = Map.of(
            "-1.50", new BigDecimal("2.050"),
            "-0.50", new BigDecimal("1.650"),
            "0.50", new BigDecimal("2.300"),
            "1.50", new BigDecimal("1.750"));

    /** «Обе забьют»: да чуть дороже нет, как у большинства контор в хоккее. */
    private static final BigDecimal BOTH_YES = new BigDecimal("1.800");
    private static final BigDecimal BOTH_NO = new BigDecimal("1.950");

    /** Исходы матча: П1 и П2 симметричны, ничья в хоккее редка — коэффициент выше. */
    private static final BigDecimal HOME_WIN = new BigDecimal("1.900");
    private static final BigDecimal DRAW = new BigDecimal("4.200");
    private static final BigDecimal AWAY_WIN = new BigDecimal("2.050");

    /**
     * Двойной шанс (страховка исхода): «1X» и «2X» стоят заметно дешевле чистого исхода —
     * в хоккее это примерно 1.35–1.45.
     */
    private static final BigDecimal DOUBLE_CHANCE_HOME = new BigDecimal("1.400");
    private static final BigDecimal DOUBLE_CHANCE_AWAY = new BigDecimal("1.450");

    private SyntheticOdds() {
    }

    public static BigDecimal forLine(BigDecimal line, boolean over) {
        String key = line.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        BigDecimal value = over ? OVER_BY_LINE.get(key) : UNDER_BY_LINE.get(key);
        return value == null ? new BigDecimal("1.900") : value;
    }

    public static BigDecimal forHandicap(BigDecimal line) {
        String key = line.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        BigDecimal value = HANDICAP_BY_LINE.get(key);
        return value == null ? new BigDecimal("1.900") : value;
    }

    public static BigDecimal forBothScore(boolean yes) {
        return yes ? BOTH_YES : BOTH_NO;
    }

    public static BigDecimal forMatchResult(String outcome) {
        return switch (outcome) {
            case MarketParams.HOME_WIN -> HOME_WIN;
            case MarketParams.DRAW -> DRAW;
            case MarketParams.AWAY_WIN -> AWAY_WIN;
            default -> new BigDecimal("1.900");
        };
    }

    /** Двойной шанс: сторона — команда, которая не должна проиграть. */
    public static BigDecimal forDoubleChance(String side) {
        return MarketParams.AWAY.equals(side) ? DOUBLE_CHANCE_AWAY : DOUBLE_CHANCE_HOME;
    }
}
