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

/**
 * Реальные букмекерские котировки BetCity через внутренний JSON API линии.
 *
 * <p>Источник: {@code https://ad.betcity.ru/d/off/events?ids_sp=7} — ответ отдаёт
 * всю прематч-линию хоккея одним JSON (~750 КБ): чемпионаты → события → рынки.
 * API не требует ключа, авторизации и JavaScript; в отличие от betcity.ru (SPA)
 * эндпоинт {@code ad.betcity.ru} отвечает машиночитаемым JSON напрямую.
 *
 * <p>Структура ответа: {@code reply.sports["7"].chmps[*].evts[*]}, где событие —
 * матч с командами ({@code name_ht}/{@code name_at}), временем начала ({@code date_ev},
 * unix-время UTC) и рынками в {@code main}:
 * <ul>
 *   <li>{@code 69} «Фактический исход» — P1/P2/X;</li>
 *   <li>{@code 70} «Двойной исход» — 1X/X2/12;</li>
 *   <li>{@code 71} «Фора» — Kf_F1 (фора хозяев) и Kf_F2 (фора гостей);</li>
 *   <li>{@code 72} «Тотал» — Tb (больше) и Tm (меньше);</li>
 *   <li>{@code 2508} «Итоговая победа» — исход с овертайтом, в нашей статистике
 *       не участвует и пропускается.</li>
 * </ul>
 *
 * <p>В линии BetCity нет индивидуальных тоталов и «обе забьют» — эти рынки
 * по-прежнему берутся из архива line4bet (Line4BetService).
 *
 * <p>Схема работы (как у {@link MarathonLiveFeedService}, но проще):
 * <ol>
 *   <li>Один GET-запрос: вся прематч-линия хоккея.</li>
 *   <li>Сопоставление событий с матчами в базе по нормализованной паре команд
 *       и времени начала (допуск ±4 часа; матчи создаёт только Marathon-фид,
 *       BetCity заводит лишь котировки на уже известные игры).</li>
 *   <li>Котировки складываются в {@code odds_line} с {@code bookmaker='BetCity'}
 *       и {@code capturedAt = now()}.</li>
 * </ol>
 *
 * <p>Настраивается в application.yml:
 * <pre>
 * feed:
 *   betcity:
 *     enabled: true
 *     base-url: https://ad.betcity.ru
 *     events-path: /d/off/events
 *     bookmaker: BetCity
 * </pre>
 */
@Service
public class BetCityLiveFeedService {

    private static final Logger log = LoggerFactory.getLogger(BetCityLiveFeedService.class);

    /** Москва: дата матча в базу берётся по московскому времени. */
    private static final ZoneOffset MSK = ZoneOffset.ofHours(3);

    /**
     * Максимальное расхождение времени начала (минут) между событием BetCity и матчем
     * в базе. Допуск шире, чем у Marathon (180), потому что время начала у части
     * матчей в базе расходится с линией на несколько часов: матч ищется по паре
     * команд и дате, а время лишь уточняет выбор из нескольких кандидатов.
     */
    static final int MAX_KICKOFF_DIFF_MINUTES = 240;

    /** Идентификатор вида спорта «Хоккей» в API BetCity. */
    private static final String HOCKEY_SPORT_ID = "7";

    /** Идентификаторы рынков в {@code main} события. */
    private static final String MARKET_RESULT = "69";
    private static final String MARKET_DOUBLE_CHANCE = "70";
    private static final String MARKET_HANDICAP = "71";
    private static final String MARKET_TOTAL = "72";

    /**
     * Подсказки в названии чемпионата, по которым событие не является матчем:
     * статистика дня, специальные ставки, штрафное время, броски, вбрасывания,
     * голы в большинстве, видеопросмотры и «победитель турнира».
     */
    private static final List<String> NON_MATCH_CHAMPIONS = List.of(
            "Статистика", "Специальные", "Штрафное", "Броски", "Вбрасывания",
            "Голы в бол", "Видеопросмотры", "Победитель", "Итоги", "Кто выше",
            "Вылет", "Пара финалистов", "Первые матчи");

