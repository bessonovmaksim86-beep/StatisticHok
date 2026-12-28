package ru.hockey.stats.feed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.OddsLineRepository;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Реальные букмекерские линии из архива line4bet.ru (БК BetCity, данные с 01.01.2021).
 *
 * Источник отдаёт для каждой даты все матчи по хоккею и <b>движение линии</b> — несколько
 * сканов на матч, где на каждую ставку есть своя линия и свой коэффициент:
 * исход (П1/Х/П2), тотал матча, фора, индивидуальные тоталы команд и «обе забьют».
 * Это ровно те рынки, по которым считается наша статистика.
 *
 * Правила отбора котировок заданы пользователем:
 * <ul>
 *   <li>если на ставку котировка давалась несколько раз, берётся <b>наименьший</b>
 *       коэффициент — наиболее осторожная оценка;</li>
 *   <li>если котировки нет вовсе, ставка <b>не участвует в анализе</b>: строка рынка
 *     просто не создаётся, и этот матч не попадает в статистику по данному рынку.</li>
 * </ul>
 *
 * Из движения линий берётся последний скан <b>до</b> начала матча — та линия, по которой
 * реально можно было поставить. Более поздние сканы относятся к уже идущему матчу.
 *
 * Время матча в архиве указано по Москве (UTC+3), в нашей базе начало хранится в UTC.
 */
@Service
public class Line4BetService {

    private static final Logger log = LoggerFactory.getLogger(Line4BetService.class);

    /** Москва летом и зимой — всегда UTC+3, перехода на летнее время нет с 2014 года. */
    private static final int MSK_OFFSET_HOURS = 3;
    /** Букмекеры архива по умолчанию: вместе они дают куда больше событий, чем поодиночке. */
    public static final List<String> DEFAULT_BOOKMAKERS = List.of("BetCity", "Marathon", "Fonbet");

    /** Виды спорта архива: параметр {@code sport_p}. Ответ устроен одинаково. */
    public static final String SPORT_HOCKEY = "hockey";
    public static final String SPORT_BASKETBALL = "basketball";

    /** Порядок колонок таблицы движения линии; индекс — позиция <td> в строке скана. */
    private static final int C_SCAN = 0;
    private static final int C_P1 = 1;
    private static final int C_P2 = 2;
    /** Двойной шанс «1 не проиграет» (1Х) и «2 не проиграет» (2Х) — страховка исхода. */
    private static final int C_1X = 3;
    private static final int C_2X = 4;
    private static final int C_X = 5;
    private static final int C_TOTAL_LINE = 7;
    private static final int C_TOTAL_OVER = 8;
    private static final int C_TOTAL_UNDER = 9;
    private static final int C_HAND_LINE = 10;
    private static final int C_HAND_HOME_COEF = 11;
    private static final int C_HAND_AWAY_COEF = 13;
    private static final int C_TT1_LINE = 14;
    private static final int C_TT1_OVER = 15;
    private static final int C_TT1_UNDER = 16;
    private static final int C_TT2_LINE = 17;
    private static final int C_TT2_OVER = 18;
    private static final int C_TT2_UNDER = 19;
    private static final int C_BTTS_YES = 20;
    private static final int C_BTTS_NO = 21;

    private static final Pattern P_LIGA = Pattern.compile("<table class=\"liga\">([\\s\\S]{0,200}?)</table>");
    private static final Pattern P_EVENT = Pattern.compile(
            "(\\d{2})\\.(\\d{2})\\.(\\d{4})\\s+(\\d{2}):(\\d{2})\\s+([^<;]+?)\\s*;*\\s*\\(ID=(\\d+)\\)");
    /** Русское сокращение месяца в строке скана: «12 янв 11:50». */
    private static final Pattern P_SCAN_TIME = Pattern.compile("(\\d{1,2})\\s+(\\p{L}{3})\\s+(\\d{2}):(\\d{2})");
    private static final Pattern P_TD = Pattern.compile("<td[^>]*>([\\s\\S]*?)</td>");

