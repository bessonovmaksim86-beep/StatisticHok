package ru.hockey.stats.feed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.domain.Team;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.OddsLineRepository;
import ru.hockey.stats.repo.TeamRepository;
import ru.hockey.stats.service.DirectoryService;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Реальные букмекерские котировки Marathon с главной страницы линии и страниц матчей.
 *
 * Источник: https://marathonbet.ru/su/betting/Ice+Hockey/ — серверный рендеринг,
 * будущие матчи доступны без регистрации и ключа.
 *
 * <p>Схема работы:
 * <ol>
 *   <li>Загружаем главную страницу, извлекаем события (команды, время МСК, лига).</li>
 *   <li>Сопоставляем с матчами в базе по паре команд + дате (МСК→UTC).</li>
 *   <li>Для сопоставленных матчей загружаем страницу матча за полным набором рынков.</li>
 *   <li>Котируемся в odds_line с bookmaker='Marathon', capturedAt=now().</li>
 * </ol>
 *
 * <p>Поддерживаемые рынки (совпадают с линиями ScorePicks):
 * <ul>
 *   <li>MATCH_RESULT (HOME_WIN / DRAW / AWAY_WIN) — линия 0.50</li>
 *   <li>TOTAL (OVER/UNDER) — линии 4.5, 5.5, 6.5</li>
 *   <li>HANDICAP (HOME/AWAY) — линии -1.5, -0.5, +0.5, +1.5</li>
 *   <li>BOTH_SCORE (OVER/UNDER) — линия 0.50</li>
 * </ul>
 *
 * <p>Настраивается в application.yml:
 * <pre>
 * feed:
 *   marathon:
 *     enabled: true
 *     base-url: https://marathonbet.ru
 *     list-path: /su/betting/Ice+Hockey/
 *     bookmaker: Marathon
 *     event-details: true      # качать страницы матчей (полные рынки)
 *     pause-ms: 400
 *     horizon-days: 21
 * </pre>
 */
@Service
public class MarathonLiveFeedService {

    private static final Logger log = LoggerFactory.getLogger(MarathonLiveFeedService.class);

    private static final int MSK_OFFSET_HOURS = 3;
    /** Часовой пояс выдачи Marathon: вся линия печатается по Москве. */
    private static final ZoneId MSK = ZoneOffset.ofHours(MSK_OFFSET_HOURS);
    private static final BigDecimal BINARY_LINE = new BigDecimal("0.50");

    /**
     * Максимальное расхождение времени начала (минут) между событием Marathon и матчем
     * в базе, при котором они считаются одной игрой. Часовой пояс Marathon — МСК,
     * сдвиг на летнее время отсутствует, поэтому запас нужен только на неточность
     * источника и переносы матчей.
     */
    static final int MAX_KICKOFF_DIFF_MINUTES = 180;

    /**
     * Минимум сыгранных матчей в лиге, чтобы считать её расчётной: ниже этого порога
     * форма команд и проходимость рынков ненадёжны, а {@code PickService} и сам
     * отказывается работать на такой истории.
     */
    static final int MIN_HISTORY_GAMES = 20;

    /** Префикс внешнего идентификатора созданных из Marathon матчей. */
    static final String EXTERNAL_PREFIX = "MARATHON-";

    /**
     * Минимальная длина слова, по которому разрешено узнавать команду: короткие токены
     * («ХК», «Айс», «МХК») носят десятки клубов и не различают их.
     */
    private static final int MIN_MATCH_WORD = 5;

    private static final Map<String, Integer> MONTHS = Map.ofEntries(
            Map.entry("янв", 1), Map.entry("фев", 2), Map.entry("мар", 3), Map.entry("апр", 4),
            Map.entry("май", 5), Map.entry("июн", 6), Map.entry("июл", 7), Map.entry("авг", 8),
            Map.entry("сен", 9), Map.entry("окт", 10), Map.entry("ноя", 11), Map.entry("дек", 12));

