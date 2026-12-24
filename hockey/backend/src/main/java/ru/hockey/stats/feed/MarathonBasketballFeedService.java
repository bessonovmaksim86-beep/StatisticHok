package ru.hockey.stats.feed;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Расписание и линии баскетбольных лиг из Marathon (вид спорта «basketball»).
 *
 * <p>Зачем отдельный фид: баскетбольные лиги, кроме НБА, больше не откуда брать.
 * ESPN отдаёт только NBA/NCAA/NBL/WNBA/FIBA, а архив line4bet хранит котировки без
 * расписания — привязать коэффициент не к чему. Marathon же по одному эндпоинту
 * {@code /sports/by-slug/all-tournaments/prematch?sportSlug=basketball} отдаёт и матчи,
 * и рынки: «Тотал очков», «Победа с учётом форы», «Победитель матча, включая все ОТ».
 *
 * <p>Чем этот фид отличается от хоккейного {@link MarathonLiveFeedService}:
 * <ul>
 *   <li>линии баскетбола свои (тотал ~170–230, фора ±2.5), поэтому список допустимых
 *     линий из {@link ru.hockey.stats.calc.ScorePicks} здесь не применяется — линия
 *     принимается любой, иначе в базе не осталось бы ни одной котировки;</li>
 *   <li>матчи создаются сами: в этих лигах нет другого источника расписания;</li>
 *   <li>результат добирается из live-линии ({@code matchScore.main}), потому что
 *     архива прошедших матчей у Marathon нет.</li>
 * </ul>
 *
 * <p>НБА из {@link #LEAGUES} исключена намеренно: у неё есть ESPN-фид с полной историей
 * и коэффициенты из архива line4bet, а создание матчей из Marathon дало бы дубли.
 */
@Service
public class MarathonBasketballFeedService {

    private static final Logger log = LoggerFactory.getLogger(MarathonBasketballFeedService.class);

    /** Часовой пояс вывода Marathon: время матча печатается по Москве. */
    private static final ZoneOffset MSK = ZoneOffset.ofHours(3);

    /** Префикс внешнего идентификатора: не пересекается с хоккейными {@code MARATHON-} и ESPN. */
    public static final String EXTERNAL_PREFIX = "MARATHON-BK-";

    /** Служебная линия бинарных рынков. */
    private static final BigDecimal BINARY_LINE = new BigDecimal("0.50");

    private static final Pattern P_NUMBER = Pattern.compile("([-+]?\\d+(?:[.,]\\d+)?)");
    private static final Pattern P_HANDICAP = Pattern.compile("\\(([-+]?\\d+(?:[.,]\\d+)?)\\)");

    /**
     * Заплечье матча: в имени события Marathon «Матч» и «Турнир» различаются именно так —
     * у матча в названии две команды через дефис («Баскония - Барселона»), у ставки на
     * исход сезона одной строкой («Германия. Мужчины. Бундеслига. 2026/27»).
     */
    private static final String MATCH_SEPARATOR = " - ";

    /**
     * Заплечье Marathon (champSlug) → код лиги в нашей базе. Порядок не важен,
     * важен точный slug: у Marathon свои подписи для мужских и женских турниров.
     */
    private static final Map<String, LeagueDef> LEAGUES = buildLeagues();

    private static Map<String, LeagueDef> buildLeagues() {
        Map<String, LeagueDef> map = new LinkedHashMap<>();
        add(map, "germany-bundesliga-men", "BBL", "Германия. Бундеслига", "Германия");
        add(map, "spain-liga-acb-men", "ACB", "Испания. Лига ACB", "Испания");
        add(map, "euroleague-men", "EUROLEAGUE", "Евролига", "Европа");
        add(map, "clubs-international-eurocup-men", "EUROCUPE", "Еврокубок", "Европа");
        add(map, "league-vtb", "VTB", "Лига ВТБ", "Европа");
        add(map, "australia-nbl", "NBL", "Австралия. NBL", "Австралия");
        add(map, "ncaa-division-i-men", "NCAA", "США. NCAA. Дивизион 1", "США");
        add(map, "china-pr-cba-men", "CBA", "Китай. CBA", "Китай");
        add(map, "korea-republic-kbl-men", "KBL", "Корея. KBL", "Корея");
        add(map, "japan-b-league-division-1", "B1", "Япония. B лига", "Япония");
        add(map, "lithuania-lkl-men", "LKL", "Литва. LKL", "Литва");
        add(map, "greece-gbl-men", "GBL", "Греция. GBL", "Греция");
        add(map, "turkey-super-lig-men", "TBL", "Турция. Суперлига", "Турция");
        add(map, "italy-serie-a-men", "SERIEA", "Италия. Серия A", "Италия");
        add(map, "israel-super-league-men", "ISL", "Израиль. Суперлига", "Израиль");
        add(map, "france-elite-ligue-men", "FRA", "Франция. Элитная лига", "Франция");
        add(map, "argentina-lnb-men", "ARG", "Аргентина. LNB", "Аргентина");
        add(map, "brazil-nbb-men", "BRA", "Бразилия. NBB", "Бразилия");
        add(map, "portugal-lpb-men", "POR", "Португалия. LPB", "Португалия");
        return map;
    }

    private static void add(Map<String, LeagueDef> map, String slug, String code,
                            String name, String country) {
        map.put(slug, new LeagueDef(code, name, country));
    }

    /** Лига: код в базе, название и страна. */
    public record LeagueDef(String code, String name, String country) {
    }

    /** Одно событие линии: команда, время и заплечье. */
    record EventInfo(long eventId, String home, String away, String rawHome, String rawAway,
                     String leagueCode, String leagueName, String country,
                     LocalDateTime kickoffUtc) {
    }

    /** Итог синхронизации. */
    public record SyncResult(int events, int created, int updated, int odds, int finished, String message) {
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            // Как и в хоккейном фиде: на HTTP/1.1 API отвечает 307 без Location,
            // поэтому договариваемся о HTTP/2 явно.
            .version(HttpClient.Version.HTTP_2)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final ObjectMapper mapper = new ObjectMapper();

    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;
    private final TeamRepository teamRepo;
    private final DirectoryService directory;

    @Value("${feed.marathon-basketball.base-url:https://www.marathonbet.ru}")
    private String baseUrl;

    @Value("${feed.marathon-basketball.api-path:/eag/event-line/api/v1}")
    private String apiPath;

    @Value("${feed.marathon-basketball.pan-version:2.8.6}")
    private String panVersion;

    @Value("${feed.marathon-basketball.bookmaker:Marathon}")
    private String bookmaker;

    @Value("${feed.marathon-basketball.batch-size:25}")
    private int batchSize;

    @Value("${feed.marathon-basketball.pause-ms:250}")
    private long pauseMs;

    @Value("${feed.marathon-basketball.enabled:true}")
    private boolean enabled;

    public MarathonBasketballFeedService(GameRepository gameRepo, OddsLineRepository oddsRepo,
                                         TeamRepository teamRepo, DirectoryService directory) {
        this.gameRepo = gameRepo;
        this.oddsRepo = oddsRepo;
        this.teamRepo = teamRepo;
        this.directory = directory;
    }

    /** Лиги, которые этот фид заводит: для выпадающего списка в интерфейсе. */
    public static List<LeagueDef> knownLeagues() {
        return List.copyOf(LEAGUES.values());
    }

    /**
     * Расписание и линии: список турниров → события → матчи → коэффициенты.
     *
     * <p>Транзакции на уровне метода нет сознательно: загрузка занимает минуты и не
     * должна держать соединение с базой. Каждая запись в {@code odds_line} уходит
     * отдельной транзакцией репозитория.
     */
    public SyncResult sync() {
        if (!enabled) {
            return new SyncResult(0, 0, 0, 0, 0, "Фид баскетбола выключен");
        }
        JsonNode root;
        try {
            root = fetchJson(listPath());
        } catch (Exception e) {
            log.error("Marathon basketball: не удалось загрузить линию: {}", e.getMessage());
            return new SyncResult(0, 0, 0, 0, 0, e.getMessage());
        }

        List<EventInfo> events = parseEvents(root);
        if (events.isEmpty()) {
            return new SyncResult(0, 0, 0, 0, 0, "В линии нет матчей баскетбольных лиг");
        }

        int created = 0;
        int updated = 0;
        Map<Long, List<Game>> gamesByEvent = new LinkedHashMap<>();
        for (EventInfo ev : events) {
            Creation creation = upsertGame(ev);
            if (creation == null) {
                continue;
            }
            gamesByEvent.computeIfAbsent(ev.eventId(), k -> new ArrayList<>()).add(creation.game());
            if (creation.created()) {
                created++;
            } else {
                updated++;
            }
        }

        int odds = 0;
        if (!gamesByEvent.isEmpty()) {
            try {
                odds = fetchMarkets(gamesByEvent);
            } catch (Exception e) {
                log.warn("Marathon basketball: рынки не поднялись: {}", e.getMessage());
            }
        }

        int finished = syncLive();
        String message = String.format("Событий %d, матчей новых %d, обновлено %d, котировок %d, результатов %d",
                events.size(), created, updated, odds, finished);
        log.info("Marathon basketball: {}", message);
        return new SyncResult(events.size(), created, updated, odds, finished, message);
    }

    /** Матч и признак того, что строка заведена впервые. */
    private record Creation(Game game, boolean created) {
    }

    /**
     * Матч в базе: создаётся по внешнему идентификатору события, иначе — по паре команд
     * и дате. Повторная загрузка линии обновляет ту же строку, дублей не появляется.
     */
    private Creation upsertGame(EventInfo ev) {
        String externalId = EXTERNAL_PREFIX + ev.eventId();
        Optional<Game> known = gameRepo.findByExternalId(externalId);
        if (known.isPresent()) {
            Game game = known.get();
            if (ev.kickoffUtc() != null && game.getKickoffAt() == null) {
                game.setKickoffAt(ev.kickoffUtc());
                gameRepo.save(game);
            }
            return new Creation(game, false);
        }

        League league = directory.findOrCreateLeague(ev.leagueCode(), ev.leagueName(),
                ev.country(), "MARATHON");
        Team home = findOrCreateTeam(league, ev.rawHome());
        Team away = findOrCreateTeam(league, ev.rawAway());
        // Одна команда с двух сторон — это не матч, а сбой разбора.
        if (home.getId() != null && home.getId().equals(away.getId())) {
            return null;
        }

        LocalDate playDate = ev.kickoffUtc() == null
                ? LocalDate.now() : ev.kickoffUtc().plusHours(3).toLocalDate();
        Optional<Game> same = gameRepo.findFirstByLeagueCodeAndPlayDateAndHomeTeamAndAwayTeam(
                ev.leagueCode(), playDate, home, away);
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
        game.setSeason(seasonOf(playDate));
        game.setPlayDate(playDate);
        game.setKickoffAt(ev.kickoffUtc());
        game.setHomeTeam(home);
        game.setAwayTeam(away);
        game.setStatus(Game.SCHEDULED);
        game.setSource("MARATHON");
        game.setExternalId(externalId);
        return new Creation(gameRepo.save(game), true);
    }

    private String listPath() {
        return apiPath + "/sports/by-slug/all-tournaments/prematch?sportSlug=basketball&fullSnapshot=true";
    }

    private String livePath() {
        return apiPath + "/sports/by-slug/all-tournaments/live?sportSlug=basketball";
    }

    /**
     * Сезон баскетбола: календарь стартует осенью и заканчивается весной, поэтому
     * игра сентября относится к прошлому сезону. Совпадает с {@code NbaFeedService}.
     */
    static String seasonOf(LocalDate date) {
        int year = date.getMonthValue() >= 10 ? date.getYear() : date.getYear() - 1;
        return year + "/" + (year + 1);
    }

    /** Команда лиги: сначала точное совпадение, затем «одно имя продолжает другое». */
    private Team findOrCreateTeam(League league, String name) {
        String normalized = Line4BetService.normalize(name);
        for (Team t : teamRepo.findByLeagueCodeOrderByName(league.getCode())) {
            if (Line4BetService.sameTeam(Line4BetService.normalize(t.getName()), normalized)) {
                return t;
            }
        }
        return directory.findOrCreateTeam(league, name, null, null);
    }

    /** Разбор линии: турниры → события, где имя содержит пару команд. */
    List<EventInfo> parseEvents(JsonNode root) {
        List<EventInfo> result = new ArrayList<>();
        for (JsonNode tournament : tournaments(root)) {
            String champSlug = text(tournament.path("seo").path("champSlug"));
            LeagueDef def = LEAGUES.get(champSlug);
            if (def == null) {
                continue;
            }
            JsonNode prematch = tournament.path("prematchEvents");
            if (!prematch.isArray()) {
                continue;
            }
            for (JsonNode ev : prematch) {
                EventInfo info = parseEvent(ev, def);
                if (info != null) {
                    result.add(info);
                }
            }
        }
        return result;
    }

    /**
     * Все турниры из {@code itemMap}. Ответ Marathon бывает двух видов: турниры лежат
     * прямо в {@code itemMap}, а для части видов спорта сверху навешана группа-контейнер
     * (например «Франция») со своим вложенным {@code itemMap}. Обходим рекурсивно.
     */
    private List<JsonNode> tournaments(JsonNode root) {
        List<JsonNode> result = new ArrayList<>();
        collectTournaments(root.path("itemMap"), result, 0);
        return result;
    }

    private void collectTournaments(JsonNode map, List<JsonNode> out, int depth) {
        if (!map.isObject() || depth > 5) {
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> it = map.fields();
        while (it.hasNext()) {
            JsonNode item = it.next().getValue();
            if (!item.isObject()) {
                continue;
            }
            if (item.has("itemMap")) {
                collectTournaments(item.path("itemMap"), out, depth + 1);
                continue;
            }
            if (item.has("seo")) {
                out.add(item);
            }
        }
    }

    /**
     * Одно событие линии. Отсев: ставки на исход сезона (имя без пары команд),
     * женские и молодёжные турниры (их нет в {@link #LEAGUES}), события без времени.
     */
    EventInfo parseEvent(JsonNode ev, LeagueDef def) {
        long eventId = ev.path("eventId").asLong(0);
        long displayTime = ev.path("displayTime").asLong(0);
        String rawHome = text(ev.path("homeTeam").path("members").path(0).path("name"));
        String rawAway = text(ev.path("awayTeam").path("members").path(0).path("name"));
        if (eventId == 0 || displayTime == 0 || rawHome.isEmpty() || rawAway.isEmpty()) {
            return null;
        }
        String eventName = text(ev.path("name"));
        if (!eventName.contains(MATCH_SEPARATOR)) {
            return null;
        }
        LocalDateTime kickoffUtc = LocalDateTime.ofInstant(Instant.ofEpochMilli(displayTime), ZoneOffset.UTC);
        return new EventInfo(eventId, Line4BetService.normalize(rawHome), Line4BetService.normalize(rawAway),
                rawHome, rawAway, def.code(), def.name(), def.country(), kickoffUtc);
    }

    /**
     * Котировки событий: {@code POST /events} батчами. Одиночные запросы на серии
     * событий отвечают 307 или отдают страницу антибот-проверки, поэтому именно батч.
     */
    int fetchMarkets(Map<Long, List<Game>> gamesByEvent) {
        List<Long> ids = new ArrayList<>(gamesByEvent.keySet());
        List<List<Long>> chunks = partition(ids, Math.max(batchSize, 1));
        Map<Long, List<OddsLine>> linesByGame = new LinkedHashMap<>();
        int saved = 0;

        for (List<Long> chunk : chunks) {
            JsonNode events = null;
            try {
                events = postJson(apiPath + "/events", batchBody(chunk)).path("events");
            } catch (Exception e) {
                log.warn("Marathon basketball: батч из {} событий не поднялся: {}", chunk.size(), e.getMessage());
            }
            if (events == null) {
                continue;
            }
            for (Long eventId : chunk) {
                JsonNode event = events.path(String.valueOf(eventId));
                if (!event.isObject()) {
                    continue;
                }
                for (Game game : gamesByEvent.getOrDefault(eventId, List.of())) {
                    List<OddsLine> lines = parseMarkets(event, game);
                    if (lines.isEmpty()) {
                        continue;
                    }
                    linesByGame.computeIfAbsent(game.getId(), k -> new ArrayList<>()).addAll(lines);
                }
            }
            sleep();
        }

        for (List<OddsLine> lines : linesByGame.values()) {
            saved += saveLines(lines);
        }
        return saved;
    }

    /**
     * Счёт и завершение матчей из live-линии. Архива прошедших матчей у Marathon нет,
     * поэтому результат добирается именно здесь: матч с живым счётом помечается FINAL.
     */
    public int syncLive() {
        JsonNode root;
        try {
            root = fetchJson(livePath());
        } catch (Exception e) {
            log.warn("Marathon basketball: live-линия недоступна: {}", e.getMessage());
            return 0;
        }
        int finished = 0;
        for (LiveEvent ev : parseLive(root)) {
            Optional<Game> found = gameRepo.findByExternalId(EXTERNAL_PREFIX + ev.eventId());
            if (found.isEmpty()) {
                continue;
            }
            Game game = found.get();
            if (ev.homeScore() == null || ev.awayScore() == null) {
                continue;
            }
            // Идущий матч за результат не выдаём: статус FINAL ставим только тогда,
            // когда Marathon сообщает о завершении. Иначе недоигранная игра попала бы
            // в статистику с текущим счётом.
            boolean live = PHASE_STARTED.equalsIgnoreCase(ev.phaseType());
            if (!live && !Game.FINAL.equals(game.getStatus())) {
                game.setHomeScore(ev.homeScore());
                game.setAwayScore(ev.awayScore());
                game.setStatus(Game.FINAL);
                game.getPeriods().clear();
                for (int i = 0; i < ev.quarters().size(); i++) {
                    int[] pair = ev.quarters().get(i);
                    game.addPeriod(i + 1, pair[0], pair[1]);
                }
                gameRepo.save(game);
                finished++;
                continue;
            }
            // Завершённый матч с уже известным результатом не перезаписываем.
            if (Game.FINAL.equals(game.getStatus())) {
                continue;
            }
            game.setHomeScore(ev.homeScore());
            game.setAwayScore(ev.awayScore());
            gameRepo.save(game);
        }
        return finished;
    }

    /**
     * Живое событие со счётом. {@code phaseType} нужен, чтобы не спутать идущий матч
     * с законченным: у Marathon это {@code Started} и {@code Finished}.
     */
    record LiveEvent(long eventId, Integer homeScore, Integer awayScore, List<int[]> quarters,
                     String phaseType) {
    }

    /** Фаза матча, из которой можно судить о завершении. */
    private static final String PHASE_STARTED = "Started";

    List<LiveEvent> parseLive(JsonNode root) {
        List<LiveEvent> result = new ArrayList<>();
        for (JsonNode item : tournaments(root)) {
            JsonNode phase = item.path("phase");
            String phaseType = text(phase.path("phaseType"));
            for (JsonNode ev : item.path("liveEvents")) {
                long eventId = ev.path("eventId").asLong(0);
                if (eventId == 0) {
                    continue;
                }
                JsonNode main = ev.path("matchScore").path("main");
                Integer home = intOrNull(main.path("home"));
                Integer away = intOrNull(main.path("away"));
                List<int[]> quarters = new ArrayList<>();
                JsonNode parts = ev.path("matchScore").path("parts");
                if (parts.isArray()) {
                    for (JsonNode part : parts) {
                        Integer h = intOrNull(part.path("home"));
                        Integer a = intOrNull(part.path("away"));
                        if (h != null && a != null) {
                            quarters.add(new int[]{h, a});
                        }
                    }
                }
                String own = text(ev.path("phase").path("phaseType"));
                result.add(new LiveEvent(eventId, home, away, quarters,
                        own.isEmpty() ? phaseType : own));
            }
        }
        return result;
    }

    /**
     * Разбор рынков одного события.
     *
     * <p>Модели Marathon: {@code MTCH_DNB} — победитель (в баскетболе ничьей в основное
     * время почти не бывает, поэтому «включая все ОТ» совпадает с нашим «основное время»),
     * {@code MTCH_HB} — победа с учётом форы, {@code MTCH_TTLG} — тотал очков,
     * {@code MTCH_T1TTLG}/{@code MTCH_T2TTLG} — индивидуальные тоталы.
     */
    List<OddsLine> parseMarkets(JsonNode event, Game game) {
        List<OddsLine> lines = new ArrayList<>();
        String home = Line4BetService.normalize(text(event.path("homeTeam").path("members").path(0).path("name")));
        String away = Line4BetService.normalize(text(event.path("awayTeam").path("members").path(0).path("name")));

        for (JsonNode market : children(event.path("markets"))) {
            String model = text(market.path("model"));
            for (JsonNode sel : children(market.path("selections"))) {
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

    /** Одно название селекция → наша ставка, либо {@code null}, если рынок нам не нужен. */
    private OddsLine toLine(Game game, String model, String selName, BigDecimal coef,
                            String home, String away) {
        String normalized = Line4BetService.normalize(selName);
        switch (model) {
            case "MTCH_DNB" -> {
                Boolean isHome = teamSide(normalized, home, away);
                if (isHome == null) {
                    return null;
                }
                return line(game, "MATCH_RESULT", isHome ? "HOME_WIN" : "AWAY_WIN",
                        BINARY_LINE, coef);
            }
            case "MTCH_HB" -> {
                // «Фильбао (-4.5)»: линия в скобках, знак — от лица этой команды.
                // Число берём из исходного названия: normalize превращает точку в пробел.
                BigDecimal hand = parseHandicap(selName);
                Boolean isHome = teamSide(normalized, home, away);
                if (hand == null || isHome == null) {
                    return null;
                }
                // В базе фора хранится от лица хозяев, поэтому для гостей знак разворачиваем.
                BigDecimal homeLine = isHome ? hand : hand.negate();
                return line(game, "HANDICAP", isHome ? "HOME" : "AWAY", homeLine, coef);
            }
            case "MTCH_TTLG" -> {
                BigDecimal total = parseNumber(selName);
                String side = sideOf(normalized);
                if (total == null || side == null) {
                    return null;
                }
                return line(game, "TOTAL", side, total, coef);
            }
            case "MTCH_T1TTLG", "MTCH_T2TTLG" -> {
                BigDecimal total = parseNumber(selName);
                String side = sideOf(normalized);
                if (total == null || side == null) {
                    return null;
                }
                return line(game, "TEAM_TOTAL", side, total, coef,
                        "MTCH_T1TTLG".equals(model) ? "HOME" : "AWAY");
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * Элементы узла: {@code markets} и {@code selections} приходят то списком, то объектом
     * с числовыми ключами — в зависимости от эндпоинта. Приводим к одному виду.
     */
    private static List<JsonNode> children(JsonNode node) {
        List<JsonNode> result = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(result::add);
            return result;
        }
        if (node.isObject()) {
            node.fields().forEachRemaining(e -> result.add(e.getValue()));
        }
        return result;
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
        BigDecimal coef = n.divide(d, 6, RoundingMode.HALF_UP).add(BigDecimal.ONE)
                .setScale(2, RoundingMode.HALF_UP);
        return coef.compareTo(BigDecimal.ONE) > 0 ? coef : null;
    }

    /** Число из названия селекция: «Больше 176.5» → 176.5. */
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

    /** Линия форы из скобок: «баскония (+2.5)» → 2.5. */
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

    /** Сторона тотала: «больше»/«меньше». */
    private static String sideOf(String normalized) {
        if (normalized.startsWith("больше")) {
            return OddsLine.OVER;
        }
        if (normalized.startsWith("меньше")) {
            return OddsLine.UNDER;
        }
        return null;
    }

    /**
     * Чья это команда в названии селекция. Сопоставление по нормализованному имени:
     * Marathon пишет и «Барселона», и «Барселона Балонья», поэтому сравниваем «одно
     * имя продолжает другое» и берём сторону, у которой совпадение длиннее.
     */
    private static Boolean teamSide(String normalized, String home, String away) {
        boolean homeHit = Line4BetService.sameTeam(normalized, home);
        boolean awayHit = Line4BetService.sameTeam(normalized, away);
        if (homeHit && !awayHit) {
            return Boolean.TRUE;
        }
        if (awayHit && !homeHit) {
            return Boolean.FALSE;
        }
        return null;
    }

    private OddsLine line(Game game, String market, String side, BigDecimal lineValue, BigDecimal coef) {
        return line(game, market, side, lineValue, coef, null);
    }

    private OddsLine line(Game game, String market, String side, BigDecimal lineValue,
                          BigDecimal coef, String teamRef) {
        return new OddsLine(game, bookmaker, market, side, lineValue, coef, teamRef);
    }

    /**
     * Сохранение котировок: одна ставка на рынок/сторону/линию за матч — самая свежая.
     * Иначе повторная загрузка линии наплодила бы дублей с разными {@code capturedAt}.
     */
    private int saveLines(List<OddsLine> lines) {
        Map<String, OddsLine> best = new LinkedHashMap<>();
        for (OddsLine line : lines) {
            String key = line.getMarket() + "|" + line.getSide() + "|" + line.getLine()
                    + "|" + (line.getTeamRef() == null ? "" : line.getTeamRef());
            OddsLine current = best.get(key);
            if (current == null || line.getCapturedAt().isAfter(current.getCapturedAt())) {
                best.put(key, line);
            }
        }
        oddsRepo.saveAll(best.values());
        return best.size();
    }

    /** Тело батча рынков: {@code {"eventTreeIds":[...]}}. */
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

    static <T> List<List<T>> partition(List<T> items, int size) {
        List<List<T>> chunks = new ArrayList<>();
        for (int from = 0; from < items.size(); from += size) {
            chunks.add(new ArrayList<>(items.subList(from, Math.min(from + size, items.size()))));
        }
        return chunks;
    }

    private JsonNode fetchJson(String url) throws Exception {
        HttpRequest request = request(url)
                .timeout(Duration.ofSeconds(40))
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("HTTP " + response.statusCode() + " для " + url);
        }
        return mapper.readTree(response.body());
    }

    private JsonNode postJson(String url, String body) throws Exception {
        HttpRequest request = request(url)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("HTTP " + response.statusCode() + " для " + url);
        }
        return mapper.readTree(response.body());
    }

    /**
     * Обязательные заголовки API: без {@code X-PAN-*} сервер отвечает 400.
     * {@link HttpRequest.Builder#headers} принимает пары «имя, значение», поэтому
     * заголовки выставляются по одному.
     */
    private HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .header("Accept", "application/json")
                .header("Accept-Language", "ru")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                        + "(KHTML, like Gecko) Chrome/131.0 Safari/537.36")
                .header("X-PAN-SOURCE", "BROWSER")
                .header("X-PAN-TARGET", "REDESIGN_WEB")
                .header("X-PAN-VERSION", panVersion);
    }

    private void sleep() {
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
        return node == null || node.isMissingNode() ? "" : node.asText("");
    }

    private static Integer intOrNull(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        try {
            return node.asInt();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Код лиги по заплечью Marathon; {@code null} — лига нам не нужна. */
    static String leagueCode(String champSlug) {
        LeagueDef def = LEAGUES.get(champSlug == null ? "" : champSlug.trim().toLowerCase(Locale.ROOT));
        return def == null ? null : def.code();
    }
}