    /**
     * Минимум сыгранных матчей в лиге, чтобы заводить в ней новые. Ниже порога форму
     * команд и проходимость рынков считать не на чем, и подбор по такой лиге
     * остался бы пустым (то же правило, что у {@link MarathonLiveFeedService}).
     */
    static final int MIN_HISTORY_GAMES = 20;

    /**
     * Название чемпионата BetCity → код лиги в нашей базе. Сравнение по подстроке,
     * порядок важен: «Чехия» проверяется раньше «Extraliga», иначе словацкая
     * Extraliga уезжала бы в чешский чемпионат.
     */
    private static final Map<String, String> LEAGUE_CODES = new LinkedHashMap<>();

    static {
        LEAGUE_CODES.put("Чехия", "CZE");
        LEAGUE_CODES.put("КХЛ", "KHL");
        LEAGUE_CODES.put("ВХЛ", "VHL");
        LEAGUE_CODES.put("АХЛ", "AHL");
        LEAGUE_CODES.put("AHL", "AHL");
        LEAGUE_CODES.put("SHL", "SHL");
        LEAGUE_CODES.put("Liiga", "LIIGA");
        LEAGUE_CODES.put("DEL", "DEL");
        LEAGUE_CODES.put("National League", "NLA");
        LEAGUE_CODES.put("NHL", "NHL");
    }

    /**
     * Лиги, в которых BetCity заводит новые матчи. Сюда входит только чешская
     * экстралига: её нет в прематче Marathon (см. {@link MarathonLiveFeedService}),
     * и без этой строки в таблице {@code game} котировку было не на что положить —
     * подбор по чемпионату оставался пустым.
     *
     * <p>Остальные лиги создаёт Marathon, а NHL — NHL API. Дублировать их здесь
     * нельзя: линия BetCity печатает и второй дивизион («Чехия. Maxa Liga»,
     * «Германия. DEL2»), и его клубы попали бы в основную лигу, сломав форму команд.
     */
    private static final Set<String> CREATE_IN = Set.of("CZE");

    /**
     * Чемпионаты, которые содержат название нашей лиги, но являются другим турниром.
     * BetCity печатает и «Чехия. Extraliga», и «Чехия. Maxa Liga» — второй чешский
     * дивизион. Без этой проверки его клубы (Дукла Йиглава, Всетин, Славия Прага)
     * заводились в лигу CZE рядом с Extraliga и ломали форму команд чемпионата.
     */
    private static final List<String> OTHER_DIVISIONS = List.of("Maxa Liga");

    /** Префикс внешнего идентификатора созданных из BetCity матчей. */
    static final String EXTERNAL_PREFIX = "BETCITY-";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final ObjectMapper mapper = new ObjectMapper();

    private final GameRepository gameRepo;
    private final OddsLineRepository oddsRepo;
    private final TeamRepository teamRepo;
    private final DirectoryService directory;

    @Value("${feed.betcity.base-url:https://ad.betcity.ru}")
    private String baseUrl;

    @Value("${feed.betcity.events-path:/d/off/events}")
    private String eventsPath;

    @Value("${feed.betcity.bookmaker:BetCity}")
    private String bookmaker = "BetCity";

    public BetCityLiveFeedService(GameRepository gameRepo, OddsLineRepository oddsRepo,
                                  TeamRepository teamRepo, DirectoryService directory) {
        this.gameRepo = gameRepo;
        this.oddsRepo = oddsRepo;
        this.teamRepo = teamRepo;
        this.directory = directory;
    }