    /** Линия рынка печатается в тексте ячейки в скобках: {@code (-1.5)<br/>}, {@code (4.5)<br/>}. */
    private static final Pattern P_LINE_FROM_TEXT = Pattern.compile("\\(([-+]?[\\d.]+)\\)");
    private static final Pattern P_DATE_WRAPPER = Pattern.compile("<div class=\"date-wrapper\">([^<]*)</div>");
    /** «07 дек 01:00» — день, русский месяц и время. */
    private static final Pattern P_DATE_WRAPPER_DAY = Pattern.compile("(\\d{1,2})\\s+(\\p{L}+)\\s+(\\d{1,2}):(\\d{2})");
    /** «14:30» — только время, то есть сегодняшний матч. */
    private static final Pattern P_TIME_ONLY = Pattern.compile("^\\s*(\\d{1,2}):(\\d{2})\\s*$");
    private static final Pattern P_TOTAL_OVER_KEY = Pattern.compile("Total_Goals\\d*\\.Over_([\\d.]+)");
    private static final Pattern P_TOTAL_UNDER_KEY = Pattern.compile("Total_Goals\\d*\\.Under_([\\d.]+)");
    /**
     * Индивидуальный тотал команды: {@code Total_Goals_(First_Team)0.Over_2}.
     * Отсечки по периодам ({@code ..._(First_Team)_-_From_1_to_...}) под этот шаблон
     * не подпадают, потому что после скобки ждёт индекс и точка, а не текст отсечки.
     */
    private static final Pattern P_TEAM_TOTAL_KEY =
            Pattern.compile("Total_Goals_\\((First|Second)_Team\\)\\d*\\.(Over|Under)_([\\d.]+)");
    private static final Pattern P_HANDICAP_H_KEY = Pattern.compile("To_Win_Match_With_Handicap\\d*\\.HB_H");
    private static final Pattern P_HANDICAP_A_KEY = Pattern.compile("To_Win_Match_With_Handicap\\d*\\.HB_A");
    private static final Pattern P_BTTS_KEY = Pattern.compile("Both_Teams_To_Score\\.(yes|no)");

    /**
     * Чемпионаты Marathon → коды лиг в нашей базе. Создавать матчи разрешено только
     * там, где уже есть история (см. {@link #refresh()}), иначе прогноз не построить:
     * все семь методов считают форму по сыгранным матчам лиги.
     */
    private static final Map<String, String> LEAGUE_CODES = Map.ofEntries(
            Map.entry("nhl", "NHL"),
            Map.entry("khl", "KHL"),
            Map.entry("vhl", "VHL"),
            Map.entry("ahl", "AHL"),
            Map.entry("germany", "DEL"),
            Map.entry("finland", "LIIGA"),
            Map.entry("sweden", "SHL"));

    /**
     * Лиги, в которых Marathon разрешено заводить новые матчи. NHL сюда не входит:
     * его расписание приходит из NHL API, и созданная из линии копия стала бы дублем
     * того же матча с отдельным набором котировок.
     */
    private static final Set<String> CREATE_IN = Set.of("KHL", "VHL", "AHL", "DEL", "LIIGA", "SHL");

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;
    private final TeamRepository teamRepo;
    private final DirectoryService directory;

    @Value("${feed.marathon.base-url:https://marathonbet.ru}")
    private String baseUrl;

    @Value("${feed.marathon.list-path:/su/betting/Ice+Hockey/}")
    private String listPath;

    @Value("${feed.marathon.bookmaker:Marathon}")
    private String bookmaker = "Marathon";

    @Value("${feed.marathon.event-details:true}")
    private boolean eventDetails;

    @Value("${feed.marathon.pause-ms:400}")
    private long pauseMs = 400;

    @Value("${feed.marathon.horizon-days:21}")
    private int horizonDays = 21;

    public MarathonLiveFeedService(GameRepository gameRepo, OddsLineRepository oddsRepo,
                                   TeamRepository teamRepo, DirectoryService directory) {
        this.gameRepo = gameRepo;
        this.oddsRepo = oddsRepo;
        this.teamRepo = teamRepo;
        this.directory = directory;
    }