    /** Месяцы в том виде, в каком их печатает архив. */
    private static final Map<String, Integer> MONTHS = Map.ofEntries(
            Map.entry("янв", 1), Map.entry("фев", 2), Map.entry("мар", 3), Map.entry("апр", 4),
            Map.entry("май", 5), Map.entry("июн", 6), Map.entry("июл", 7), Map.entry("авг", 8),
            Map.entry("сен", 9), Map.entry("окт", 10), Map.entry("ноя", 11), Map.entry("дек", 12));

    /**
     * Название лиги в архиве → наш код. Сравнение по подстроке: архив пишет и «NHL.
     * Регулярный чемпионат.», и «Россия. ВХЛ. Регулярный чемпионат.».
     */
    private static final Map<String, String> LEAGUE_MAP = new LinkedHashMap<>();

    static {
        LEAGUE_MAP.put("NHL", "NHL");
        LEAGUE_MAP.put("КХЛ", "KHL");
        LEAGUE_MAP.put("ВХЛ", "VHL");
        LEAGUE_MAP.put("АХЛ", "AHL");
        LEAGUE_MAP.put("AHL", "AHL");
        LEAGUE_MAP.put("DEL", "DEL");
        LEAGUE_MAP.put("SHL", "SHL");
        LEAGUE_MAP.put("Liiga", "LIIGA");
        LEAGUE_MAP.put("SM-liiga", "LIIGA");
        LEAGUE_MAP.put("NLA", "NLA");
        // Чешская экстралига: архив подписывает её «Чехия. Экстралига» и «Чехия. Tipsport».
        // Матчи этой лиги в базе есть (перенесены из OTHER в CZE), но котировки до сих пор
        // на них не находились — в карте не было ни одного чешского ключа.
        LEAGUE_MAP.put("Чехия", "CZE");
        LEAGUE_MAP.put("Extraliga", "CZE");
        LEAGUE_MAP.put("Экстралига", "CZE");
        LEAGUE_MAP.put("Pro Hokei", "KAZ");
        LEAGUE_MAP.put("Казахстан. Чемпионат", "KAZ");
        // Баскетбол: архив подписывает НБА двумя способами — «Баскетбол : NBA. Регулярный
        // чемпионат» (BetCity) и «Баскетбол. NBA» (Marathon). Оба contain "NBA", поэтому
        // одна запись покрывает обе конторы. Остальные баскетбольные лиги архива (NCAA,
        // Еврокубок, азиатские и латиноамериканские чемпионаты) в расчёт не берутся.
        LEAGUE_MAP.put("NBA", "NBA");
    }

    /**
     * Наш код лиги → коды, под которыми эта лига встречается в нашей базе. Историческую
     * NHL дамп хранит отдельной лигой с кириллическим кодом «НХЛ», и котировки должны
     * находить и её матчи, иначе история NHL осталась бы без коэффициентов.
     */
    private static final Map<String, List<String>> LEAGUE_ALIASES = Map.of(
            "NHL", List.of("NHL", "НХЛ"),
            "KHL", List.of("KHL", "КХЛ"),
            "VHL", List.of("VHL", "ВХЛ"),
            "AHL", List.of("AHL"));

    /**
     * Сокращения городов, которыми архив и дамп различаются: «Динамо СПб» и
     * «Динамо Санкт-Петербург» — одна команда.
     */
    private static final Map<String, String> CITY_ABBR = Map.ofEntries(
            Map.entry("спб", "санкт петербург"),
            Map.entry("мн", "минск"),
            Map.entry("мг", "магнитогорск"),
            Map.entry("ряз", "рязань"),
            Map.entry("ткм", "тверь"),
            Map.entry("хк", ""),
            Map.entry("цска", "цска"));

