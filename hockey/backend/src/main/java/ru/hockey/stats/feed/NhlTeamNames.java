package ru.hockey.stats.feed;

import java.util.Map;

/**
 * Русские названия клубов NHL. API отдаёт только английские, а интерфейс проекта — русский.
 * Ключ — трёхбуквенный код клуба, он стабилен и не зависит от переименований города.
 */
public final class NhlTeamNames {

    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("ANA", "Анахайм Дакс"),
            Map.entry("BOS", "Бостон Брюинз"),
            Map.entry("BUF", "Баффало Сейбрз"),
            Map.entry("CGY", "Калгари Флэймз"),
            Map.entry("CAR", "Каролина Харрикейнз"),
            Map.entry("CHI", "Чикаго Блэкхокс"),
            Map.entry("COL", "Колорадо Эвеланш"),
            Map.entry("CBJ", "Коламбус Блю Джекетс"),
            Map.entry("DAL", "Даллас Старз"),
            Map.entry("DET", "Детройт Ред Уингз"),
            Map.entry("EDM", "Эдмонтон Ойлерз"),
            Map.entry("FLA", "Флорида Пантерз"),
            Map.entry("LAK", "Лос-Анджелес Кингз"),
            Map.entry("MIN", "Миннесота Уайлд"),
            Map.entry("MTL", "Монреаль Канадиенс"),
            Map.entry("NSH", "Нэшвилл Предаторз"),
            Map.entry("NJD", "Нью-Джерси Девилз"),
            Map.entry("NYI", "Нью-Йорк Айлендерс"),
            Map.entry("NYR", "Нью-Йорк Рейнджерс"),
            Map.entry("OTT", "Оттава Сенаторз"),
            Map.entry("PHI", "Филадельфия Флайерз"),
            Map.entry("PIT", "Питтсбург Пингвинз"),
            Map.entry("SJS", "Сан-Хосе Шаркс"),
            Map.entry("SEA", "Сиэтл Кракен"),
            Map.entry("STL", "Сент-Луис Блюз"),
            Map.entry("TBL", "Тампа-Бэй Лайтнинг"),
            Map.entry("TOR", "Торонто Мэйпл Лифс"),
            Map.entry("UTA", "Юта Маммот"),
            Map.entry("VAN", "Ванкувер Кэнакс"),
            Map.entry("VGK", "Вегас Голден Найтс"),
            Map.entry("WSH", "Вашингтон Кэпиталз"),
            Map.entry("WPG", "Виннипег Джетс"));

    private NhlTeamNames() {
    }

    public static String ru(String abbrev, String fallback) {
        return NAMES.getOrDefault(abbrev, fallback);
    }
}