    /**
     * Основной метод: загрузка и сохранение котировок.
     *
     * <p>Транзакции здесь нет намеренно: скачивание страниц занимает минуты и не должно
     * держать соединение с базой. Каждая запись в {@code odds_line} управляется своей
     * транзакцией репозитория.
     */
    public RefreshResult refresh() {
        String listHtml;
        try {
            listHtml = fetchPage(listPath);
        } catch (Exception e) {
            log.error("Marathon: не удалось загрузить главную страницу {}: {}", listPath, e.getMessage());
            return new RefreshResult(0, 0, 0, 0, 0, e.getMessage());
        }

        List<EventInfo> events = parseList(listHtml);
        if (events.isEmpty()) {
            log.warn("Marathon: на странице не найдено событий");
            return new RefreshResult(0, 0, 0, 0, 0, "нет событий");
        }

        // Индекс матчей базы по первому слову имени домашней команды
        Map<String, List<Game>> gameIndex = buildGameIndex();
        // Матч можно создать только в лиге с историей: без сыгранных матчей не построить
        // ни форму команд, ни проходимость рынка, и подбор по такой лиге был бы пуст.
        Set<String> playable = leaguesWithHistory();
        int matched = 0, created = 0, totalLines = 0, eventPages = 0;
        List<String> errors = new ArrayList<>();

        for (EventInfo ev : events) {
            Game game = chooseGame(gameIndex, ev);
            if (game == null) {
                game = createGame(ev, playable);
                if (game == null) {
                    continue;
                }
                created++;
                matched++;
                // Одно и то же событие страница печатает в нескольких блоках; без индекса
                // второй блок создал бы второй матч на ту же игру.
                gameIndex.computeIfAbsent(firstToken(ev.home()), k -> new ArrayList<>()).add(game);
            } else {
                matched++;
            }

            // 1. Рынки из главной страницы (RESULT + TOTAL)
            List<OddsLine> mainLines = parseSelections(ev.block(), game);

            // 2. Если включено — скачиваем страницу матча (HANDICAP .5, BOTH_SCORE, полный TOTAL)
            List<OddsLine> allLines = new ArrayList<>(mainLines);
            if (eventDetails && ev.eventPagePath() != null) {
                try {
                    String pageHtml = fetchPage(ev.eventPagePath());
                    allLines.addAll(parseSelections(pageHtml, game));
                    eventPages++;
                } catch (Exception e) {
                    errors.add(ev.name() + ": " + e.getMessage());
                }
                sleepBetweenRequests();
            }

            // 3. Записываем: удаляем старые, пишем новые
            totalLines += saveLines(game, allLines);
        }

        String errorStr = errors.isEmpty() ? "" : errors.stream().reduce((a, b) -> a + "; " + b).orElse("");
        log.info("Marathon: событий {}, сопоставлено {}, создано {}, страниц матчей {}, линий {}, ошибок {}",
                events.size(), matched, created, eventPages, totalLines, errors.size());
        return new RefreshResult(events.size(), matched, created, eventPages, totalLines, errorStr);
    }

    /** Коды лиг, где сыграно достаточно матчей, чтобы считать форму и проходимость рынков. */
    private Set<String> leaguesWithHistory() {
        Set<String> codes = new HashSet<>();
        for (GameRepository.LeagueFinalCount row : gameRepo.countFinalByLeague()) {
            if (row.getCnt() >= MIN_HISTORY_GAMES) {
                codes.add(row.getLeague());
            }
        }
        return codes;
    }

    /**
     * Матч базы для события Marathon: сначала по точной паре имён, затем по совпадению
     * каждого имени через {@code sameTeam} (разные источники пишут команды по-разному).
     * Если под пару подходит несколько матчей, выбираем ближайший по времени начала;
     * расхождение больше {@link #MAX_KICKOFF_DIFF_MINUTES} минут считаем другой игрой.
     */

    /**
     * Матчи из базы в окне {@code horizonDays} дней, проиндексированные по первому слову
     * имени домашней команды. Индекс по слову, а не по полному имени, потому что
     * источники подписывают команды по-разному: «Амур» и «Амур Хабаровск» — одна команда,
     * и обе дают ключ «амур». Дальше совпадение проверяется через {@code sameTeam}.
     */
    private Map<String, List<Game>> buildGameIndex() {
        LocalDate today = LocalDate.now(MSK);
        List<Game> allGames = gameRepo.findUpcomingAll(today.minusDays(1), today.plusDays(horizonDays));

        Map<String, List<Game>> index = new LinkedHashMap<>();
        for (Game g : allGames) {
            String token = firstToken(g.getHomeTeam().getName());
            if (!token.isEmpty()) {
                index.computeIfAbsent(token, k -> new ArrayList<>()).add(g);
            }
        }
        return index;
    }

