package ru.hockey.stats.feed;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import ru.hockey.stats.calc.ScorePicks;
import ru.hockey.stats.domain.Game;
import ru.hockey.stats.domain.League;
import ru.hockey.stats.domain.OddsLine;
import ru.hockey.stats.domain.Team;
import ru.hockey.stats.repo.GameRepository;
import ru.hockey.stats.repo.OddsLineRepository;
import ru.hockey.stats.repo.TeamRepository;
import ru.hockey.stats.service.DirectoryService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Реальные букмекерские котировки Marathon через внутренний JSON API линии.
 *
 * <p>Источник: {@code /eag/event-line/api/v1/sports/by-slug/all-tournaments/prematch}
 * (прематч хоккея) и {@code /eag/event-line/api/v1/events/{treeId}} (полный набор рынков).
 * API не требует ключа и отдаёт будущие матчи вместе с коэффициентами.
 *
 * <p>Обязательные заголовки API: {@code Accept-Language}, {@code X-PAN-SOURCE},
 * {@code X-PAN-TARGET}, {@code X-PAN-VERSION}. Без них сервер отвечает 400.
 *
 * <p>Коэффициент в ответе хранится дробью {@code price={n,d}} и переводится в десятичный
 * по формуле {@code n/d + 1} — так его считает и сам сайт Marathon.
 *
 * <p>Рынки качаем батчем {@code POST /events} с телом {@code {"eventTreeIds":[...]}}:
 * одиночный {@code GET /events/{treeId}} на серии запросов то отвечает 307 без Location,
 * то отдаёт страницу антибот-проверки под видом 200. Батч закрывает несколько десятков
 * матчей одним ответом за десятки миллисекунд; ответы API на HTTP/1.1 уходят в тот же
 * 307, поэтому клиент явно договаривается о HTTP/2, а неудачную попытку повторяем.
 *
 * <p>Схема работы:
 * <ol>
 *   <li>Загружаем прематч-линию хоккея, извлекаем события (команды, время UTC, лига).</li>
 *   <li>Сопоставляем с матчами в базе по паре команд + дате.</li>
 *   <li>Для сопоставленных матчей батчем загружаем полный набор рынков событий.</li>
 *   <li>Котируемся в odds_line с bookmaker='Marathon', capturedAt=now().</li>
 * </ol>
 *
 * <p>Поддерживаемые рынки (совпадают с линиями ScorePicks):
 * <ul>
 *   <li>MATCH_RESULT (HOME_WIN / DRAW / AWAY_WIN) — линия 0.50</li>
 *   <li>TOTAL (OVER/UNDER) — линии 4.5, 5.5, 6.5</li>
 *   <li>TEAM_TOTAL (OVER/UNDER) — линии 1.5, 2.5, 3.5, 4.5</li>
 *   <li>HANDICAP (HOME/AWAY) — линии -1.5, -0.5, +0.5, +1.5</li>
 * </ul>
 *
 * <p>Настраивается в application.yml:
 * <pre>
 * feed:
 *   marathon:
 *     enabled: true
 *     base-url: https://www.marathonbet.ru
 *     api-path: /eag/event-line/api/v1
 *     pan-version: 2.8.6
 *     sport-slug: ice-hockey
 *     full-snapshot: true
 *     bookmaker: Marathon
 *     event-details: true      # качать полные рынки событий
 *     batch-size: 25           # событий в одном запросе POST /events
 *     retries: 2               # повторов на запрос при 307 и антибот-странице
 *     pause-ms: 250
 *     horizon-days: 21
 * </pre>
 */
@Service
public class MarathonLiveFeedService {

    private static final Logger log = LoggerFactory.getLogger(MarathonLiveFeedService.class);

    /** Часовой пояс выдачи Marathon: вся линия печатается по Москве. */
    private static final ZoneOffset MSK = ZoneOffset.ofHours(3);
    private static final BigDecimal BINARY_LINE = new BigDecimal("0.50");