    /**
     * Финская Liiga: архив подписывает часть клубов иначе, чем дамп старой базы.
     * «КооКоо» пишется слитно, JYP назван городом («Ювяскюля»), HPK — аббревиатурой
     * («ХПК»), а Sport встречается и как «Спорт», и как «Ваасан Спорт». Без сведения
     * к одному виду матчи финской лиги остаются без котировок.
     *
     * Ключ и значение — уже нормализованные имена (см. {@link #normalize}).
     */
    private static final Map<String, String> TEAM_ALIAS = Map.ofEntries(
            Map.entry("коокоо", "коо коо"),
            Map.entry("к эспоо", "киекко эспоо"),
            Map.entry("хпк", "хамеенлина"),
            Map.entry("ювяскюля", "юп"),
            Map.entry("эссят", "яссят"),
            Map.entry("юкурит", "йукурит"),
            Map.entry("глун кярпят", "кярпят"),
            Map.entry("спорт", "ваасан спорт"),
            // Чешская экстралига: дамп старой базы пишет «Плзень», букмекеры — «Пльзень».
            // Разница в одной букве, и без сведения клуб заводился второй записью без
            // сыгранных матчей — форма такой команды не считалась, и прогноз по её
            // матчам не строился вовсе.
            Map.entry("пьзень", "плзень"),
            // Баскетбол: ESPN называет клубы по-английски («Boston Celtics»), архив —
            // по-русски и с переводом («Бостон Селтикс»). Сопоставление по подстроке
            // («бостон» ⊂ «бостон селтикс») уже срабатывает само, поэтому здесь только
            // те клубы, где русское имя расходится с прямым переводом.
            Map.entry("лякерс", "лос анджелес лякерс"),
            Map.entry("нетс", "бруклин нетс"),
            Map.entry("нокс", "нью йорк нокс"),
            Map.entry("сперс", "сан антонио спёрс"),
            Map.entry("уорриорс", "голден стейт уорриорс"),
            Map.entry("туус", "миннесота туусолвс"),
            Map.entry("боллс", "чикаго буллс"),
            Map.entry("никс", "нью йорк никс"),
            Map.entry("хит", "майами хит"),
            Map.entry("маверикс", "даллас маверикс"),
            Map.entry("рапторс", "торонто рапторс"));

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;

    @Value("${feed.line4bet.base-url:https://line4bet.ru}")
    private String baseUrl;

    /**
     * Букмекеры архива через запятую: BetCity, Marathon, Fonbet. У каждой конторы свой
     * набор событий, поэтому список — это не дубли, а расширение покрытия и настоящий
     * выбор наименьшего коэффициента между конторами.
     */
    @Value("${feed.line4bet.bookmaker:BetCity,Marathon,Fonbet}")
    private String bookmaker;

    /** Пауза между запросами дат, чтобы не нагружать бесплатный архив. */
    @Value("${feed.line4bet.pause-ms:700}")
    private long pauseMs = 700;

    public Line4BetService(GameRepository gameRepo, OddsLineRepository oddsRepo) {
        this.gameRepo = gameRepo;
        this.oddsRepo = oddsRepo;
    }

    /** Итог загрузки за диапазон дат. */
    public record ImportResult(int days, int events, int matched, int lines, List<String> skipped,
                               Map<String, Integer> linesByBookmaker) {

        /** Строка для ответа пользователю: разбивка по конторам видна сразу. */
        public String describe() {
            String byBk = linesByBookmaker.entrySet().stream()
                    .map(e -> e.getKey() + " " + e.getValue())
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("нет котировок");
            return "дат " + days + ", событий " + events + ", матчей сопоставлено " + matched
                    + ", котировок записано " + lines + " (" + byBk + ")"
                    + (skipped.isEmpty() ? "" : ", пропусков " + skipped.size());
        }
    }

    /** Список букмекеров из настройки: «BetCity, Marathon» → два имени. */
    public List<String> bookmakerList() {
        if (bookmaker == null || bookmaker.isBlank()) {
            return DEFAULT_BOOKMAKERS;
        }
        List<String> list = new ArrayList<>();
        for (String part : bookmaker.split(",")) {
            String name = part.trim();
            if (!name.isEmpty() && !list.contains(name)) {
                list.add(name);
            }
        }
        return list.isEmpty() ? DEFAULT_BOOKMAKERS : list;
    }