    /**
     * Матч базы для события Marathon: сначала по точной паре имён, затем по совпадению
     * каждого имени через {@code sameTeam} (разные источники пишут команды по-разному).
     * Если под пару подходит несколько матчей, выбираем ближайший по времени начала;
     * расхождение больше {@link #MAX_KICKOFF_DIFF_MINUTES} минут считаем другой игрой.
     */
    Game chooseGame(Map<String, List<Game>> index, EventInfo ev) {
        List<Game> candidates = index.getOrDefault(firstToken(ev.home()), List.of());
        if (candidates.isEmpty()) {
            return null;
        }

        List<Game> exact = new ArrayList<>();
        List<Game> fuzzy = new ArrayList<>();
        for (Game g : candidates) {
            String gh = normalize(g.getHomeTeam().getName());
            String ga = normalize(g.getAwayTeam().getName());
            if (ev.home().equals(gh) && ev.away().equals(ga)) {
                exact.add(g);
            } else if (Line4BetService.sameTeam(gh, ev.home())
                    && Line4BetService.sameTeam(ga, ev.away())) {
                fuzzy.add(g);
            }
        }
        List<Game> pool = exact.isEmpty() ? fuzzy : exact;
        if (pool.isEmpty()) {
            return null;
        }

        // Время начала — обязательная проверка: одна пара команд может сыграть дважды
        // за окно, и без неё котировки уехали бы не на тот матч.
        Game best = null;
        long bestDiff = Long.MAX_VALUE;
        Game withoutKickoff = null;
        for (Game g : pool) {
            if (g.getKickoffAt() == null) {
                withoutKickoff = withoutKickoff == null ? g : null;
                continue;
            }
            long diff = Math.abs(Duration.between(g.getKickoffAt(), ev.kickoffUtc()).toMinutes());
            if (diff < bestDiff) {
                bestDiff = diff;
                best = g;
            }
        }
        if (best != null) {
            return bestDiff <= MAX_KICKOFF_DIFF_MINUTES ? best : null;
        }
        // Время есть только в базе у части матчей: берём единственный матч без времени,
        // а при нескольких не угадываем.
        return withoutKickoff;
    }

    /** Первое слово нормализованного названия команды — ключ индекса. */
    private static String firstToken(String name) {
        String normalized = Line4BetService.normalize(name);
        int space = normalized.indexOf(' ');
        return space < 0 ? normalized : normalized.substring(0, space);
    }

    /**
     * Матч для события Marathon, которого нет в базе. Так появляются будущие игры КХЛ,
     * ВХЛ, АХЛ и DEL: их больше взять неоткуда (NHL API отдаёт только NHL, фид КХЛ
     * отключён), а без строки в таблице {@code game} котировку сохранить не на что.
     *
     * <p>Создаём только лиги с историей ({@code playable}): по лиге без сыгранных
     * матчей ни форма команд, ни проходимость рынка не считаются, и подбор по ней
     * всё равно остался бы пустым. Повторная загрузка страницы обновляет тот же
     * матч по {@code externalId}, второй записи не появляется.
     *
     * @return созданный или найденный матч, либо {@code null}, если событие не наше
     */
    Game createGame(EventInfo ev, Set<String> playable) {
        String code = LEAGUE_CODES.get(leagueKey(ev.league()));
        if (code == null || !playable.contains(code)) {
            return null;
        }
        // Не создаём матчи в лигах с собственным фидом: NHL поставляет расписание
        // через NHL API, и создание из Marathon дало бы дубль.
        if (!CREATE_IN.contains(code)) {
            return null;
        }

        String externalId = EXTERNAL_PREFIX + ev.eventId();
        Optional<Game> known = gameRepo.findByExternalId(externalId);
        if (known.isPresent()) {
            return known.get();
        }

        String[] raw = rawTeams(ev);
        if (raw == null) {
            return null;
        }
        League league = directory.findOrCreateLeague(code, ev.league().replace('+', ' ').trim(),
                null, "MARATHON");
        Team home = findOrCreateTeam(league, raw[0]);
        Team away = findOrCreateTeam(league, raw[1]);
        if (home.getId() != null && home.getId().equals(away.getId())) {
            return null;
        }

        // Дата матча — по Москве: так ночная игра 01:00 не уезжает во вчерашний день.
        LocalDate playDate = ev.kickoffMsk().toLocalDate();
        Optional<Game> same = gameRepo.findFirstByLeagueCodeAndPlayDateAndHomeTeamAndAwayTeam(
                code, playDate, home, away);
        if (same.isPresent()) {
            Game existing = same.get();
            if (existing.getExternalId() == null) {
                existing.setExternalId(externalId);
                gameRepo.save(existing);
            }
            return existing;
        }

        Game game = new Game();
        game.setLeague(league);
        game.setSeason(NhlFeedService.seasonOf(playDate));
        game.setPlayDate(playDate);
        game.setKickoffAt(ev.kickoffUtc());
        game.setHomeTeam(home);
        game.setAwayTeam(away);
        game.setStatus(Game.SCHEDULED);
        game.setSource("MARATHON");
        game.setExternalId(externalId);
        return gameRepo.save(game);
    }