    /**
     * Максимальное расхождение времени начала (минут) между событием Marathon и матчем
     * в базе, при котором они считаются одной игрой.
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

    /** Число в названии селекшена: «Больше 5.5», «Меньше 6». */
    private static final Pattern P_NUMBER = Pattern.compile("([-+]?\\d+(?:[.,]\\d+)?)");
    /** Линия форы в скобках: «Адмирал (-1.5)», «Амур (+1)». */
    private static final Pattern P_HANDICAP = Pattern.compile("\\(([-+]?\\d+(?:[.,]\\d+)?)\\)");

    /**
     * Чемпионаты Marathon (champSlug) → коды лиг в нашей базе. Создавать матчи разрешено
     * только там, где уже есть история (см. {@link #refresh()}), иначе прогноз не построить:
     * все семь методов считают форму по сыгранным матчам лиги.
     */
    private static final Map<String, String> LEAGUE_CODES = Map.ofEntries(
            Map.entry("nhl", "NHL"),
            Map.entry("khl", "KHL"),
            Map.entry("vhl", "VHL"),
            Map.entry("ahl", "AHL"),
            Map.entry("del", "DEL"),
            Map.entry("germany", "DEL"),
            Map.entry("liiga", "LIIGA"),
            Map.entry("finland", "LIIGA"),
            Map.entry("shl", "SHL"),
            Map.entry("sweden", "SHL"),
            // Чешская экстралига: история уже лежит в базе (перенесена из OTHER миграцией
            // V15), поэтому матчи из линии можно заводить и играть по ним подбор.
            Map.entry("czech-republic", "CZE"),
            Map.entry("czech", "CZE"),
            Map.entry("extraliga", "CZE"),
            Map.entry("czech-extraliga", "CZE"));

    /**
     * Лиги, в которых Marathon разрешено заводить новые матчи. NHL сюда не входит:
     * его расписание приходит из NHL API, и созданная из линии копия стала бы дублем
     * того же матча с отдельным набором котировок.
     */
    private static final Set<String> CREATE_IN = Set.of("KHL", "VHL", "AHL", "DEL", "LIIGA", "SHL", "CZE");

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            // API на HTTP/1.1 отвечает 307 на POST /events без Location, поэтому
            // договариваемся о HTTP/2 явно, а не полагаемся на согласование ALPN.
            .version(HttpClient.Version.HTTP_2)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final ObjectMapper mapper = new ObjectMapper();

    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;
    private final TeamRepository teamRepo;
    private final DirectoryService directory;

    @Value("${feed.marathon.base-url:https://www.marathonbet.ru}")
    private String baseUrl;

    @Value("${feed.marathon.api-path:/eag/event-line/api/v1}")
    private String apiPath;

    @Value("${feed.marathon.pan-version:2.8.6}")
    private String panVersion = "2.8.6";

    @Value("${feed.marathon.sport-slug:ice-hockey}")
    private String sportSlug = "ice-hockey";

    @Value("${feed.marathon.full-snapshot:true}")
    private boolean fullSnapshot = true;

    @Value("${feed.marathon.bookmaker:Marathon}")
    private String bookmaker = "Marathon";

    @Value("${feed.marathon.event-details:true}")
    private boolean eventDetails;

    /** Сколько событий просить одним запросом {@code POST /events}. */
    @Value("${feed.marathon.batch-size:25}")
    private int batchSize = 25;

    /**
     * Повторы запроса: API под нагрузкой изредка отвечает 307 без Location или отдаёт
     * страницу антибот-проверки с кодом 200. Повтор через паузу обычно проходит.
     */
    @Value("${feed.marathon.retries:2}")
    private int retries = 2;

    @Value("${feed.marathon.pause-ms:250}")
    private long pauseMs = 250;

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
        JsonNode root;
        try {
            root = fetchJson(listPath());
        } catch (Exception e) {
            log.error("Marathon API: не удалось загрузить линию {}: {}", listPath(), e.getMessage());
            return new RefreshResult(0, 0, 0, 0, 0, e.getMessage());
        }