    /**
     * Загружает линии за диапазон дат (включительно) и складывает котировки на найденные
     * матчи в odds_line. Транзакции здесь нет намеренно: сетевые запросы идут минутами
     * и не должны держать соединение с базой.
     *
     * @param from дата архива, с которой начинаем (дд.мм.гггг → LocalDate)
     * @param to   последняя дата архива
     */
    public ImportResult importRange(LocalDate from, LocalDate to) {
        return importRange(from, to, bookmakerList());
    }

    /**
     * То же, но со явным списком контор. На одну дату приходится по запросу на букмекера,
     * поэтому список прямо влияет на время загрузки.
     */
    public ImportResult importRange(LocalDate from, LocalDate to, List<String> bookmakers) {
        return importRange(from, to, bookmakers, SPORT_HOCKEY);
    }

    /**
     * То же для баскетбола: эндпоинт тот же, ответ устроен так же, но набор лиг другой.
     * Разбор полностью общий — {@link #parse} выбирает события по названию лиги, а
     * {@link #leagueCode} сопоставляет его с кодом в нашей базе.
     */
    public ImportResult importBasketball(LocalDate from, LocalDate to, List<String> bookmakers) {
        return importRange(from, to, bookmakers, SPORT_BASKETBALL);
    }

    public ImportResult importRange(LocalDate from, LocalDate to, List<String> bookmakers, String sport) {
        int days = 0, events = 0, matched = 0, lines = 0;
        List<String> skipped = new ArrayList<>();
        Map<String, Integer> byBookmaker = new LinkedHashMap<>();
        Map<LocalDate, List<Game>> gameCache = new HashMap<>();

        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            days++;
            // Кэш матчей на сутки общий для всех контор: список игр в базе от букмекера
            // не зависит, а запрос к базе на каждую контору только тормозил бы загрузку.
            for (String bk : bookmakers) {
                String html;
                try {
                    html = fetchDay(day, bk, sport);
                } catch (Exception e) {
                    skipped.add(day + " " + bk + ": " + e.getMessage());
                    continue;
                }
                List<MatchLines> parsed = parse(html, bk);
                events += parsed.size();
                int written = 0;
                for (MatchLines ml : parsed) {
                    Game game = findGame(ml, gameCache);
                    if (game == null) {
                        continue;
                    }
                    matched++;
                    written += save(ml, game);
                }
                lines += written;
                byBookmaker.merge(bk, written, Integer::sum);
                sleepBetweenRequests();
            }
        }