    /**
     * Команда лиги по имени с сайта. Первое сравнение — обычное «одно имя продолжает
     * другое» («Амур» и «Амур Хабаровск»). Если не подошло, ищем по слову, уникальному
     * для лиги: Marathon дописывает к клубу марку, город или прозвище («ЕРК Ингольштадт»,
     * «Ред Булл Мюнхен», «Левен Франкфурт», «Калгари Вранглерс»), тогда как в базе клуб
     * записан коротко («Ингольштадт», «Мюнхен», «Франкфурт Лёвен», «Калгари Wranglers»).
     * Без этого шага для такой команды заводилась новая запись без сыгранных матчей, и
     * прогноз по матчу переставал строиться вовсе.
     *
     * <p>Слово учитывается только когда встречается в лиге ровно один раз: «Динамо» есть
     * и в Минске, и в Москве, и по нему команды слились бы в одну.
     */
    private Team findOrCreateTeam(League league, String name) {
        String normalized = Line4BetService.normalize(name);
        List<Team> teams = teamRepo.findByLeagueCodeOrderByName(league.getCode());
        for (Team t : teams) {
            if (Line4BetService.sameTeam(Line4BetService.normalize(t.getName()), normalized)) {
                return t;
            }
        }
        Team byWord = matchByUniqueWord(teams, normalized);
        return byWord != null ? byWord : directory.findOrCreateTeam(league, name, null, null);
    }

    /**
     * Команда, найденная по слову, которое в этой лиге больше ни у кого не встречается.
     * Если разные команды подошли по разным словам, совпадение считаем неоднозначным.
     */
    static Team matchByUniqueWord(List<Team> teams, String normalized) {
        Team found = null;
        for (String word : normalized.split(" ")) {
            if (word.length() < MIN_MATCH_WORD) {
                continue;
            }
            Team hit = null;
            for (Team t : teams) {
                if (!hasWord(Line4BetService.normalize(t.getName()), word)) {
                    continue;
                }
                if (hit != null) {
                    hit = null;   // слово носит несколько команд — по нему не судим
                    break;
                }
                hit = t;
            }
            if (hit == null) {
                continue;
            }
            if (found != null && found != hit) {
                return null;
            }
            found = hit;
        }
        return found;
    }

    /** Встречается ли слово среди токенов названия. */
    private static boolean hasWord(String normalizedName, String word) {
        for (String token : normalizedName.split(" ")) {
            if (token.equals(word)) {
                return true;
            }
        }
        return false;
    }

    /** Сырые названия команд из имени события: в справочник идут они, а не нормализованные. */
    private static String[] rawTeams(EventInfo ev) {
        String name = ev.name();
        int dash = name.lastIndexOf(" - ");
        if (dash < 0) {
            return null;
        }
        String home = name.substring(0, dash).trim();
        String away = name.substring(dash + 3).trim();
        return home.isEmpty() || away.isEmpty() ? null : new String[]{home, away};
    }

    /** Ключ лиги из пути: в адресе пробел закодирован плюсом («Czech+Republic»). */
    private static String leagueKey(String raw) {
        return raw == null ? "" : raw.replace('+', ' ').trim().toLowerCase(Locale.ROOT);
    }

    /** Парсинг главной страницы: список событий. */
    List<EventInfo> parseList(String html) {
        List<EventInfo> result = new ArrayList<>();
        // Сплит по coupon-row блокам
        for (String block : html.split("(?=<div class=\"bg coupon-row\")")) {
            if (!block.contains("coupon-row")) continue;
            EventInfo ev = parseEventBlock(block);
            if (ev != null) result.add(ev);
        }
        return result;
    }

