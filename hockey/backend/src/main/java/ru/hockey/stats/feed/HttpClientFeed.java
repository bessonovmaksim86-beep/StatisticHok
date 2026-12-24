package ru.hockey.stats.feed;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;

/**
 * Транспорт до открытого API NHL (api-web.nhle.com). Ключ доступа не требуется.
 *
 * Использованные эндпоинты проверены на живых данных:
 *   GET /v1/schedule/{yyyy-MM-dd}        — матчи недели со счётом и статусом
 *   GET /v1/gamecenter/{id}/landing      — состав матчей, голы с кумулятивным счётом
 */
@Service
public class HttpClientFeed {

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Value("${feed.nhl.base-url:https://api-web.nhle.com/v1}")
    private String nhlBase;

    /** Публичный API ESPN: матчи НБА без ключа доступа. */
    @Value("${feed.nba.base-url:https://site.api.espn.com/apis/site/v2/sports/basketball/nba}")
    private String nbaBase;

    public JsonNode getJson(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("Accept", "application/json")
                    .header("User-Agent", "hockey-stats/0.1 (local research tool)")
                    .timeout(Duration.ofSeconds(30))
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new FeedException("HTTP " + response.statusCode() + " for " + url);
            }
            return JsonUtil.mapper().readTree(response.body());
        } catch (FeedException e) {
            throw e;
        } catch (Exception e) {
            throw new FeedException("Не удалось получить " + url + ": " + e.getMessage(), e);
        }
    }

    public String nhlUrl(String path) {
        return nhlBase + path;
    }

    public String nhlSchedule(LocalDate date) {
        return nhlUrl("/schedule/" + date);
    }

    public String nhlLanding(long gameId) {
        return nhlUrl("/gamecenter/" + gameId + "/landing");
    }

    public String nbaUrl(String path) {
        return nbaBase + path;
    }

    /** Матчи НБА за день: /scoreboard?dates=yyyyMMdd. Диапазон дат API не поддерживает. */
    public String nbaScoreboard(LocalDate date) {
        return nbaUrl("/scoreboard?dates=" + date.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE));
    }

    /** Детали матча НБА: там лежат реальные линии DraftKings (спред, тотал, деньги). */
    public String nbaSummary(String eventId) {
        return nbaUrl("/summary?event=" + eventId);
    }

    public static class FeedException extends RuntimeException {
        public FeedException(String message) {
            super(message);
        }

        public FeedException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