        log.info("line4bet {} {}: дат {}, событий {}, матчей найдено {}, котировок {}, по конторам {}",
                sport, from + "…" + to, days, events, matched, lines, byBookmaker);
        return new ImportResult(days, events, matched, lines, skipped, byBookmaker);
    }

    /**
     * Свежие линии за последние {@code days} дней — вызывается при каждом обновлении,
     * чтобы сыгранный матч обязательно застал зафиксированную линию до расчёта статистики.
     *
     * Текущий день и будущие даты архив отдаёт только по платному тарифу, поэтому окно
     * заканчивается вчера: линия успевает накопить сканы, а матч ещё не потерялся. Если
     * обновление запустили на следующий день после игры, котировка берётся последним
     * сканом до стартового свистка и больше не меняется.
     */
    public ImportResult captureRecent(int days) {
        LocalDate to = LocalDate.now().minusDays(1);
        return importRange(to.minusDays(Math.max(1, days) - 1L), to);
    }

    /** Разбор одной страницы архива (для отладки и тестов парсера). */
    public List<MatchLines> parse(String html) {
        return parse(html, bookmakerList().get(0));
    }

    /** Разбор страницы конкретного букмекера: контора записывается в каждую котировку. */
    public List<MatchLines> parse(String html, String bookmaker) {
        List<MatchLines> result = new ArrayList<>();
        // Идём по документу последовательно: лига → событие → таблица сканов этого события.
        String currentLeague = "";
        MatchLines current = null;

        for (String block : html.split("(?=<table)")) {
            if (block.startsWith("<table class=\"liga\">")) {
                currentLeague = stripTags(block).trim();
                current = null;
            } else if (block.startsWith("<table class=\"event\">")) {
                current = readEvent(block, currentLeague, bookmaker);
                if (current != null) {
                    result.add(current);
                }
            } else if (current != null && block.contains("<th>")) {
                readScans(block, current);
                current = null;
            }
        }
        return result;
    }

    /** Событие: дата-время начала (МСК), команды, лига. */
    private MatchLines readEvent(String block, String league, String bookmaker) {
        Matcher m = P_EVENT.matcher(block);
        if (!m.find()) {
            return null;
        }
        String pair = m.group(6).trim();
        int dash = pair.indexOf(" - ");
        if (dash < 0) {
            return null;
        }
        MatchLines ml = new MatchLines();
        ml.bookmaker = bookmaker;
        ml.leagueName = league;
        ml.kickoffMsk = LocalDateTime.of(
                Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)),
                Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
        ml.home = normalize(pair.substring(0, dash));
        ml.away = normalize(pair.substring(dash + 3));
        ml.externalId = m.group(7);
        return ml;
    }

    /** Строки движения линии: превращаем в «последний скан до начала матча». */
    private void readScans(String block, MatchLines ml) {
        List<String[]> rows = new ArrayList<>();
        for (String row : block.split("(?=<tr>)")) {
            if (!row.startsWith("<tr>") || row.contains("<th>")) {
                continue;
            }
            List<String> cells = new ArrayList<>();
            Matcher td = P_TD.matcher(row);
            while (td.find()) {
                cells.add(stripTags(td.group(1)).trim());
            }
            if (cells.size() > C_SCAN && P_SCAN_TIME.matcher(cells.get(C_SCAN)).find()) {
                rows.add(cells.toArray(new String[0]));
            }
        }
        if (rows.isEmpty()) {
            return;
        }
        // Сканов много (линия двигается каждые 10 минут). Играть можно по последней линии
        // ДО стартового свистка, поздние сканы — это уже live, они не подходят.
        String[] chosen = null;
        LocalDateTime chosenAt = null;
        for (String[] row : rows) {
            LocalDateTime at = scanTime(row[C_SCAN], ml.kickoffMsk);
            if (at != null && !at.isAfter(ml.kickoffMsk)) {
                chosen = row;
                chosenAt = at;
            }
        }
        // Ни одного скана до матча: в таблице только live-цены. Брать их нельзя — ставка
        // была бы сыграна по коэффициенту, которого до старта не существовало. Такой матч
        // остаётся без котировок и выпадает из анализа (так объективнее).
        if (chosen == null) {
            return;
        }
        ml.scanAtUtc = chosenAt.minusHours(MSK_OFFSET_HOURS);
        addLines(ml, chosen);
    }

    /** Котировки одной строки скана → набор ставок. Пустая ячейка = ставки нет. */
    private void addLines(MatchLines ml, String[] c) {
        // Тотал матча: линия и коэффициенты на обе стороны.
        BigDecimal totalLine = num(c, C_TOTAL_LINE);
        add(ml, OddsLine.MARKET_TOTAL, OddsLine.OVER, totalLine, num(c, C_TOTAL_OVER), null);
        add(ml, OddsLine.MARKET_TOTAL, OddsLine.UNDER, totalLine, num(c, C_TOTAL_UNDER), null);

        // Фора: архив даёт линию со стороны хозяев (например −1,5) и коэффициент на неё;
        // коэффициент Ф2 — это та же линия, но играем её у гостей.
        BigDecimal hand = num(c, C_HAND_LINE);
        add(ml, OddsLine.MARKET_HANDICAP, OddsLine.HOME, hand, num(c, C_HAND_HOME_COEF), null);
        add(ml, OddsLine.MARKET_HANDICAP, OddsLine.AWAY, hand, num(c, C_HAND_AWAY_COEF), null);

        // Индивидуальные тоталы: 1-я команда (хозяева) и 2-я (гости).
        BigDecimal tt1 = num(c, C_TT1_LINE);
        add(ml, OddsLine.MARKET_TEAM_TOTAL, OddsLine.OVER, tt1, num(c, C_TT1_OVER), OddsLine.HOME);
        add(ml, OddsLine.MARKET_TEAM_TOTAL, OddsLine.UNDER, tt1, num(c, C_TT1_UNDER), OddsLine.HOME);
        BigDecimal tt2 = num(c, C_TT2_LINE);
        add(ml, OddsLine.MARKET_TEAM_TOTAL, OddsLine.OVER, tt2, num(c, C_TT2_OVER), OddsLine.AWAY);
        add(ml, OddsLine.MARKET_TEAM_TOTAL, OddsLine.UNDER, tt2, num(c, C_TT2_UNDER), OddsLine.AWAY);

        // Обе забьют: «Да» = больше (обе забили ≥1), «Нет» = меньше.
        BigDecimal bttsLine = new BigDecimal("0.50");
        add(ml, "BOTH_SCORE", OddsLine.OVER, bttsLine, num(c, C_BTTS_YES), null);
        add(ml, "BOTH_SCORE", OddsLine.UNDER, bttsLine, num(c, C_BTTS_NO), null);

        // Исход матча по основным периодам.
        BigDecimal zero = new BigDecimal("0.50");
        add(ml, "MATCH_RESULT", "HOME_WIN", zero, num(c, C_P1), null);
        add(ml, "MATCH_RESULT", "DRAW", zero, num(c, C_X), null);
        add(ml, "MATCH_RESULT", "AWAY_WIN", zero, num(c, C_P2), null);

        // Двойной шанс — страховка исхода: «хозяева не проиграют» (1Х) и «гости не проиграют» (2Х).
        add(ml, "DOUBLE_CHANCE", OddsLine.HOME, zero, num(c, C_1X), null);
        add(ml, "DOUBLE_CHANCE", OddsLine.AWAY, zero, num(c, C_2X), null);
    }

    /** Добавляет ставку, только если коэффициент действительно котировался. */
    private void add(MatchLines ml, String market, String side, BigDecimal line, BigDecimal coef, String teamRef) {
        if (line == null || coef == null || coef.compareTo(BigDecimal.ONE) <= 0) {
            return;
        }
        ml.lines.add(new OddsLine(null, ml.bookmaker, market, side, line, coef, teamRef));
    }

    /**
     * Матч в архиве ищется по паре команд и дате начала. Дата в архиве московская,
     * у нас — в UTC, поэтому перебираем сутки ±1 день. Список матчей на сутки кэшируется,
     * чтобы не гонять запрос на каждый матч архива.
     */
    private Game findGame(MatchLines ml, Map<LocalDate, List<Game>> cache) {
        LocalDate utcDate = ml.kickoffMsk.minusHours(MSK_OFFSET_HOURS).toLocalDate();
        List<Game> candidates = cache.computeIfAbsent(utcDate,
                d -> gameRepo.findLoadedByPlayDateBetween(d.minusDays(1), d.plusDays(1)));
        String mapped = leagueCode(ml.leagueName);
        for (Game g : candidates) {
            String code = g.getLeague() == null ? "" : g.getLeague().getCode();
            if (mapped != null && !leagueMatches(mapped, code)) {
                continue;
            }
            // Имена из базы приводятся к русскому виду: фид НБА хранит их по-английски
            // («Boston Celtics»), а архив подписывает матчи по-русски («Бостон Селтикс»).
            // Для хоккейных клубов карта ничего не находит и строка проходит как есть.
            String gh = NbaTeamNames.ru(normalize(g.getHomeTeam().getName()));
            String ga = NbaTeamNames.ru(normalize(g.getAwayTeam().getName()));
            if (sameTeam(gh, ml.home) && sameTeam(ga, ml.away)) {
                return g;
            }
        }
        return null;
    }

    /** Одна лига может быть заведена в базе под другим кодом (NHL и «НХЛ»). */
    private static boolean leagueMatches(String ourCode, String dbCode) {
        if (ourCode.equalsIgnoreCase(dbCode)) {
            return true;
        }
        return LEAGUE_ALIASES.getOrDefault(ourCode, List.of()).stream()
                .anyMatch(alias -> alias.equalsIgnoreCase(dbCode));
    }

    /** Котировки матча в базу: старые записи этого букмекера сначала удаляются. */
    private int save(MatchLines ml, Game game) {
        // В расчёт идёт линия последнего скана до старта. Если та же ставка вдруг
        // встретилась в строке дважды, берём наименьший коэффициент как запасной вариант.
        Map<String, OddsLine> best = new LinkedHashMap<>();
        for (OddsLine line : ml.lines) {
            String key = line.getMarket() + "|" + line.getSide() + "|" + line.getLine().toPlainString()
                    + "|" + (line.getTeamRef() == null ? "" : line.getTeamRef());
            OddsLine prev = best.get(key);
            if (prev == null || line.getCoef().compareTo(prev.getCoef()) < 0) {
                line.setGame(game);
                // captured_at = время скана, а не время матча: по нему расчёт понимает,
                // какая котировка свежая, и перекачка за тот же день не создаёт дублей.
                line.setCapturedAt(ml.scanAtUtc != null
                        ? ml.scanAtUtc
                        : ml.kickoffMsk.minusHours(MSK_OFFSET_HOURS));
                best.put(key, line);
            }
        }
        List<OddsLine> old = oddsRepo.findByGameId(game.getId());
        if (!old.isEmpty()) {
            // Удаляем только котировки этой конторы: линии других букмекеров того же матча
            // должны остаться — из них и складывается выбор цены.
            oddsRepo.deleteAll(old.stream().filter(o -> ml.bookmaker.equals(o.getBookmaker())).toList());
        }
        oddsRepo.saveAll(best.values());
        return best.size();
    }

    /** POST в тот же эндпоинт, что дёргает браузер пользователя архива. */
    private String fetchDay(LocalDate day, String bookmaker) {
        return fetchDay(day, bookmaker, SPORT_HOCKEY);
    }

    /**
     * Тот же эндпоинт, но другой вид спорта: {@code sport_p} принимает «hockey» и
     * «basketball». Ответ по баскетболу устроен так же — те же 22 колонки скана, — поэтому
     * разбор общий, а различается только запрос и набор лиг.
     */
    private String fetchDay(LocalDate day, String bookmaker, String sport) {
        String body = "data_p=" + String.format(Locale.ROOT, "%02d-%02d-%d", day.getDayOfMonth(), day.getMonthValue(), day.getYear())
                + "&sport_p=" + sport + "&buk_p=" + URLEncoder.encode(bookmaker, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/wp-content/themes/twentyseventeen/action_sport.php"))
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                        + "(KHTML, like Gecko) Chrome/131.0 Safari/537.36")
                .timeout(Duration.ofSeconds(40))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                throw new HttpClientFeed.FeedException("HTTP " + response.statusCode() + " за " + day);
            }
            // Архив заявляет cp1251, а отдаёт UTF-8: если декодировать как cp1251,
            // кириллица превращается в «Р”РІРёР¶РµРЅРёРµ».
            return new String(response.body(), StandardCharsets.UTF_8);
        } catch (HttpClientFeed.FeedException e) {
            throw e;
        } catch (Exception e) {
            throw new HttpClientFeed.FeedException("Не удалось получить архив за " + day + ": " + e.getMessage(), e);
        }
    }
    public static String leagueCode(String leagueName) {
        if (leagueName == null || leagueName.isBlank()) {
            return null;
        }
        for (Map.Entry<String, String> e : LEAGUE_MAP.entrySet()) {
            if (leagueName.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }

    /**
     * Дата и год строки скана: месяц русский, год отсутствует — достраиваем по дате матча.
     * Видим для тестов: год скана напрямую больше нигде не проявляется.
     */
    LocalDateTime scanTime(String cell, LocalDateTime kickoffMsk) {
        Matcher m = P_SCAN_TIME.matcher(cell);
        if (!m.find()) {
            return null;
        }
        Integer month = MONTHS.get(m.group(2).toLowerCase(Locale.ROOT));
        if (month == null) {
            return null;
        }
        int year = kickoffMsk.getYear();
        // Скан всегда раньше матча: если месяц скана «больше» месяца матча, значит
        // он из прошлого года (матч в январе, скан в декабре).
        if (month > kickoffMsk.getMonthValue()) {
            year--;
        }
        return LocalDateTime.of(year, month, Integer.parseInt(m.group(1)),
                Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)));
    }

    private BigDecimal num(String[] cells, int index) {
        if (cells == null || index >= cells.length) {
            return null;
        }
        String raw = cells[index].replace(" ", "").replace(",", ".");
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(raw).setScale(2, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Имя команды в единый вид: архив подписывает команды с городом («Амур Хабаровск»),
     * дамп — без него («Амур»), дефисы и точки в названиях расходятся, «ё» гуляет.
     * Всё это сводим к строчным токенам, а сокращения городов раскрываем.
     */
    static String normalize(String name) {
        String cleaned = name.replaceAll("[«»\"'()]", " ")
                .replaceAll("[.,_\\-–—]", " ")
                .replace('ё', 'е')
                .replaceAll("\\s+", " ")
                .trim()
                .toLowerCase(Locale.ROOT);
        List<String> tokens = new ArrayList<>();
        for (String token : cleaned.split(" ")) {
            String expanded = CITY_ABBR.get(token);
            if (expanded != null) {
                if (!expanded.isEmpty()) {
                    tokens.addAll(List.of(expanded.split(" ")));
                }
                continue;
            }
            tokens.add(token);
        }
        String joined = String.join(" ", tokens);
        return TEAM_ALIAS.getOrDefault(joined, joined);
    }

    /**
     * Совпадают ли два названия одной команды. Достаточно, чтобы одно имя было началом
     * другого: «амур» и «амур хабаровск» — одна команда, «динамо минск» и «динамо москва» —
     * разные, потому что ни одно не продолжает другое.
     */
    static boolean sameTeam(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        return a.equals(b) || a.startsWith(b + " ") || b.startsWith(a + " ");
    }

    private String stripTags(String html) {
        return html.replaceAll("<[^>]*>", "").replace("&nbsp;", " ");
    }

    private void sleepBetweenRequests() {
        if (pauseMs <= 0) {
            return;
        }
        try {
            Thread.sleep(pauseMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Один матч архива: кто, когда играет и какие котировки по нему были. */
    public static class MatchLines {
        /** Контора, из страницы которой взяты котировки; пишется в каждую ставку. */
        public String bookmaker = "BetCity";
        public String leagueName = "";
        public String home = "";
        public String away = "";
        public String externalId = "";
        public LocalDateTime kickoffMsk = LocalDateTime.of(2020, 1, 1, 0, 0);
        /**
         * Время взятого скана в UTC — момент, по которому линия была на сайте. Именно оно
         * попадает в {@code captured_at} и по нему расчёт выбирает котировку: самой свежей
         * до матча считается та, что была показана последней перед стартом.
         */
        public LocalDateTime scanAtUtc;
        public final List<OddsLine> lines = new ArrayList<>();

        /** Ключ для логов и тестов. */
        public String key() {
            return home + " - " + away;
        }
    }
}
