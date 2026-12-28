package ru.hockey.stats.feed

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import ru.hockey.stats.data.db.AppDatabase
import ru.hockey.stats.data.db.GameEntity
import ru.hockey.stats.data.db.OddsLineEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Прематч-линия Marathon: список турниров и рынки событий.
 *
 * Порт [ru.hockey.stats.feed.MarathonLiveFeedService]. Источник отдаёт JSON-линию, но
 * требует служебные заголовки `X-PAN-SOURCE`/`X-PAN-TARGET`/`X-PAN-VERSION` — без них
 * сервер отвечает 400.
 *
 * Порядок загрузки двухшаговый, и это не прихоть:
 *  1. список турниров — в нём лежат события с их `treeId`;
 *  2. рынки событий — батчем `POST /events` с телом `{"eventTreeIds":[…]}`.
 * Поштучные `GET /events/{treeId}` на серии запросов отвечают 307 без Location или
 * HTML антибот-проверки, поэтому батч обязателен.
 *
 * Коэффициент Marathon хранится дробью `price={n,d}`: десятичное значение равно
 * `n/d + 1`.
 */
object MarathonFeed {

    private const val BASE = "https://www.marathonbet.ru/eag/event-line/api/v1"

    /** Версия клиента, которую проверяет API в заголовке. */
    private const val PAN_VERSION = "2.8.6"

    private const val SPORT_SLUG = "ice-hockey"

    /** Событий в одном батче: больше — ответ начинает резаться. */
    private const val BATCH_SIZE = 25

    /** Пауза между батчами: источник не любит частые запросы. */
    private const val PAUSE_MS = 250L

    /**
     * Форы, по которым ставка существует в наших стратегиях. Целые линии Marathon
     * («Авангард (−1)») отбрасываются: в базе хранятся линии вида ±0.5/±1.5.
     */
    private val HANDICAP_LINES = setOf(-1.5, -0.5, 0.5, 1.5)

    /** Линии тоталов матча. */
    private val MATCH_TOTAL_LINES = setOf(4.5, 5.5, 6.5)

    /** Линии индивидуальных тоталов. */
    private val TEAM_TOTAL_LINES = setOf(1.5, 2.5, 3.5, 4.5)

    private const val BINARY_LINE = 0.5
    private const val BOOKMAKER = "Marathon"

    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    data class Result(
        val tournaments: Int,
        val events: Int,
        val matched: Int,
        val lines: Int,
        val error: String? = null
    )

    /**
     * Загружает линию и сохраняет котировки к будущим матчам базы.
     *
     * Как и у [BetCityFeed], приложение не создаёт матчи: расписание ведёт бэкенд,
     * а телефон только подтягивает коэффициенты к уже известным играм.
     */
    suspend fun refresh(context: Context): Result = withContext(Dispatchers.IO) {
        val root = try {
            fetchTournaments()
        } catch (e: Exception) {
            return@withContext Result(0, 0, 0, 0, e.message)
        }

        val events = parseEvents(root)
        if (events.isEmpty()) {
            return@withContext Result(0, 0, 0, 0, "в линии нет событий")
        }

        val db = AppDatabase.get(context)
        val index = buildGameIndex(db)

        var matched = 0
        var lines = 0
        var tournaments = 0

        for (chunk in events.map { it.treeId }.chunked(BATCH_SIZE)) {
            val markets = try {
                fetchMarkets(chunk)
            } catch (e: Exception) {
                // Батч не поднялся — теряем только его кусок, остальное линия даёт.
                continue
            }
            tournaments += chunk.size

            for (treeId in chunk) {
                val event = markets[treeId] ?: continue
                val info = events.firstOrNull { it.treeId == treeId } ?: continue
                val game = chooseGame(index, info) ?: continue
                matched++

                val odds = parseMarkets(event, info)
                if (odds.isEmpty()) continue
                db.oddsLineDao().insertAll(odds.map { it.copy(gameId = game.id) })
                lines += odds.size
            }
            Thread.sleep(PAUSE_MS)
        }

        Result(tournaments, events.size, matched, lines)
    }

