package ru.hockey.stats.calc;

import java.util.ArrayList;
import java.util.List;

/**
 * Все источники прогноза счёта, по которым коётся статистика.
 *
 * <p>На каждый из семи методов приходится три варианта — 28 источников:
 * <ul>
 *   <li>{@code Метод1} — базовая ставка, как её выводит метод;</li>
 *   <li>{@code Метод1_1}, {@code Метод1_2} — <b>страховка</b>, и она существует
 *       <b>только для общего тотала матча</b>: метод выдал счёт 2:3 (пять шайб), значит
 *       «Метод1_1» — это шесть шайб, а «Метод1_2» — семь. На остальные рынки страховку
 *       не считают: индивидуальный тотал, фора и исход диктуются самим счётом,
 *       а не его суммой. См. {@link Insurance};</li>
 *   <li>{@code ОМетод1} — <b>обратный расчёт</b>: та же ставка, но с противоположной
 *       стороны (ТБ 5,5 → ТМ 5,5). См. {@link Inverse}.</li>
 * </ul>
 *
 * <p>Выборка матчей у всех трёх вариантов одна и та же — это матчи, которые оценил
 * базовый {@code Метод1}. Различается только то, на что именно мы ставим. Поэтому
 * рядом в статистике видно, что даёт сдвиг линии и что даёт разворот ставки.
 *
 * <p>Обратный расчёт делается только для базовых методов: у страховочных вариантов
 * второй «обратной» ступени нет.
 */
public final class Methods {

    private Methods() {
    }

    /**
     * Все источники прогноза счёта: семь методов по три варианта каждый — 21 источник.
     * Порядок группирован по методу, чтобы в выпадающем списке интерфейса базовая
     * ставка, её страховки и обратный вариант стояли рядом.
     */
    public static List<String> all() {
        List<String> out = new ArrayList<>();
        for (String method : TotalPredictor.METHODS) {
            out.add(method);
            for (int level : Insurance.LEVELS) {
                out.add(Insurance.name(method, level));
            }
            out.add(Inverse.name(method));
        }
        return out;
    }

    /**
     * Всё, по чём коётся статистика и что можно выбрать источником: 21 вариант метода
     * плюс четыре стратегии.
     */
    public static List<String> allSources() {
        List<String> out = new ArrayList<>(all());
        out.addAll(StrategyCalculator.STRATEGIES);
        return out;
    }

    /** Базовый метод, прогноз счёта которого определяет источник: «ОМетод1_2» → «Метод1». */
    public static String base(String method) {
        return Insurance.base(Inverse.strip(method));
    }

    /** Ставки источника с учётом его варианта: базовые, сдвинутые или развёрнутые. */
    public static List<ScorePicks.Pick> picksFor(String method, int home, int away) {
        String base = base(method);
        if (Inverse.isInverse(method)) {
            return Inverse.picksFor(base, home, away);
        }
        return Insurance.picksFor(Insurance.name(base, Insurance.levelOf(method)), home, away);
    }
}