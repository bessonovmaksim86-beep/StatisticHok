package com.example.demo1;

/**
 * Результат прогона одной стратегии в одном режиме за один сезон.
 * Используется и для текстового отчёта, и для таблицы сравнения.
 */
public record StratResult(String strategia, String rezhim, String sezon,
                          int stavok, int vyigryshey, int progryshey,
                          double oborot, double pribyl, double roi,
                          double maxStavka, int maxShag, double prosadka) {

    /** Процент выигрышей. */
    public double procentVyigryshey() {
        return stavok > 0 ? vyigryshey * 100.0 / stavok : 0;
    }

    /** Средняя прибыль на одну ставку (доходность на ставку). */
    public double dohodnostNaStavku() {
        return stavok > 0 ? pribyl / stavok : 0;
    }

    /** Необходимый банк: двойная максимальная ставка (запас на один шаг). */
    public double nuzhnyBank() {
        return maxStavka * 2;
    }

    /** Фактор восстановления: прибыль / максимальная просадка. Чем больше, тем устойчивее. */
    public double recoveryFactor() {
        return prosadka < 0 ? pribyl / Math.abs(prosadka) : (pribyl > 0 ? 99 : 0);
    }
}