    /** Событие линии: идентификаторы, команды и время начала. */
    data class EventInfo(
        val eventId: Long,
        val treeId: Long,
        val home: String,
        val away: String,
        val leagueName: String,
        val kickoff: LocalDate
    )

    private fun fetchTournaments(): JSONObject {
        val url = "$BASE/sports/by-slug/all-tournaments/prematch" +
            "?sportSlug=$SPORT_SLUG&fullSnapshot=true"
        val request = Request.Builder().url(url)
            .applyHeaders()
            .get()
            .build()
        return execute(request)
    }

    private fun fetchMarkets(treeIds: List<Long>): Map<Long, JSONObject> {
        val body = JSONObject().apply {
            put("eventTreeIds", org.json.JSONArray(treeIds))
        }.toString()

        val request = Request.Builder()
            .url("$BASE/events")
            .applyHeaders()
            .post(body.toRequestBody(JSON_TYPE))
            .build()

        val root = execute(request)
        val events = root.optJSONObject("events") ?: return emptyMap()

        val out = LinkedHashMap<Long, JSONObject>()
        for (key in events.keys()) {
            val id = key.toLongOrNull() ?: continue
            events.optJSONObject(key)?.let { out[id] = it }
        }
        return out
    }

    /** Заголовки API: без `X-PAN-*` сервер отвечает 400. */
    private fun Request.Builder.applyHeaders(): Request.Builder =
        header("Accept", "application/json")
            .header("Accept-Language", "ru")
            .header("User-Agent", USER_AGENT)
            .header("X-PAN-SOURCE", "BROWSER")
            .header("X-PAN-TARGET", "REDESIGN_WEB")
            .header("X-PAN-VERSION", PAN_VERSION)

    private fun execute(request: Request): JSONObject {
        http.newCall(request).execute().use { response ->
            val body = response.body?.string()
                ?: throw IllegalStateException("HTTP ${response.code}: пустое тело")
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            // Антибот приходит с кодом 200 и HTML в теле: проверка тела обязательна.
            return try {
                JSONObject(body)
            } catch (e: Exception) {
                throw IllegalStateException("не JSON (антибот-проверка)")
            }
        }
    }

    /**
     * События из списка турниров. События лежат не в корне ответа, а внутри каждого
     * турнира в `prematchEvents`.
     */
    private fun parseEvents(root: JSONObject): List<EventInfo> {
        val out = mutableListOf<EventInfo>()
        val itemMap = root.optJSONObject("itemMap") ?: return out

        for (key in itemMap.keys()) {
            val tournament = itemMap.optJSONObject(key)?.optJSONObject("tournament") ?: continue
            val leagueName = tournament.optString("name", "")
            val prematch = tournament.optJSONArray("prematchEvents") ?: continue

            for (i in 0 until prematch.length()) {
                val ev = prematch.optJSONObject(i) ?: continue
                val eventId = ev.optLong("eventId", 0)
                val treeId = ev.optLong("treeId", 0)
                val displayTime = ev.optLong("displayTime", 0)
                val home = ev.optJSONObject("homeTeam")
                    ?.optJSONArray("members")?.optJSONObject(0)?.optString("name", "").orEmpty()
                val away = ev.optJSONObject("awayTeam")
                    ?.optJSONArray("members")?.optJSONObject(0)?.optString("name", "").orEmpty()

                if (eventId == 0L || treeId == 0L || displayTime == 0L) continue
                if (home.isEmpty() || away.isEmpty()) continue

                val kickoff = Instant.ofEpochMilli(displayTime)
                    .atZone(ZoneId.of("UTC"))
                    .toLocalDate()

                out += EventInfo(eventId, treeId, home, away, leagueName, kickoff)
            }
        }
        return out
    }

    /**
     * Рынки события → котировки.
     *
     * `markets` приходит то массивом, то объектом с ключами — поэтому разбор идёт
     * через [asList], а не через прямое приведение.
     */
    private fun parseMarkets(event: JSONObject, info: EventInfo): List<OddsLineEntity> {
        val out = mutableListOf<OddsLineEntity>()
        val home = info.home
        val away = info.away

        for (market in asList(event.opt("markets"))) {
            val model = market.optString("model", "")
            val selections = asList(market.opt("selections"))
            if (selections.isEmpty()) continue

            for (sel in selections) {
                val coef = coefOf(sel) ?: continue
                val name = sel.optString("name", "")
                toLine(out, model, name, coef, home, away)
            }
        }
        return out
    }

