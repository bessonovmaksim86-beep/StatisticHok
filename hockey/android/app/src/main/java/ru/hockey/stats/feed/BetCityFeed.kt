package ru.hockey.stats.feed

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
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
 * Прематч-линия BetCity: весь хоккей одним запросом, без ключа и антибота.
 *
 * Порт [ru.hockey.stats.feed.BetCityLiveFeedService]. Ответ отдаёт объект
 * `reply.sports["7"]` (7 — хоккей), внутри — чемпионаты, в них события, в событии
 * `main` — рынки. Коэффициент уже десятичный (`kf`), линия — в `lv` или в самой
 * колонке рынка (`Tot`, `F1`, `F2`).
 *
 * В отличие от бэкенда, приложение не создаёт чемпионаты и не заводит матчи:
 * расписание ведёт бэкенд, а телефон только подтягивает котировки к уже известным
 * матчам. Иначе две стороны начинали бы заводить одну и ту же пару по-разному.
 */
object BetCityFeed {

    /** Хоккей в классификации BetCity. */
    private const val HOCKEY_SPORT_ID = "7"

    private const val URL = "https://ad.betcity.ru/d/off/events?ids_sp=$HOCKEY_SPORT_ID"

    /** Идентификаторы рынков в `main` события. */
    private const val MARKET_RESULT = "69"
    private const val MARKET_DOUBLE_CHANCE = "70"
    private const val MARKET_HANDICAP = "71"
    private const val MARKET_TOTAL = "72"

    /**
     * Чемпионат не про матч: статистика дня, спецставки, броски, вбрасывания и
     * «победитель турнира». Те же подсказки, что и в бэкенде.
     */
    private val NON_MATCH_CHAMPIONS = listOf(
        "Статистика", "Специальные", "Штрафное", "Броски", "Вбрасывания",
        "Голы в бол", "Видеопросмотры", "Победитель", "Итоги", "Кто выше",
        "Вылет", "Пара финалистов", "Первые матчи"
    )

    /**
     * Название чемпионата BetCity → код лиги. Сравнение по подстроке, порядок важен:
     * «Чехия» проверяется раньше «Extraliga», иначе словацкая Extraliga уезжала бы
     * в чешский чемпионат.
     */
    private val LEAGUE_CODES: List<Pair<String, String>> = listOf(
        "Чехия" to "CZE",
        "КХЛ" to "KHL",
        "ВХЛ" to "VHL",
        "АХЛ" to "AHL",
        "AHL" to "AHL",
        "SHL" to "SHL",
        "Liiga" to "LIIGA",
        "DEL" to "DEL",
        "National League" to "NLA",
        "NHL" to "NHL"
    )

    /**
     * Чемпионаты, содержащие название нашей лиги, но являющиеся другим турниром:
     * BetCity печатает и «Чехия. Extraliga», и «Чехия. Maxa Liga».
     */
    private val OTHER_DIVISIONS = listOf("Maxa Liga", "DEL2")

    /** Линии, по которым ставка вообще может существовать (см. [ru.hockey.stats.calc.ScorePicks]). */
    private val MATCH_TOTAL_LINES = setOf(4.5, 5.5, 6.5)
    private val HANDICAP_LINES = setOf(-1.5, -0.5, 0.5, 1.5)

    /** Служебная линия бинарных рынков: у «исхода матча» линии нет. */
    private const val BINARY_LINE = 0.5

    private const val BOOKMAKER = "BetCity"

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Что пришло и что удалось разложить. */
    data class Result(
        val events: Int,
        val matched: Int,
        val lines: Int,
        val error: String? = null
    )

    /**
     * Загружает линию и сохраняет котировки к будущим матчам базы.
     *
     * Возвращает [Result] с признаком ошибки: при недоступности источника интерфейс
     * должен показать, что линия не обновилась, а не «обновлено, но пусто».
     */
    suspend fun refresh(context: Context): Result = withContext(Dispatchers.IO) {
        val body = try {
            val request = Request.Builder()
                .url(URL)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext Result(0, 0, 0, "HTTP ${response.code}")
                response.body?.string()
                    ?: return@withContext Result(0, 0, 0, "пустое тело ответа")
            }
        } catch (e: Exception) {
            return@withContext Result(0, 0, 0, e.message)
        }

        val root = try {
            JSONObject(body)
        } catch (e: Exception) {
            // Антибот или страница ошибки приходят с кодом 200 и HTML в теле.
            return@withContext Result(0, 0, 0, "не JSON: ${e.message}")
        }

        val sport = root.optJSONObject("reply")
            ?.optJSONObject("sports")
            ?.optJSONObject(HOCKEY_SPORT_ID)
            ?: return@withContext Result(0, 0, 0, "в ответе нет хоккея")