    /** Один блок события: извлекаем metadata + команды + время. */
    private EventInfo parseEventBlock(String block) {
        // Атрибуты из первого div.coupon-row
        String eventId = extractAttr(block, "data-event-eventId");
        String treeId = extractAttr(block, "data-event-treeId");
        String name = extractAttr(block, "data-event-name");
        String path = extractAttr(block, "data-event-path");
        String live = extractAttr(block, "data-live");

        if (name == null || !"false".equals(live)) return null;
        if (eventId == null || path == null) return null;

        // Команды: "Авангард - Амур"
        int dash = name.lastIndexOf(" - ");
        if (dash < 0) return null;
        String homeNorm = normalize(name.substring(0, dash));
        String awayNorm = normalize(name.substring(dash + 3));

        // Время МСК из date-wrapper
        String timeStr = extractDateWrapper(block);
        LocalDateTime kickoffMsk = parseDateWrapper(timeStr);
        if (kickoffMsk == null) return null;

        // Лига из path: Ice+Hockey/KHL/...
        String league = path.contains("/") ? path.split("/")[1] : "";

        return new EventInfo(eventId, treeId, homeNorm, awayNorm, league,
                kickoffMsk, kickoffMsk.minusHours(MSK_OFFSET_HOURS),
                "/su/betting/" + path, name, block);
    }

    /** Извлечь один атрибут из HTML. */
    private String extractAttr(String html, String attrName) {
        Matcher m = Pattern.compile(attrName + "=\"([^\"]*)\"").matcher(html);
        return m.find() ? m.group(1) : null;
    }

    /** Извлечь первый date-wrapper из блока. */
    private String extractDateWrapper(String block) {
        Matcher m = P_DATE_WRAPPER.matcher(block);
        return m.find() ? m.group(1).trim() : null;
    }

    /**
     * Время начала матча по Москве из {@code date-wrapper}.
     *
     * <p>Формата два: «14:30» — сегодня, «07 дек 01:00» — конкретный день. Года в выдаче
     * нет, поэтому он достраивается ближайшим подходящим: страница линии показывает только
     * предстоящие матчи, значит дата не может быть раньше вчера. Так декабрьский матч,
     * спарсенный в январе, попадает в декабрь следующего года, а не в уже прошедший.
     *
     * @param nowMsk текущее время по Москве — параметр ради проверяемости метода в тестах
     */
    LocalDateTime parseDateWrapper(String timeStr, LocalDateTime nowMsk) {
        if (timeStr == null || timeStr.isBlank()) {
            return null;
        }
        String trimmed = timeStr.trim();

        Matcher dm = P_DATE_WRAPPER_DAY.matcher(trimmed);
        if (dm.find()) {
            Integer month = MONTHS.get(dm.group(2).toLowerCase(Locale.ROOT));
            if (month == null) {
                return null;
            }
            LocalDateTime msk = LocalDateTime.of(nowMsk.getYear(), month,
                    Integer.parseInt(dm.group(1)),
                    Integer.parseInt(dm.group(3)), Integer.parseInt(dm.group(4)));
            if (msk.toLocalDate().isBefore(nowMsk.toLocalDate().minusDays(1))) {
                msk = msk.plusYears(1);
            }
            return msk;
        }

        Matcher tm = P_TIME_ONLY.matcher(trimmed);
        if (tm.find()) {
            LocalDateTime msk = nowMsk.toLocalDate().atTime(
                    Integer.parseInt(tm.group(1)), Integer.parseInt(tm.group(2)));
            // Без даты показывается только сегодняшний день; если время уже далеко в
            // прошлом, страница имела в виду завтрашний матч.
            return msk.isBefore(nowMsk.minusHours(2)) ? msk.plusDays(1) : msk;
        }
        return null;
    }

    LocalDateTime parseDateWrapper(String timeStr) {
        return parseDateWrapper(timeStr, LocalDateTime.now(MSK));
    }