    /** Поле приходит и массивом, и словарём: приводим к списку значений. */
    private fun asList(value: Any?): List<JSONObject> = when (value) {
        is org.json.JSONArray -> (0 until value.length())
            .mapNotNull { value.optJSONObject(it) }
        is JSONObject -> value.keys().asSequence().mapNotNull { value.optJSONObject(it) }.toList()
        else -> emptyList()
    }

    /** Коэффициент из дроби `price={n,d}`: десятичное значение равно `n/d + 1`. */
    private fun coefOf(sel: JSONObject): Double? {
        val price = sel.optJSONObject("coeff")?.optJSONObject("price") ?: return null
        val n = price.optDouble("n", Double.NaN)
        val d = price.optDouble("d", Double.NaN)
        if (n.isNaN() || d.isNaN() || d == 0.0) return null
        val coef = n / d + 1.0
        return if (coef > 1.0) round3(coef) else null
    }

    /**
     * Выборка рынка → ставка. Модель определяет рынок, а сторона — по названию:
     * у Marathon нет отдельного поля «хозяева/гости», имена команд вшиты в текст.
     */
    private fun toLine(
        out: MutableList<OddsLineEntity>,
        model: String,
        rawName: String,
        coef: Double,
        home: String,
        away: String
    ) {
        val name = rawName.trim().lowercase()
        when (model) {
            "MTCH_R" -> {
                if (name.contains("ничь")) {
                    add(out, "MATCH_RESULT", "DRAW", BINARY_LINE, coef, null)
                    return
                }
                when (sideOfTeam(name, home, away)) {
                    true -> add(out, "MATCH_RESULT", "HOME_WIN", BINARY_LINE, coef, null)
                    false -> add(out, "MATCH_RESULT", "AWAY_WIN", BINARY_LINE, coef, null)
                    null -> {}
                }
            }

            "MTCH_DC" -> {
                // «X (победа) или ничья» — хозяева не проиграют; «X или Y (победа)» —
                // гости не проиграют. Порядок слов в названии решает сторону.
                val homeIdx = name.indexOf(firstToken(home))
                val awayIdx = name.indexOf(firstToken(away))
                when {
                    homeIdx < 0 && awayIdx < 0 -> {}
                    homeIdx >= 0 && awayIdx < 0 -> add(out, "DOUBLE_CHANCE", "HOME", BINARY_LINE, coef, null)
                    awayIdx >= 0 && homeIdx < 0 -> add(out, "DOUBLE_CHANCE", "AWAY", BINARY_LINE, coef, null)
                }
            }

            "MTCH_HB" -> {
                // Фора зашита в название: «Авангард (−1)». Линия берётся из скобок,
                // сторона — по имени команды.
                val line = parseLineInBrackets(name) ?: return
                val isHome = sideOfTeam(name, home, away) ?: return
                // В базе линия хранится со стороны хозяев: фора гостей разворачивается.
                val stored = if (isHome) line else -line
                if (!HANDICAP_LINES.contains(stored)) return
                add(out, "HANDICAP", if (isHome) "HOME" else "AWAY", stored, coef, null)
            }

            "MTCH_TTLG" -> {
                val line = parseNumber(name) ?: return
                if (!MATCH_TOTAL_LINES.contains(line)) return
                val side = when {
                    name.contains("больше") -> "OVER"
                    name.contains("меньше") -> "UNDER"
                    else -> return
                }
                add(out, "TOTAL", side, line, coef, null)
            }

            "MTCH_T1TTLG", "MTCH_T2TTLG" -> {
                val line = parseNumber(name) ?: return
                if (!TEAM_TOTAL_LINES.contains(line)) return
                val side = when {
                    name.contains("больше") -> "OVER"
                    name.contains("меньше") -> "UNDER"
                    else -> return
                }
                // T1 — хозяева, T2 — гости; в teamRef хранится сторона рынка.
                val teamRef = if (model == "MTCH_T1TTLG") "HOME" else "AWAY"
                add(out, "TEAM_TOTAL", side, line, coef, teamRef)
            }
        }
    }