        List<EventInfo> events = parseEvents(root);
        if (events.isEmpty()) {
            log.warn("Marathon API: в линии не найдено событий");
            return new RefreshResult(0, 0, 0, 0, 0, "нет событий");
        }

        // Индекс матчей базы по первому слову имени домашней команды
        Map<String, List<Game>> gameIndex = buildGameIndex();
        // Матч можно создать только в лиге с историей: без сыгранных матчей не построить
        // ни форму команд, ни проходимость рынка, и подбор по такой лиге был бы пуст.
        Set<String> playable = leaguesWithHistory();
        int matched = 0, created = 0;
        // Событие → его матчи в базе. Ключ — treeId, потому что рынки запрашиваются
        // по нему; один матч может получить несколько событий, если линия печатает
        // игру в нескольких блоках, — тогда рынки сливаются в saveLines.
        Map<Long, Target> targets = new LinkedHashMap<>();

        for (EventInfo ev : events) {
            Game game = chooseGame(gameIndex, ev);
            if (game == null) {
                Creation creation = createGame(ev, playable);
                if (creation == null) {
                    continue;
                }
                game = creation.game();
                // Событие уже заведено прошлой загрузкой (найдено по external_id или
                // по паре команд с датой) — это сопоставление, а не новый матч.
                if (creation.created()) {
                    created++;
                }
                matched++;
                // Одно и то же событие линия печатает в нескольких блоках; без индекса
                // второй блок создал бы второй матч на ту же игру.
                gameIndex.computeIfAbsent(firstToken(ev.home()), k -> new ArrayList<>()).add(game);
            } else {
                matched++;
            }
            if (eventDetails) {
                Target target = targets.computeIfAbsent(ev.treeId(), k -> new Target(ev, new ArrayList<>()));
                if (!target.games().contains(game)) {
                    target.games().add(game);
                }
            }
        }

        Map<Game, List<OddsLine>> linesByGame = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        int eventPages = eventDetails ? fetchMarkets(targets, linesByGame, errors) : 0;

        int totalLines = 0;
        for (Map.Entry<Game, List<OddsLine>> entry : linesByGame.entrySet()) {
            totalLines += saveLines(entry.getKey(), entry.getValue());
        }