    /**
     * Разбор коэффициентов из HTML: ищет все ячейки {@code td} с {@code data-selection-key}
     * и превращает подходящие в наши ставки. Работает одинаково для блока события на
     * главной странице и для страницы матча — разметка ячеек там одна и та же.
     */
    List<OddsLine> parseSelections(String html, Game game) {
        List<OddsLine> lines = new ArrayList<>();
        for (String td : html.split("(?=<td)")) {
            if (!td.contains("<td") || !td.contains("data-selection-key=")) {
                continue;
            }
            String key = extractValue(td, "data-selection-key");
            String price = extractValue(td, "data-selection-price");
            if (key == null || price == null) {
                continue;
            }
            BigDecimal coef;
            try {
                coef = new BigDecimal(price);
            } catch (NumberFormatException e) {
                continue;
            }
            if (coef.compareTo(BigDecimal.ONE) <= 0) {
                continue;
            }
            String selKey = key.contains("@") ? key.substring(key.lastIndexOf('@') + 1) : key;
            OddsLine line = toLine(game, selKey, coef, extractLineFromText(td));
            if (line != null) {
                lines.add(line);
            }
        }
        return lines;
    }

    /**
     * Одна ячейка коэффициентов → наша ставка, либо {@code null}, если рынок в нашей
     * статистике не участвует (двойной шанс, периоды, азиатские линии с возвратом,
     * точный счёт и прочее).
     *
     * @param textLine линия, напечатанная в тексте ячейки — нужна для форы, в тотале
     *                 она есть в самом ключе и надёжнее
     */
    private OddsLine toLine(Game game, String selKey, BigDecimal coef, BigDecimal textLine) {
        if (selKey.equals("Result.1")) {
            return line(game, "MATCH_RESULT", "HOME_WIN", BINARY_LINE, coef, null);
        }
        if (selKey.equals("Result.draw")) {
            return line(game, "MATCH_RESULT", "DRAW", BINARY_LINE, coef, null);
        }
        if (selKey.equals("Result.3")) {
            return line(game, "MATCH_RESULT", "AWAY_WIN", BINARY_LINE, coef, null);
        }

        // Индивидуальный тотал команды: «Total_Goals_(First_Team)0.Over_2». Линия в ключе,
        // команда — в имени рынка (First/Second = хозяева/гости), направление — Over/Under.
        // Отсечки по периодам («..._From_1_to_...») под шаблон не подпадают.
        if (selKey.startsWith("Total_Goals_(First_Team)") || selKey.startsWith("Total_Goals_(Second_Team)")) {
            Matcher tm = P_TEAM_TOTAL_KEY.matcher(selKey);
            if (!tm.find()) {
                return null;
            }
            String teamRef = "First".equals(tm.group(1)) ? "HOME" : "AWAY";
            String side = "Over".equals(tm.group(2)) ? "OVER" : "UNDER";
            return line(game, "TEAM_TOTAL", side, scale(tm.group(3)), coef, teamRef);
        }

        // Тотал матча: линия в ключе (Total_GoalsN.Over_5.5). Индивидуальные тоталы
        // разобраны выше, поэтому здесь они отсекаются по вхождению «Team».
        if (selKey.startsWith("Total_Goals") && !selKey.contains("Team")) {
            Matcher om = P_TOTAL_OVER_KEY.matcher(selKey);
            if (om.find()) {
                return line(game, "TOTAL", "OVER", scale(om.group(1)), coef, null);
            }
            Matcher um = P_TOTAL_UNDER_KEY.matcher(selKey);
            if (um.find()) {
                return line(game, "TOTAL", "UNDER", scale(um.group(1)), coef, null);
            }
            return null;
        }

        // Фора. На сайте линия хозяев печатается «(-1.5)», а линия гостей «(+1.5)»,
        // то есть это одна и та же фора, записанная с разных сторон. В базе по договору
        // хранится фора хозяев, поэтому для гостей знак разворачиваем.
        if (selKey.startsWith("To_Win_Match_With_Handicap")) {
            if (textLine == null) {
                return null;
            }
            BigDecimal homeLine = scale(textLine.toPlainString());
            if (P_HANDICAP_H_KEY.matcher(selKey).find()) {
                return line(game, "HANDICAP", "HOME", homeLine, coef, null);
            }
            if (P_HANDICAP_A_KEY.matcher(selKey).find()) {
                return line(game, "HANDICAP", "AWAY", homeLine.negate(), coef, null);
            }
            return null;
        }

        // «Обе забьют» только матча: «Both_Teams_To_Score_-_1st_Period.yes» — другой рынок.
        if (selKey.equals("Both_Teams_To_Score.yes")) {
            return line(game, "BOTH_SCORE", "OVER", BINARY_LINE, coef, null);
        }
        if (selKey.equals("Both_Teams_To_Score.no")) {
            return line(game, "BOTH_SCORE", "UNDER", BINARY_LINE, coef, null);
        }
        return null;
    }