    private fun add(
        out: MutableList<OddsLineEntity>,
        market: String,
        side: String,
        line: Double,
        coef: Double,
        teamRef: String?
    ) {
        out += OddsLineEntity(
            gameId = 0L,
            bookmaker = BOOKMAKER,
            market = market,
            side = side,
            line = line,
            coef = coef,
            teamRef = teamRef,
            capturedAt = now()
        )
    }

    /**
     * Сторона по имени команды в тексте выборки; null — команда не опознана.
     *
     * Сначала сравнивается полное имя, и только потом первое слово. У пар вида
     * «Вестерн Мичиган Бронкос» / «Мичиган Тех Хаскис» общее слово «Мичиган» есть
     * в обеих строках, и сравнение по одному токену оставила бы сторону
     * неопределённой, хотя полное имя выбирает её однозначно.
     */
    private fun sideOfTeam(name: String, home: String, away: String): Boolean? {
        val homeFull = home.trim().lowercase()
        val awayFull = away.trim().lowercase()
        val hasHomeFull = homeFull.isNotEmpty() && name.contains(homeFull)
        val hasAwayFull = awayFull.isNotEmpty() && name.contains(awayFull)
        if (hasHomeFull != hasAwayFull) {
            return hasHomeFull
        }

        val homeToken = firstToken(home)
        val awayToken = firstToken(away)
        if (homeToken.isEmpty() && awayToken.isEmpty()) return null
        val hasHome = homeToken.isNotEmpty() && name.contains(homeToken)
        val hasAway = awayToken.isNotEmpty() && name.contains(awayToken)
        return when {
            hasHome && !hasAway -> true
            hasAway && !hasHome -> false
            else -> null
        }
    }

    /** Число из названия: «больше 5.5» → 5.5; поддержка запятой как разделителя. */
    private fun parseNumber(name: String): Double? {
        val match = Regex("(-?\\d+[.,]?\\d*)").find(name.replace(",", ".")) ?: return null
        return match.value.toDoubleOrNull()
    }

    /**
     * Линия из скобок названия: «авангард (-1)» → −1.0, «норильск (+1)» → 1.0.
     * Знак обязателен в учёте: без `+` половина выборок с положительной форой
     * не распознавалась и молча терялась.
     */
    private fun parseLineInBrackets(name: String): Double? {
        val match = Regex("\\(([+-]?\\d+[.,]?\\d*)\\)").find(name.replace(",", ".")) ?: return null
        return match.groupValues[1].toDoubleOrNull()
    }

    private fun firstToken(name: String): String =
        name.trim().lowercase().split(Regex("\\s+")).firstOrNull() ?: ""

    private fun round3(v: Double): Double = Math.round(v * 1000) / 1000.0

    private fun now(): String =
        DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(LocalDateTime.now())

    // --- Сопоставление события с матчем базы ---

    private suspend fun buildGameIndex(db: AppDatabase): Map<String, List<GameEntity>> {
        val today = LocalDate.now()
        val games = db.gameDao().upcomingAll(
            from = today.minusDays(1).toString(),
            to = today.plusDays(30).toString()
        )
        return games.groupBy { firstToken(it.homeName) }
    }

    /**
     * Матч базы для события: та же пара команд и та же дата.
     *
     * Чемпионат не сравнивается: Marathon подписывает турниры иначе, чем наша база
     * («НХЛ» против «NHL»), а пара команд с датой встречается в расписании один раз.
     */
    private fun chooseGame(
        index: Map<String, List<GameEntity>>,
        ev: EventInfo
    ): GameEntity? {
        val candidates = index[firstToken(ev.home)] ?: return null
        return candidates.firstOrNull { g ->
            g.playDate == ev.kickoff.toString() &&
                sameTeam(g.homeName, ev.home) &&
                sameTeam(g.awayName, ev.away)
        }
    }

    private fun sameTeam(a: String, b: String): Boolean {
        val ta = firstToken(a)
        val tb = firstToken(b)
        if (ta.isEmpty() || tb.isEmpty()) return false
        return ta == tb || a.equals(b, ignoreCase = true)
    }

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
}