        val events = parseEvents(sport)
        if (events.isEmpty()) {
            return@withContext Result(0, 0, 0, "в линии нет событий")
        }

        val db = AppDatabase.get(context)
        val index = buildGameIndex(db)

        var matched = 0
        var lines = 0
        for (ev in events) {
            val game = chooseGame(index, ev) ?: continue
            matched++
            val odds = parseMarkets(ev)
            if (odds.isEmpty()) continue
            // Котировки пишутся под конкретный матч: id присваивает Room, а gameId
            // подставляется здесь, потому что событие и матч — разные сущности.
            db.oddsLineDao().insertAll(odds.map { it.copy(gameId = game.id) })
            lines += odds.size
        }

        Result(events.size, matched, lines)
    }

    /** Событие линии: команды, время начала и исходный JSON рынка. */
    data class EventInfo(
        val eventId: Long,
        val home: String,
        val away: String,
        val leagueCode: String,
        val kickoff: LocalDate,
        val raw: JSONObject
    )

    /**
     * События линии. [org.json] не итерирует объект как массив, поэтому чемпионаты и
     * события перебираются по ключам — в отличие от Jackson в бэкенде.
     */
    private fun parseEvents(sport: JSONObject): List<EventInfo> {
        val out = mutableListOf<EventInfo>()
        val champs = sport.optJSONObject("chmps") ?: return out
        for (champId in champs.keys()) {
            val champ = champs.optJSONObject(champId) ?: continue
            val champName = champ.optString("name_ch", "")
            if (NON_MATCH_CHAMPIONS.any { champName.contains(it) }) continue

            val leagueCode = leagueCode(champName) ?: continue

            val evts = champ.optJSONObject("evts") ?: continue
            for (eventId in evts.keys()) {
                val ev = evts.optJSONObject(eventId) ?: continue
                val home = ev.optString("name_ht", "")
                val away = ev.optString("name_at", "")
                val dateEv = ev.optLong("date_ev", 0)
                if (home.isEmpty() || away.isEmpty() || dateEv == 0L) continue
                // «Статистика игрового дня» подписывает команды как «Хозяева (голы)».
                if (home.contains("(голы)")) continue

                val kickoff = Instant.ofEpochSecond(dateEv)
                    .atZone(ZoneId.of("UTC"))
                    .toLocalDate()
                out += EventInfo(
                    eventId = ev.optLong("id_ev", 0L),
                    home = home,
                    away = away,
                    leagueCode = leagueCode,
                    kickoff = kickoff,
                    raw = ev
                )
            }
        }
        return out
    }

    /** Код лиги по названию чемпионата; null — чемпионат не наш или другой дивизион. */
    fun leagueCode(champName: String?): String? {
        if (champName.isNullOrBlank()) return null
        if (OTHER_DIVISIONS.any { champName.contains(it) }) return null
        return LEAGUE_CODES.firstOrNull { champName.contains(it.first) }?.second
    }

    /**
     * Рынки события → котировки. Коэффициент округляется до трёх знаков: столько же
     * хранит колонка `odds_line`.
     */
    private fun parseMarkets(ev: EventInfo): List<OddsLineEntity> {
        val out = mutableListOf<OddsLineEntity>()
        val main = ev.raw.optJSONObject("main") ?: return out

        for (marketId in main.keys()) {
            val market = main.optJSONObject(marketId) ?: continue
            val data = market.optJSONObject("data") ?: continue
            // data — объект {eventId: {blocks: {...}}}; событие одно, берём первый ключ.
            val dataKey = data.keys().asSequence().firstOrNull() ?: continue
            val blocks = data.optJSONObject(dataKey)?.optJSONObject("blocks") ?: continue

            for (blockId in blocks.keys()) {
                val block = blocks.optJSONObject(blockId) ?: continue
                when (marketId) {
                    MARKET_RESULT -> {
                        addCoef(out, "MATCH_RESULT", "HOME_WIN", BINARY_LINE, block.optJSONObject("P1"))
                        addCoef(out, "MATCH_RESULT", "AWAY_WIN", BINARY_LINE, block.optJSONObject("P2"))
                        addCoef(out, "MATCH_RESULT", "DRAW", BINARY_LINE, block.optJSONObject("X"))
                    }
                    MARKET_DOUBLE_CHANCE -> {
                        addCoef(out, "DOUBLE_CHANCE", "HOME", BINARY_LINE, block.optJSONObject("1X"))
                        addCoef(out, "DOUBLE_CHANCE", "AWAY", BINARY_LINE, block.optJSONObject("X2"))
                    }
                    MARKET_HANDICAP -> parseHandicap(out, block)
                    MARKET_TOTAL -> parseTotal(out, block)
                }
            }
        }
        return out
    }

    /**
     * «Фора»: `F1`/`F2` — линии, `Kf_F1`/`Kf_F2` — коэффициенты. В базе линия хранится
     * со стороны хозяев, поэтому фора гостей разворачивается по знаку.
     */
    private fun parseHandicap(out: MutableList<OddsLineEntity>, block: JSONObject) {
        val lineHome = line(block.opt("F1"), block.optJSONObject("Kf_F1"))
        if (lineHome != null && HANDICAP_LINES.contains(lineHome)) {
            addCoef(out, "HANDICAP", "HOME", lineHome, block.optJSONObject("Kf_F1"))
        }
        val lineAway = line(block.opt("F2"), block.optJSONObject("Kf_F2"))
        if (lineAway != null) {
            val homeSide = -lineAway
            if (HANDICAP_LINES.contains(homeSide)) {
                addCoef(out, "HANDICAP", "AWAY", homeSide, block.optJSONObject("Kf_F2"))
            }
        }
    }

    /** «Тотал»: `Tot` — линия, `Tb`/`Tm` — больше/меньше. */
    private fun parseTotal(out: MutableList<OddsLineEntity>, block: JSONObject) {
        val over = block.optJSONObject("Tb")
        val under = block.optJSONObject("Tm")
        val line = line(block.opt("Tot"), over) ?: return
        if (!MATCH_TOTAL_LINES.contains(line)) return
        addCoef(out, "TOTAL", "OVER", line, over)
        addCoef(out, "TOTAL", "UNDER", line, under)
    }

    /** Коэффициент из `kf`; пропуск, если ставки нет или коэффициент ≤ 1. */
    private fun addCoef(
        out: MutableList<OddsLineEntity>,
        market: String,
        side: String,
        line: Double,
        sel: JSONObject?
    ) {
        if (sel == null) return
        val kf = sel.optDouble("kf", 0.0)
        if (kf <= 1.0) return
        out += OddsLineEntity(
            gameId = 0L,
            bookmaker = BOOKMAKER,
            market = market,
            side = side,
            line = line,
            coef = round3(kf),
            teamRef = null,
            capturedAt = now()
        )
    }

    /** Линия из прямого значения или из `lv` выборки. */
    private fun line(direct: Any?, sel: JSONObject?): Double? {
        val value = when {
            direct is Number -> direct.toDouble()
            sel != null -> sel.optDouble("lv", Double.NaN).takeIf { !it.isNaN() }
            else -> null
        } ?: return null
        return round2(value)
    }

    private fun round3(v: Double): Double = Math.round(v * 1000) / 1000.0

    private fun round2(v: Double): Double = Math.round(v * 100) / 100.0

    private fun now(): String =
        DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(LocalDateTime.now())

    // --- Сопоставление события с матчем базы ---

    /**
     * Матчи базы в окне ±1 день от сегодня, проиндексированные по первому слову имени
     * домашней команды. Индекс по слову, а не по полному имени: источники подписывают
     * команды по-разному, и «Амур» должно находиться как «Амур Хабаровск».
     *
     * Выборка идёт по всему расписанию, а не по одной лиге: линия печатает чемпионаты,
     * коды которых в базе могут отличаться от наших.
     */
    private suspend fun buildGameIndex(db: AppDatabase): Map<String, List<GameEntity>> {
        val today = LocalDate.now()
        val games = db.gameDao().upcomingAll(
            from = today.minusDays(1).toString(),
            to = today.plusDays(30).toString()
        )
        return games.groupBy { firstToken(it.homeName) }
    }

    /** Матч базы для события: та же лига, та же дата и совпадение имён. */
    private fun chooseGame(
        index: Map<String, List<GameEntity>>,
        ev: EventInfo
    ): GameEntity? {
        val candidates = index[firstToken(ev.home)] ?: return null
        return candidates.firstOrNull { g ->
            g.leagueCode == ev.leagueCode &&
                g.playDate == ev.kickoff.toString() &&
                sameTeam(g.homeName, ev.home) &&
                sameTeam(g.awayName, ev.away)
        }
    }

    /**
     * Совпадение имён команды: источники пишут по-разному, поэтому сравниваются
     * первые два значимых слова. «Берлин Айсберен» и «Айсберен Берлин» — одна команда.
     */
    private fun sameTeam(a: String, b: String): Boolean {
        val ta = firstToken(a)
        val tb = firstToken(b)
        if (ta.isEmpty() || tb.isEmpty()) return false
        return ta == tb || a.equals(b, ignoreCase = true)
    }

    private fun firstToken(name: String): String =
        name.trim().lowercase().split(Regex("\\s+")).firstOrNull() ?: ""

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
}