    private OddsLine line(Game game, String market, String side, BigDecimal line, BigDecimal coef, String teamRef) {
        return new OddsLine(game, bookmaker, market, side, line, coef, teamRef);
    }

    /** Линия всегда в двух знаках: 4.5 → 4.50, иначе ключи рынка не совпадут с ScorePicks. */
    private static BigDecimal scale(String raw) {
        return new BigDecimal(raw).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** Извлечь значение атрибута. */
    private String extractValue(String html, String attr) {
        Matcher m = Pattern.compile(attr + "=\"([^\"]*)\"").matcher(html);
        return m.find() ? m.group(1) : null;
    }

    /** Извлечь линию из текста <td> (число в скобках). */
    private BigDecimal extractLineFromText(String td) {
        // Берём текст до первого <span
        int span = td.indexOf("<span");
        String text = span >= 0 ? td.substring(0, span) : td;
        Matcher m = P_LINE_FROM_TEXT.matcher(text);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /** Удалить старые котировки Marathon для матча и записать новые. */
    private int saveLines(Game game, List<OddsLine> allLines) {
        // Удаляем только котировки Marathon: линии архива (BetCity, Fonbet) того же матча
        // остаются и участвуют в сравнении цен.
        List<OddsLine> stale = oddsRepo.findByGameId(game.getId()).stream()
                .filter(o -> bookmaker.equals(o.getBookmaker()))
                .toList();
        if (!stale.isEmpty()) {
            oddsRepo.deleteAll(stale);
        }

        // Одна и та же ставка приходит и с главной страницы, и со страницы матча, а на
        // странице матча линия бывает в нескольких вариантах. Оставляем одну запись на
        // ставку с наименьшим коэффициентом — более осторожная оценка, как в архиве.
        Map<String, OddsLine> best = new LinkedHashMap<>();
        for (OddsLine line : allLines) {
            String key = line.getMarket() + "|" + line.getSide() + "|" + line.getLine().toPlainString()
                    + "|" + (line.getTeamRef() == null ? "" : line.getTeamRef());
            OddsLine prev = best.get(key);
            if (prev == null || line.getCoef().compareTo(prev.getCoef()) < 0) {
                best.put(key, line);
            }
        }
        if (best.isEmpty()) {
            return 0;
        }
        // capturedAt = момент загрузки: для ещё не начавшегося матча это и есть «текущая
        // линия сайта», по ней подбор ставок и покажет коэффициент.
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        best.values().forEach(o -> o.setCapturedAt(now));
        oddsRepo.saveAll(best.values());
        return best.size();
    }

    /** Загрузка страницы. */
    private String fetchPage(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 "
                        + "Safari/537.36")
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new RuntimeException("HTTP " + response.statusCode() + " для " + path);
        }
        return new String(response.body(), StandardCharsets.UTF_8);
    }

    private void sleepBetweenRequests() {
        if (pauseMs <= 0) return;
        try {
            Thread.sleep(pauseMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Нормализация имени команды — то же правило, что у архива line4bet: Marathon
     * подписывает команды так же («Амур», «Динамо Москва»), а дамп может хранить
     * с городом или сокращением, поэтому сравниваем приведённые токены.
     */
    static String normalize(String name) {
        return Line4BetService.normalize(name);
    }

    /** Результат обновления. */
    public record RefreshResult(int totalEvents, int matched, int created, int eventPages,
                                int totalLines, String error) {
        public String describe() {
            return "событий " + totalEvents + ", сопоставлено " + matched
                    + (created > 0 ? ", создано " + created : "")
                    + ", страниц матчей " + eventPages + ", линий " + totalLines
                    + (error.isEmpty() ? "" : ", ошибок: " + error);
        }
    }

    /** Информация об одном событии страницы линии. */
    record EventInfo(String eventId, String treeId, String home, String away,
                     String league, LocalDateTime kickoffMsk, LocalDateTime kickoffUtc,
                     String eventPagePath, String name, String block) {
    }
}
