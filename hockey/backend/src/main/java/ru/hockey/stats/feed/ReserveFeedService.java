package ru.hockey.stats.feed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Резервные источники будущих матчей: Фонбет, Бетсити и «Лига Ставок».
 *
 * <p>Задача сервиса — снять признак доступности источника и, когда источник отдаёт
 * машиночитаемую линию, вернуть её формат для разбора. Все три конторы отдают линию
 * только после выполнения JavaScript (Фонбет и Бетсити) или прячут её за антибот-
 * проверкой Qrator («Лига Ставок»), поэтому в обычном HTTP-запросе приходит заглушка
 * или 401. Проверяется именно это: ответ 200 с JSON-событиями считается рабочим
 * источником, всё остальное — закрытым, с указанием причины.
 *
 * <p>Список проверяемых адресов настраивается в application.yml:
 * <pre>
 * feed:
 *   reserve:
 *     enabled: true
 *     pause-ms: 300
 *     fonbet:
 *       - https://line-lb51.bk6bba-resources.com/ma/line/line.php?lng=ru
 *     betcity:
 *       - https://betcity.ru/line/hockey
 *     ligastavok:
 *       - https://www.ligastavok.ru/line/hockey
 * </pre>
 *
 * <p>Как только источник начнёт отдавать линию, его достаточно добавить в цепочку
 * {@link MarathonLiveFeedService}: разбор событий и запись котировок там уже общие.
 */
@Service
public class ReserveFeedService {

    private static final Logger log = LoggerFactory.getLogger(ReserveFeedService.class);

    /** Признаки машиночитаемой линии в ответе: JSON с событиями или линиями. */
    private static final List<String> LINE_MARKERS =
            List.of("\"events\"", "\"prematchEvents\"", "Get1x2", "line.php", "eventList");

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final boolean enabled;
    private final long pauseMs;
    private final Map<String, List<String>> endpoints;

    public ReserveFeedService(@Value("${feed.reserve.enabled:true}") boolean enabled,
                              @Value("${feed.reserve.pause-ms:300}") long pauseMs,
                              @Value("${feed.reserve.fonbet:}") String fonbet,
                              @Value("${feed.reserve.betcity:}") String betcity,
                              @Value("${feed.reserve.ligastavok:}") String ligastavok) {
        this.enabled = enabled;
        this.pauseMs = pauseMs;
        this.endpoints = new LinkedHashMap<>();
        put("Fonbet", endpoints, fonbet);
        put("BetCity", endpoints, betcity);
        put("LigaStavok", endpoints, ligastavok);
    }

    private static void put(String name, Map<String, List<String>> target, String csv) {
        List<String> urls = new ArrayList<>();
        for (String part : csv.split(",")) {
            String url = part.trim();
            if (!url.isEmpty()) {
                urls.add(url);
            }
        }
        if (!urls.isEmpty()) {
            target.put(name, urls);
        }
    }

    /** Одна строка для журнала обновления: чем закрыт каждый резерв. */
    public String describe() {
        List<Status> statuses = probe();
        if (statuses.isEmpty()) {
            return "не настроены (feed.reserve.*)";
        }
        StringBuilder sb = new StringBuilder();
        for (Status s : statuses) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(s.provider()).append(s.available() ? " — доступен" : " — закрыт")
                    .append(" (").append(s.detail()).append(")");
        }
        return sb.toString();
    }

    /**
     * Проверить каждый резервный источник: отвечает ли он и отдаёт ли линию.
     *
     * @return по одному статусу на настроенный адрес
     */
    public List<Status> probe() {
        List<Status> statuses = new ArrayList<>();
        if (!enabled) {
            return statuses;
        }
        for (Map.Entry<String, List<String>> entry : endpoints.entrySet()) {
            for (String url : entry.getValue()) {
                statuses.add(check(entry.getKey(), url));
                sleepBetweenRequests();
            }
        }
        for (Status s : statuses) {
            log.info("Резерв {}: {} — {}", s.provider(), s.available() ? "доступен" : "закрыт", s.detail());
        }
        return statuses;
    }

    private Status check(String provider, String url) {
        String body;
        int code;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("Accept", "application/json, text/html;q=0.9")
                    .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 "
                            + "Safari/537.36")
                    .timeout(Duration.ofSeconds(20))
                    .GET()
                    .build();
            HttpResponse<byte[]> response =
                    http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            code = response.statusCode();
            body = new String(response.body(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return new Status(provider, url, false, "нет ответа: " + e.getMessage());
        }
        if (code != 200) {
            return new Status(provider, url, false, "HTTP " + code + reason(body));
        }
        String lower = body.toLowerCase(Locale.ROOT);
        if (lower.contains("qrator") || lower.contains("captcha")) {
            return new Status(provider, url, false, "антибот-проверка");
        }
        if (lower.contains("enable javascript") || lower.contains("does not support javascript")) {
            return new Status(provider, url, false, "нужен JavaScript");
        }
        for (String marker : LINE_MARKERS) {
            if (body.contains(marker)) {
                return new Status(provider, url, true, "есть линия (" + marker + ")");
            }
        }
        return new Status(provider, url, false, "линии в ответе нет (" + body.length() + " байт)");
    }

    /** Пояснение из тела ответа, если оно короткое и читаемое. */
    private static String reason(String body) {
        String trimmed = body == null ? "" : body.replaceAll("<[^>]*>", " ").trim();
        if (trimmed.isEmpty() || trimmed.length() > 120) {
            return "";
        }
        return ": " + trimmed;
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

    /** Результат проверки одного адреса. */
    public record Status(String provider, String url, boolean available, String detail) {
    }
}