    /**
     * Загрузка и сохранение котировок. Транзакции здесь нет намеренно: запрос
     * занимает секунды, а каждая запись в {@code odds_line} управляется своей
     * транзакцией репозитория.
     */
    public RefreshResult refresh() {
        JsonNode root;
        try {
            root = fetchJson();
        } catch (Exception e) {
            log.error("BetCity API: не удалось загрузить линию: {}", e.getMessage());
            return new RefreshResult(0, 0, 0, 0, e.getMessage());
        }

        List<EventInfo> events = parseEvents(root);
        if (events.isEmpty()) {
            log.warn("BetCity API: в линии не найдено событий");
            return new RefreshResult(0, 0, 0, 0, "нет событий");
        }

        // Индекс матчей базы по первому слову имени домашней команды — тот же приём,
        // что и у Marathon: источники подписывают команды по-разному, и «Амур»
        // должно находиться как «Амур Хабаровск».
        Map<String, List<Game>> gameIndex = buildGameIndex();
        // Матч можно создать только в лиге с историей: без сыгранных игр не считается
        // ни форма команд, ни проходимость рынка, и подбор по такой лиге был бы пуст.
        Set<String> playable = leaguesWithHistory();

        int matched = 0;
        int created = 0;
        Map<Game, List<OddsLine>> linesByGame = new LinkedHashMap<>();
        for (EventInfo ev : events) {
            Game game = chooseGame(gameIndex, ev);
            if (game == null) {
                Creation creation = createGame(ev, playable);
                if (creation == null) {
                    continue;
                }
                game = creation.game();
                if (creation.created()) {
                    created++;
                }
                // created-матч кладём в индекс: линия печатает одну и ту же пару в
                // нескольких блоках, и без индекса второй блок завёл бы дубль.
                gameIndex.computeIfAbsent(firstToken(game.getHomeTeam().getName()),
                        k -> new ArrayList<>()).add(game);
            }
            matched++;
            linesByGame.computeIfAbsent(game, k -> new ArrayList<>())
                    .addAll(parseMarkets(ev));
        }

        int lines = 0;
        for (Map.Entry<Game, List<OddsLine>> entry : linesByGame.entrySet()) {
            lines += saveLines(entry.getKey(), entry.getValue());
        }

        log.info("BetCity API: событий {}, сопоставлено {}, создано {}, линий {}",
                events.size(), matched, created, lines);
        return new RefreshResult(events.size(), matched, created, lines, "");
    }

    /**
     * <p>Нужен там, где Marathon линию не держит: чешская Extraliga в прематче
     * Marathon отсутствует, а без строки в таблице {@code game} котировку
     * сохранить не на что, и подбор по чемпионату остаётся пустым.
     *
     * <p>Создаём только лиги с историей ({@code playable}) и не трогаем NHL — его
     * расписание ведёт NHL API. Повторная загрузка обновляет тот же матч по
     * {@code externalId}, второй записи не появляется.
     * @return матч и признак того, что строка заведена впервые; {@code null}, если
     *         событие не наше (чужая лига, нет истории или одна команда с двух сторон)
     */
    Creation createGame(EventInfo ev, Set<String> playable) {
        String code = leagueCode(ev.leagueName());
        if (code == null || !playable.contains(code) || !CREATE_IN.contains(code)) {
            return null;
        }

        String externalId = EXTERNAL_PREFIX + ev.eventId();
        Optional<Game> known = gameRepo.findByExternalId(externalId);
        if (known.isPresent()) {
            return new Creation(known.get(), false);
        }

        League league = directory.findOrCreateLeague(code, ev.leagueName(), null, "BETCITY");
        Team home = findOrCreateTeam(league, ev.rawHome());
        Team away = findOrCreateTeam(league, ev.rawAway());
        if (home.getId() != null && home.getId().equals(away.getId())) {
            return null;
        }

        // Дата матча — по Москве: ночная игра не должна уезжать во вчерашний день.
        LocalDate playDate = ev.kickoffUtc().plusHours(3).toLocalDate();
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
        game.setSource("BETCITY");
        game.setExternalId(externalId);
        return new Creation(gameRepo.save(game), true);
    }

    /**
     * Команда лиги по имени из линии. Сначала «одно имя продолжает другое», затем
     * поиск по слову, уникальному для лиги: BetCity подписывает клубы полнее базы
     * («Спарта Прага», «ХК Маунтфилд», «ХК Мотор Ческе-Будеёвице»), тогда как в базе
     * клуб записан коротко. Логика та же, что у {@link MarathonLiveFeedService}.
     */
    private Team findOrCreateTeam(League league, String name) {
        String normalized = Line4BetService.normalize(name);
        List<Team> teams = teamRepo.findByLeagueCodeOrderByName(league.getCode());
        for (Team t : teams) {
            if (Line4BetService.sameTeam(Line4BetService.normalize(t.getName()), normalized)) {
                return t;
            }
        }
        Team byWord = MarathonLiveFeedService.matchByUniqueWord(teams, normalized);
        return byWord != null ? byWord : directory.findOrCreateTeam(league, name, null, null);
    }