        String errorStr = errors.isEmpty() ? "" : String.join("; ", errors);
        log.info("Marathon API: событий {}, сопоставлено {}, создано {}, событий с рынками {}, линий {}, ошибок {}",
                events.size(), matched, created, eventPages, totalLines, errors.size());
        return new RefreshResult(events.size(), matched, created, eventPages, totalLines, errorStr);
    }

    /**
     * Рынки для сопоставленных событий, батчами по {@link #batchSize}. Скачивание
     * поштучно не годится: одиночный {@code GET /events/{treeId}} на серии запросов
     * отвечает 307 без Location или HTML антибот-проверки, и линия остаётся пустой.
     * Батч на десятки идентификаторов приходит одним JSON за десятки миллисекунд.
     *
     * <p>Если батч так и не поднялся, события чанка пробуем одиночными запросами:
     * один из них может пройти, и лучше потерять часть линий, чем весь чанк.
     *
     * @return число событий, из которых удалось разобрать рынки
     */
    private int fetchMarkets(Map<Long, Target> targets, Map<Game, List<OddsLine>> linesByGame,
                             List<String> errors) {
        List<Long> treeIds = new ArrayList<>(targets.keySet());
        int parsed = 0;
        for (List<Long> chunk : partition(treeIds, Math.max(1, batchSize))) {
            JsonNode events = null;
            Exception batchError = null;
            try {
                events = postJson(eventsPath(), batchBody(chunk)).path("events");
            } catch (Exception e) {
                batchError = e;
                log.warn("Marathon API: батч из {} событий не поднялся: {}", chunk.size(), e.getMessage());
            }

            for (Long treeId : chunk) {
                Target target = targets.get(treeId);
                JsonNode event = events == null ? null : events.path(String.valueOf(treeId));
                if (event != null && event.isMissingNode()) {
                    event = null;
                }
                if (event == null && batchError != null) {
                    try {
                        event = fetchJson(eventsPath() + "/" + treeId);
                    } catch (Exception e) {
                        errors.add(target.event().name() + ": " + e.getMessage());
                        continue;
                    }
                }
                if (event == null) {
                    errors.add(target.event().name() + ": нет в ответе батча");
                    continue;
                }
                parsed++;
                for (Game game : target.games()) {
                    linesByGame.computeIfAbsent(game, k -> new ArrayList<>())
                            .addAll(parseMarkets(event, game));
                }
            }
            sleepBetweenRequests();
        }
        return parsed;
    }

    /** Адрес рынков событий: {@code GET {api}/events/{treeId}} и {@code POST {api}/events}. */
    private String eventsPath() {
        return apiPath + "/events";
    }

    /** Тело батч-запроса рынков. */
    static String batchBody(List<Long> treeIds) {
        StringBuilder body = new StringBuilder("{\"eventTreeIds\":[");
        for (int i = 0; i < treeIds.size(); i++) {
            if (i > 0) {
                body.append(',');
            }
            body.append(treeIds.get(i));
        }
        return body.append("]}").toString();
    }

    /** Разбиение списка на куски не длиннее {@code size}. */
    static <T> List<List<T>> partition(List<T> items, int size) {
        List<List<T>> chunks = new ArrayList<>();
        for (int from = 0; from < items.size(); from += size) {
            chunks.add(new ArrayList<>(items.subList(from, Math.min(items.size(), from + size))));
        }
        return chunks;
    }

    private String listPath() {
        return apiPath + "/sports/by-slug/all-tournaments/prematch?sportSlug=" + sportSlug
                + (fullSnapshot ? "&fullSnapshot=true" : "");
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
     * всё равно остался бы пустым. Повторная загрузка линии обновляет тот же
     * матч по {@code externalId}, второй записи не появляется.
     *
     * @return матч и признак того, что строка заведена впервые; {@code null}, если
     *         событие не наше (чужая лига или одна и та же команда с обеих сторон)
     */
    Creation createGame(EventInfo ev, Set<String> playable) {
        String code = LEAGUE_CODES.get(leagueKey(ev.leagueKey()));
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
            return new Creation(known.get(), false);
        }

        League league = directory.findOrCreateLeague(code, ev.leagueName().trim(),
                null, "MARATHON");
        Team home = findOrCreateTeam(league, ev.rawHome());
        Team away = findOrCreateTeam(league, ev.rawAway());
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
            return new Creation(existing, false);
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
        return new Creation(gameRepo.save(game), true);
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

    /** Ключ лиги из API: champSlug в нижнем регистре. */
    private static String leagueKey(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    /** Разбор прематч-линии: список событий. */
    List<EventInfo> parseEvents(JsonNode root) {
        List<EventInfo> result = new ArrayList<>();
        JsonNode itemMap = root.path("itemMap");
        if (!itemMap.isObject()) {
            return result;
        }
        Iterator<Map.Entry<String, JsonNode>> it = itemMap.fields();
        while (it.hasNext()) {
            JsonNode tournament = it.next().getValue().path("tournament");
            if (!tournament.isObject()) {
                continue;
            }
            String champSlug = text(tournament.path("seo").path("champSlug"));
            String leagueName = text(tournament.path("name"));
            JsonNode prematch = tournament.path("prematchEvents");
            if (!prematch.isArray()) {
                continue;
            }
            for (JsonNode ev : prematch) {
                EventInfo info = parseEvent(ev, champSlug, leagueName);
                if (info != null) {
                    result.add(info);
                }
            }
        }
        return result;
    }

    /** Одно событие линии: команды, время начала, лига. */
    EventInfo parseEvent(JsonNode ev, String champSlug, String leagueName) {
        long eventId = ev.path("eventId").asLong(0);
        long treeId = ev.path("treeId").asLong(0);
        long displayTime = ev.path("displayTime").asLong(0);
        String rawHome = text(ev.path("homeTeam").path("members").path(0).path("name"));
        String rawAway = text(ev.path("awayTeam").path("members").path(0).path("name"));
        if (eventId == 0 || treeId == 0 || displayTime == 0 || rawHome.isEmpty() || rawAway.isEmpty()) {
            return null;
        }
        LocalDateTime kickoffUtc = LocalDateTime.ofInstant(Instant.ofEpochMilli(displayTime), ZoneOffset.UTC);
        LocalDateTime kickoffMsk = kickoffUtc.plusHours(MSK.getTotalSeconds() / 3600);
        return new EventInfo(eventId, treeId, normalize(rawHome), normalize(rawAway),
                rawHome, rawAway, champSlug, leagueName,
                kickoffMsk, kickoffUtc, text(ev.path("seo").path("matchSlug")), text(ev.path("name")));
    }

    /**
     * Разбор полного набора рынков события. Коэффициент Marathon хранится дробью
     * {@code price={n,d}}; десятичный коэффициент равен {@code n/d + 1}.
     */
    List<OddsLine> parseMarkets(JsonNode event, Game game) {
        List<OddsLine> lines = new ArrayList<>();
        JsonNode markets = event.path("markets");
        if (!markets.isObject()) {
            return lines;
        }
        String home = normalize(text(event.path("homeTeam").path("members").path(0).path("name")));
        String away = normalize(text(event.path("awayTeam").path("members").path(0).path("name")));

        for (JsonNode market : markets) {
            String model = text(market.path("model"));
            JsonNode selections = market.path("selections");
            if (!selections.isObject()) {
                continue;
            }
            for (JsonNode sel : selections) {
                BigDecimal coef = coef(sel);
                if (coef == null) {
                    continue;
                }
                OddsLine line = toLine(game, model, text(sel.path("name")), coef, home, away);
                if (line != null) {
                    lines.add(line);
                }
            }
        }
        return lines;
    }

    /**
     * Один селекшен → наша ставка, либо {@code null}, если рынок в нашей статистике
     * не участвует (двойной шанс, периоды, азиатские линии с возвратом и прочее).
     */
    private OddsLine toLine(Game game, String model, String selName, BigDecimal coef,
                            String home, String away) {
        String normalized = normalize(selName);
        switch (model) {
            case "MTCH_R": {
                if (normalized.contains("ничья")) {
                    return line(game, "MATCH_RESULT", "DRAW", BINARY_LINE, coef, null);
                }
                Boolean isHome = teamSide(normalized, home, away);
                if (isHome == null) {
                    return null;
                }
                return line(game, "MATCH_RESULT", isHome ? "HOME_WIN" : "AWAY_WIN",
                        BINARY_LINE, coef, null);
            }
            case "MTCH_TTLG": {
                BigDecimal line = parseNumber(selName);
                if (line == null || !ScorePicks.MATCH_TOTAL_LINES.contains(scale(line.toPlainString()))) {
                    return null;
                }
                String side = sideOf(normalized);
                return side == null ? null : line(game, "TOTAL", side, scale(line.toPlainString()), coef, null);
            }
            case "MTCH_T1TTLG":
            case "MTCH_T2TTLG": {
                BigDecimal line = parseNumber(selName);
                if (line == null || !ScorePicks.TEAM_TOTAL_LINES.contains(scale(line.toPlainString()))) {
                    return null;
                }
                String side = sideOf(normalized);
                if (side == null) {
                    return null;
                }
                String teamRef = "MTCH_T1TTLG".equals(model) ? "HOME" : "AWAY";
                return line(game, "TEAM_TOTAL", side, scale(line.toPlainString()), coef, teamRef);
            }
            case "MTCH_T12G": {
                // «Обе забьют»: отдельная модель с селекшенами «Да»/«Нет».
                String side = normalized.contains("нет") ? "UNDER"
                        : normalized.contains("да") ? "OVER" : null;
                return side == null ? null
                        : line(game, "BOTH_SCORE", side, BINARY_LINE, coef, null);
            }
            case "MTCH_HB": {
                BigDecimal raw = parseHandicap(selName);
                if (raw == null) {
                    return null;
                }
                Boolean isHome = teamSide(normalized, home, away);
                if (isHome == null) {
                    return null;
                }
                // На сайте линия хозяев и гостей — одна и та же фора с разных сторон.
                // В базе по договору хранится фора хозяев, поэтому для гостей знак
                // разворачиваем.
                BigDecimal line = isHome ? raw : raw.negate();
                if (!ScorePicks.HANDICAP_LINES.contains(scale(line.toPlainString()))) {
                    return null;
                }
                return line(game, "HANDICAP", isHome ? "HOME" : "AWAY", scale(line.toPlainString()), coef, null);
            }
            default:
                return null;
        }
    }

    /** Коэффициент из дроби {@code price={n,d}}: {@code n/d + 1}. */
    private BigDecimal coef(JsonNode sel) {
        JsonNode price = sel.path("coeff").path("price");
        if (!price.has("n") || !price.has("d")) {
            return null;
        }
        BigDecimal n = price.path("n").decimalValue();
        BigDecimal d = price.path("d").decimalValue();
        if (d.signum() == 0) {
            return null;
        }
        BigDecimal coef = n.divide(d, 6, RoundingMode.HALF_UP)
                .add(BigDecimal.ONE)
                .setScale(2, RoundingMode.HALF_UP);
        return coef.compareTo(BigDecimal.ONE) > 0 ? coef : null;
    }

    /** Число из названия селекшена: «Больше 5.5» → 5.5, «Меньше 6» → 6. */
    static BigDecimal parseNumber(String text) {
        Matcher m = P_NUMBER.matcher(text);
        BigDecimal last = null;
        while (m.find()) {
            try {
                last = new BigDecimal(m.group(1).replace(',', '.'));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return last;
    }

    /** Линия форы из скобок: «Адмирал (-1.5)» → -1.5. */
    static BigDecimal parseHandicap(String text) {
        Matcher m = P_HANDICAP.matcher(text);
        if (!m.find()) {
            return null;
        }
        try {
            return new BigDecimal(m.group(1).replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Направление тотала: «больше» → OVER, «меньше» → UNDER. */
    private static String sideOf(String normalized) {
        if (normalized.contains("больше")) {
            return "OVER";
        }
        if (normalized.contains("меньше")) {
            return "UNDER";
        }
        return null;
    }

    /**
     * Чья это сторона: {@code true} — хозяева, {@code false} — гости, {@code null} —
     * неоднозначно. Сравниваем нормализованные имена, потому что сайт подписывает
     * селекшены полным названием команды («Адмирал (победа)»).
     */
    private static Boolean teamSide(String normalizedSel, String home, String away) {
        boolean isHome = home.length() > 1 && normalizedSel.contains(home);
        boolean isAway = away.length() > 1 && normalizedSel.contains(away);
        if (isHome == isAway) {
            return null;
        }
        return isHome;
    }

    private OddsLine line(Game game, String market, String side, BigDecimal line, BigDecimal coef, String teamRef) {
        return new OddsLine(game, bookmaker, market, side, line, coef, teamRef);
    }

    /** Линия всегда в двух знаках: 4.5 → 4.50, иначе ключи рынка не совпадут с ScorePicks. */
    private static BigDecimal scale(String raw) {
        return new BigDecimal(raw).setScale(2, RoundingMode.HALF_UP);
    }

    /** Удалить старые котировки Marathon для матча и записать новые. */
    private int saveLines(Game game, List<OddsLine> allLines) {
        if (allLines.isEmpty()) {
            return 0;
        }
        // Удаляем только котировки Marathon: линии архива (BetCity, Fonbet) того же матча
        // остаются и участвуют в сравнении цен.
        List<OddsLine> stale = oddsRepo.findByGameId(game.getId()).stream()
                .filter(o -> bookmaker.equals(o.getBookmaker()))
                .toList();
        if (!stale.isEmpty()) {
            oddsRepo.deleteAll(stale);
        }

        // Одна и та же ставка приходит в нескольких вариантах. Оставляем одну запись
        // на ставку с наименьшим коэффициентом — более осторожная оценка, как в архиве.
        Map<String, OddsLine> best = new LinkedHashMap<>();
        for (OddsLine line : allLines) {
            String key = line.getMarket() + "|" + line.getSide() + "|" + line.getLine().toPlainString()
                    + "|" + (line.getTeamRef() == null ? "" : line.getTeamRef());
            OddsLine prev = best.get(key);
            if (prev == null || line.getCoef().compareTo(prev.getCoef()) < 0) {
                best.put(key, line);
            }
        }
        // capturedAt = момент загрузки: для ещё не начавшегося матча это и есть «текущая
        // линия сайта», по ней подбор ставок и покажет коэффициент.
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        best.values().forEach(o -> o.setCapturedAt(now));
        oddsRepo.saveAll(best.values());
        return best.size();
    }

    /** GET JSON API. */
    private JsonNode fetchJson(String path) throws Exception {
        return sendJson(request(path).GET().build(), path);
    }

    /** POST JSON API с телом {@code body}. */
    private JsonNode postJson(String path, String body) throws Exception {
        HttpRequest request = request(path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return sendJson(request, "POST " + path);
    }

    /** Общие заголовки API: без {@code X-PAN-*} сервер отвечает 400. */
    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Accept", "application/json")
                .header("Accept-Language", "ru")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 "
                        + "Safari/537.36")
                .header("X-PAN-SOURCE", "BROWSER")
                .header("X-PAN-TARGET", "REDESIGN_WEB")
                .header("X-PAN-VERSION", panVersion)
                .timeout(Duration.ofSeconds(30));
    }

    /**
     * Отправка запроса с повторами. Повторяем не только сетевые сбои и коды не-200:
     * антибот-проверка приходит с кодом 200 и HTML в теле, и без проверки тела она
     * выглядела бы как событие без рынков.
     */
    private JsonNode sendJson(HttpRequest request, String label) throws Exception {
        Exception last = null;
        int attempts = Math.max(1, retries + 1);
        for (int attempt = 1; attempt <= attempts; attempt++) {
            if (attempt > 1) {
                pause(attempt - 1L);
            }
            try {
                HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                byte[] body = response.body();
                if (response.statusCode() == 200 && looksJson(body)) {
                    return mapper.readTree(body);
                }
                last = new RuntimeException(response.statusCode() == 200
                        ? "не JSON (антибот-проверка) для " + label
                        : "HTTP " + response.statusCode() + " для " + label);
            } catch (Exception e) {
                last = e;
            }
        }
        throw last;
    }

    /** Тело ответа похоже на JSON-объект или массив, а не на HTML-заглушку. */
    private static boolean looksJson(byte[] body) {
        for (byte b : body) {
            if (b == ' ' || b == '\n' || b == '\r' || b == '\t') {
                continue;
            }
            return b == '{' || b == '[';
        }
        return false;
    }

    private void pause(long seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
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

    private static String text(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? "" : node.asText("");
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
                    + ", событий с рынками " + eventPages + ", линий " + totalLines
                    + (error.isEmpty() ? "" : ", ошибок: " + error);
        }
    }

    /** Событие линии и его матчи в базе — единица запроса рынков. */
    private record Target(EventInfo event, List<Game> games) {
    }

    /** Матч, найденный или заведённый для события, и признак новой строки. */
    record Creation(Game game, boolean created) {
    }

    /** Информация об одном событии линии. */
    record EventInfo(long eventId, long treeId, String home, String away,
                     String rawHome, String rawAway, String leagueKey, String leagueName,
                     LocalDateTime kickoffMsk, LocalDateTime kickoffUtc,
                     String matchSlug, String name) {
    }
}
