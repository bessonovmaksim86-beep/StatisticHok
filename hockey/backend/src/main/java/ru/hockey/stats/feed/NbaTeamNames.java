package ru.hockey.stats.feed;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Английские названия клубов НБА (так их отдаёт ESPN) → русские (так их подписывает
 * архив line4bet).
 *
 * <p>Без этой карты реальные коэффициенты не приклеиваются к матчам: «Boston Celtics»
 * и «Бостон Селтикс» не имеют общей подстроки, а сопоставление команд в
 * {@code Line4BetService.sameTeam} рассчитано на то, что одно имя продолжает другое
 * в одной письменности. Хоккейный {@link NhlTeamNames} устроен наоборот — он переводит
 * код клуба в русское имя при загрузке фида, но фид НБА хранит названия как есть.
 *
 * <p>Ключи — уже нормализованные английские имена (строчные, без дефисов и точек),
 * значения прогоняются через {@code Line4BetService.normalize}, поэтому карта
 * применима к тому виду строк, с которым их потом сравнивают.
 */
public final class NbaTeamNames {

    private static final Map<String, String> NAMES = new LinkedHashMap<>();

    static {
        put("Atlanta Hawks", "Атланта Хокс");
        put("Boston Celtics", "Бостон Селтикс");
        put("Brooklyn Nets", "Бруклин Нетс");
        put("Charlotte Hornets", "Шарлотт Хорнетс");
        put("Chicago Bulls", "Чикаго Буллз");
        put("Cleveland Cavaliers", "Кливленд Кавальерс");
        put("Dallas Mavericks", "Даллас Маверикс");
        put("Denver Nuggets", "Денвер Наггетс");
        put("Detroit Pistons", "Детройт Пистонс");
        put("Golden State Warriors", "Голден Стэйт Уорриорз");
        put("Houston Rockets", "Хьюстон Рокетс");
        put("Indiana Pacers", "Индиана Пэйсерс");
        put("LA Clippers", "Лос-Анджелес Клипперс");
        put("Los Angeles Lakers", "Лос-Анджелес Лейкерс");
        put("Memphis Grizzlies", "Мемфис Гриззлис");
        put("Miami Heat", "Майами Хит");
        put("Milwaukee Bucks", "Милуоки Бакс");
        put("Minnesota Timberwolves", "Миннесота Тимбервулвз");
        put("New Orleans Pelicans", "Нью-Орлеан Пеликанс");
        put("New York Knicks", "Нью-Йорк Никс");
        put("Oklahoma City Thunder", "Оклахома-Сити Тандер");
        put("Orlando Magic", "Орландо Мэджик");
        put("Philadelphia 76ers", "Филадельфия Севенти Сиксерс");
        put("Phoenix Suns", "Финикс Санз");
        put("Portland Trail Blazers", "Портленд Трэйл Блэйзерс");
        put("Sacramento Kings", "Сакраменто Кингз");
        put("San Antonio Spurs", "Сан-Антонио Спёрс");
        put("Toronto Raptors", "Торонто Рэпторс");
        put("Utah Jazz", "Юта Джаз");
        put("Washington Wizards", "Вашингтон Уизардс");
    }

    private NbaTeamNames() {
    }

    private static void put(String english, String russian) {
        String key = Line4BetService.normalize(english);
        NAMES.put(key, Line4BetService.normalize(russian));
    }

    /**
     * Русское имя клуба по английскому.
     *
     * @param normalizedName имя уже после {@code Line4BetService.normalize}
     * @return русское имя, либо исходная строка, если клуб не из НБА
     */
    public static String ru(String normalizedName) {
        if (normalizedName == null) {
            return null;
        }
        return NAMES.getOrDefault(normalizedName.toLowerCase(Locale.ROOT), normalizedName);
    }
}