    /** Коды лиг, где сыграно достаточно матчей, чтобы считать форму и проходимость. */
    private Set<String> leaguesWithHistory() {
        Set<String> codes = new HashSet<>();
        for (GameRepository.LeagueFinalCount row : gameRepo.countFinalByLeague()) {
            if (row.getCnt() >= MIN_HISTORY_GAMES) {
                codes.add(row.getLeague());
            }
        }
        return codes;
    }

    /** GET JSON API: вся прематч-линия хоккея одним ответом. */
    private JsonNode fetchJson() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + eventsPath + "?ids_sp=" + HOCKEY_SPORT_ID))
                .header("Accept", "application/json")
                .header("Accept-Language", "ru-RU,ru;q=0.9")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 "
                        + "Safari/537.36")
                .timeout(Duration.ofSeconds(60))
                .GET()
                .build();
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        byte[] body = response.body();
        for (byte b : body) {
            if (b == ' ' || b == '\n' || b == '\r' || b == '\t') {
                continue;
            }
            if (b != '{' && b != '[') {
                throw new IllegalStateException("ответ не JSON (антибот-заглушка?)");
            }
            break;
        }
        return mapper.readTree(body);
    }

    /**
     * Разбор линии: список событий-матчей. Отсеиваются статистические рынки
     * («Статистика игрового дня», «Специальные ставки» и т. п.) и события без
     * второй команды.
     */
    List<EventInfo> parseEvents(JsonNode root) {
        List<EventInfo> result = new ArrayList<>();
        JsonNode sport = root.path("reply").path("sports").path(HOCKEY_SPORT_ID);
        if (!sport.isObject()) {
            return result;
        }
        for (JsonNode champ : sport.path("chmps")) {
            String champName = text(champ.path("name_ch"));
            if (isNonMatchChampion(champName)) {
                continue;
            }
            JsonNode evts = champ.path("evts");
            if (!evts.isObject()) {
                continue;
            }
            for (JsonNode ev : evts) {
                EventInfo info = parseEvent(ev, champName);
                if (info != null) {
                    result.add(info);
                }
            }
        }
        return result;
    }

    /** Чемпионат не про матч: статистика, спецставки и производные рынки. */
    private static boolean isNonMatchChampion(String name) {
        for (String hint : NON_MATCH_CHAMPIONS) {
            if (name.contains(hint)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Код лиги по названию чемпионата BetCity. Сравнение по подстроке в порядке
     * {@link #LEAGUE_CODES}: «Чехия. Extraliga» и «Словакия. Extraliga» различаются
     * только страной, поэтому чешский ключ проверяется первым. Чемпионаты других
     * дивизионов ({@link #OTHER_DIVISIONS}) не относятся ни к одной нашей лиге.
     */
    static String leagueCode(String champName) {
        if (champName == null || champName.isBlank()) {
            return null;
        }
        for (String other : OTHER_DIVISIONS) {
            if (champName.contains(other)) {
                return null;
            }
        }
        for (Map.Entry<String, String> e : LEAGUE_CODES.entrySet()) {
            if (champName.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }

    /** Матч, найденный или заведённый для события, и признак новой строки. */
    record Creation(Game game, boolean created) {
    }

    /** Одно событие линии: команды, время начала (UTC), лига, исходный JSON. */
    record EventInfo(String eventId, String home, String away, String rawHome, String rawAway,
                     String leagueName, LocalDateTime kickoffUtc, JsonNode raw) {
    }

    EventInfo parseEvent(JsonNode ev, String champName) {
        String home = text(ev.path("name_ht"));
        String away = text(ev.path("name_at"));
        long dateEv = ev.path("date_ev").asLong(0);
        if (home.isEmpty() || away.isEmpty() || dateEv == 0) {
            return null;
        }
        // «Статистика игрового дня» подписывает команды как «Хозяева (голы)».
        if (home.contains("(голы)")) {
            return null;
        }
        LocalDateTime kickoffUtc = LocalDateTime.ofInstant(Instant.ofEpochMilli(dateEv * 1000), ZoneOffset.UTC);
        return new EventInfo(String.valueOf(ev.path("id_ev").asLong(0)),
                Line4BetService.normalize(home), Line4BetService.normalize(away),
                home, away, champName, kickoffUtc, ev);
    }

    /**
     * Рынки события → наши ставки. Коэффициент BetCity уже десятичный ({@code kf}),
     * округляем до трёх знаков — как требует precision колонки {@code odds_line}.
     */
    List<OddsLine> parseMarkets(EventInfo ev) {
        List<OddsLine> lines = new ArrayList<>();
        JsonNode main = ev.raw().path("main");
        if (!main.isObject()) {
            return lines;
        }
        Iterator<Map.Entry<String, JsonNode>> markets = main.fields();
        while (markets.hasNext()) {
            Map.Entry<String, JsonNode> entry = markets.next();
            String marketId = entry.getKey();
            // data — объект {eventId: {blocks: {...}}}; событие одно, берём первый блок.
            JsonNode data = entry.getValue().path("data");
            if (!data.isObject()) {
                continue;
            }
            Iterator<JsonNode> events = data.elements();
            if (!events.hasNext()) {
                continue;
            }
            JsonNode blocks = events.next().path("blocks");
            if (!blocks.isObject()) {
                continue;
            }
            for (JsonNode block : blocks) {
                switch (marketId) {
                    case MARKET_RESULT -> parseResult(block, ev, lines);
                    case MARKET_DOUBLE_CHANCE -> parseDoubleChance(block, ev, lines);
                    case MARKET_HANDICAP -> parseHandicap(block, ev, lines);
                    case MARKET_TOTAL -> parseTotal(block, ev, lines);
                    default -> { /* итоговая победа и прочие рынки не участвуют */ }
                }
            }
        }
        return lines;
    }

    /** «Фактический исход»: P1 — хозяева, P2 — гости, X — ничья. */
    private void parseResult(JsonNode block, EventInfo ev, List<OddsLine> lines) {
        addCoef(lines, ev, "MATCH_RESULT", "HOME_WIN", ScorePicks.BINARY_LINE, block.path("P1"));
        addCoef(lines, ev, "MATCH_RESULT", "AWAY_WIN", ScorePicks.BINARY_LINE, block.path("P2"));
        addCoef(lines, ev, "MATCH_RESULT", "DRAW", ScorePicks.BINARY_LINE, block.path("X"));
    }

    /** «Двойной исход»: 1X — хозяева не проиграют, X2 — гости не проиграют. */
    private void parseDoubleChance(JsonNode block, EventInfo ev, List<OddsLine> lines) {
        addCoef(lines, ev, "DOUBLE_CHANCE", "HOME", ScorePicks.BINARY_LINE, block.path("1X"));
        addCoef(lines, ev, "DOUBLE_CHANCE", "AWAY", ScorePicks.BINARY_LINE, block.path("X2"));
    }

    /**
     * «Фора»: Kf_F1 — фора хозяев ({@code lv}), Kf_F2 — фора гостей. В базе линия
     * хранится со стороны хозяев, поэтому для гостей знак разворачивается.
     */
    private void parseHandicap(JsonNode block, EventInfo ev, List<OddsLine> lines) {
        JsonNode f1 = block.path("Kf_F1");
        JsonNode f2 = block.path("Kf_F2");
        BigDecimal lineHome = decimal(block.path("F1"), f1.path("lv"));
        BigDecimal lineAway = decimal(block.path("F2"), f2.path("lv"));
        if (lineHome != null && ScorePicks.HANDICAP_LINES.contains(lineHome)) {
            addCoef(lines, ev, "HANDICAP", "HOME", lineHome, f1);
        }
        if (lineAway != null) {
            // Фора гостей (+1.5) — это фора хозяев −1.5: линия хранится со стороны хозяев.
            BigDecimal homeSide = lineAway.negate();
            if (ScorePicks.HANDICAP_LINES.contains(homeSide)) {
                addCoef(lines, ev, "HANDICAP", "AWAY", homeSide, f2);
            }
        }
    }

    /** «Тотал»: Tb — больше, Tm — меньше; линия в {@code lv}. */
    private void parseTotal(JsonNode block, EventInfo ev, List<OddsLine> lines) {
        JsonNode over = block.path("Tb");
        JsonNode under = block.path("Tm");
        BigDecimal line = decimal(block.path("Tot"), over.path("lv"));
        if (line == null || !ScorePicks.MATCH_TOTAL_LINES.contains(line)) {
            return;
        }
        addCoef(lines, ev, "TOTAL", "OVER", line, over);
        addCoef(lines, ev, "TOTAL", "UNDER", line, under);
    }

    /** Коэффициент из {@code kf}; {@code null}, если ставки нет или коэффициент ≤ 1. */
    private void addCoef(List<OddsLine> lines, EventInfo ev, String market, String side,
                         BigDecimal line, JsonNode sel) {
        if (sel == null || sel.isMissingNode() || sel.isNull()) {
            return;
        }
        double kf = sel.path("kf").asDouble(0);
        if (kf <= 1.0) {
            return;
        }
        lines.add(new OddsLine(null, bookmaker, market, side, line,
                BigDecimal.valueOf(kf).setScale(3, RoundingMode.HALF_UP), null));
    }

    /** Линия из {@code lv} (число) с приведением к двум знакам. */
    private static BigDecimal decimal(JsonNode direct, JsonNode lv) {
        JsonNode node = !direct.isMissingNode() && direct.isNumber() ? direct : lv;
        if (node == null || node.isMissingNode() || !node.isNumber()) {
            return null;
        }
        return node.decimalValue().setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Матчи из базы в окне ±1 день от сегодня, проиндексированные по первому слову
     * имени домашней команды. Индекс по слову, а не по полному имени, потому что
     * источники подписывают команды по-разному: «Амур» и «Амур Хабаровск» — одна
     * команда, и обе дают ключ «амур».
     */
    private Map<String, List<Game>> buildGameIndex() {
        LocalDate today = LocalDate.now(MSK);
        List<Game> allGames = gameRepo.findUpcomingAll(today.minusDays(1), today.plusDays(30));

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
     * Матч базы для события BetCity: сначала по точной паре имён, затем по совпадению
     * каждого имени через {@code sameTeam}. Если под пару подходит несколько матчей,
     * выбираем ближайший по времени начала; расхождение больше
     * {@link #MAX_KICKOFF_DIFF_MINUTES} минут считаем другой игрой.
     */
    Game chooseGame(Map<String, List<Game>> index, EventInfo ev) {
        List<Game> candidates = index.getOrDefault(firstToken(ev.home()), List.of());
        if (candidates.isEmpty()) {
            return null;
        }

        List<Game> exact = new ArrayList<>();
        List<Game> fuzzy = new ArrayList<>();
        for (Game g : candidates) {
            String gh = Line4BetService.normalize(g.getHomeTeam().getName());
            String ga = Line4BetService.normalize(g.getAwayTeam().getName());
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

    /** Удалить старые котировки BetCity для матча и записать новые. */
    private int saveLines(Game game, List<OddsLine> allLines) {
        if (allLines.isEmpty()) {
            return 0;
        }
        // Удаляем только котировки BetCity: линии Marathon и архива того же матча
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
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        best.values().forEach(o -> {
            o.setGame(game);
            o.setCapturedAt(now);
        });
        oddsRepo.saveAll(best.values());
        return best.size();
    }

    private static String text(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? "" : node.asText("");
    }

    /** Результат обновления. */
    public record RefreshResult(int totalEvents, int matched, int created, int totalLines, String error) {
        public String describe() {
            return "событий " + totalEvents + ", сопоставлено " + matched
                    + (created > 0 ? ", создано " + created : "")
                    + ", линий " + totalLines
                    + (error.isEmpty() ? "" : ", ошибок: " + error);
        }
    }
}