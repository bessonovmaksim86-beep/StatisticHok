package ru.hockey.stats.data.importdump

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.hockey.stats.data.db.AppDatabase
import ru.hockey.stats.data.db.CalcRunEntity
import ru.hockey.stats.data.db.GameEntity
import ru.hockey.stats.data.db.GamePeriodEntity
import ru.hockey.stats.data.db.LeagueEntity
import ru.hockey.stats.data.db.MarketStatEntity
import ru.hockey.stats.data.db.OddsLineEntity
import ru.hockey.stats.data.db.PickSelectionEntity
import ru.hockey.stats.data.db.PredictionEntity
import ru.hockey.stats.data.db.TeamEntity
import java.util.zip.GZIPInputStream

/**
 * Импорт стартового дампа в локальную базу.
 *
 * Дамп готовит [hockey/tools/export_dump.js]: он выгружает из MySQL только то, что
 * приложению нужно — последние прогоны методов, будущие матчи и котировки на них.
 * Историческая статистика остаётся в MySQL, потому что пересчёт выполняет бэкенд.
 *
 * Файл лежит в assets сжатым: JSON табличного вида даёт около двадцати раз, а APK
 * не должен раздуваться ради данных, которые всё равно окажутся в локальной базе.
 */
object DumpImporter {

    /** Имя файла дампа в assets. Gradle автоматически распаковывает .gz при сборке APK. */
    const val ASSET = "dump.json"

    /** Что импортировано и сколько строк пришло в каждую таблицу. */
    data class Result(
        val leagues: Int,
        val teams: Int,
        val games: Int,
        val periods: Int,
        val runs: Int,
        val stats: Int,
        val odds: Int,
        val predictions: Int,
        val selections: Int,
        val source: String
    ) {
        val total: Int
            get() = leagues + teams + games + periods + runs + stats + odds + predictions + selections
    }

    /**
     * Импортирует дамп из assets, полностью заменив содержимое таблиц.
     *
     * Замена целиком, а не слияние: дамп — снимок состояния базы, и оставлять от
     * прежнего импорта строки означало бы смешать два разных снимка.
     */
    suspend fun importFromAssets(context: Context, assetName: String = ASSET): Result =
        withContext(Dispatchers.IO) {
            val db = AppDatabase.get(context)
            // Gradle автоматически распаковывает .gz файлы при сборке APK,
            // поэтому читаем как обычный текст без GZIPInputStream.
            val text = context.assets.open(assetName).bufferedReader().use { it.readText() }
            val root = JSONObject(text)

            db.importDao().clearAll()

            val leagues = array(root, "league")
            db.leagueDao().insertAll(leagues.objects().map {
                LeagueEntity(
                    id = it.long("id"),
                    code = it.str("code"),
                    name = it.str("name"),
                    country = it.optStr("country"),
                    source = it.optStr("source") ?: "MANUAL"
                )
            })

            val teams = array(root, "team")
            db.teamDao().insertAll(teams.objects().map {
                TeamEntity(
                    id = it.long("id"),
                    leagueId = it.long("leagueId"),
                    name = it.str("name"),
                    shortName = it.optStr("shortName"),
                    externalId = it.optStr("externalId")
                )
            })

            val games = array(root, "game")
            db.gameDao().insertAll(games.objects().map {
                GameEntity(
                    id = it.long("id"),
                    leagueId = it.long("leagueId"),
                    season = it.str("season"),
                    playDate = it.str("playDate"),
                    kickoffAt = it.optStr("kickoffAt"),
                    homeTeamId = it.long("homeTeamId"),
                    awayTeamId = it.long("awayTeamId"),
                    homeScore = it.optInt("homeScore"),
                    awayScore = it.optInt("awayScore"),
                    status = it.optStr("status") ?: GameEntity.SCHEDULED,
                    periodType = it.optStr("periodType"),
                    source = it.optStr("source") ?: "MANUAL",
                    externalId = it.optStr("externalId"),
                    leagueCode = it.str("leagueCode"),
                    homeName = it.str("homeName"),
                    awayName = it.str("awayName")
                )
            })

            val periods = array(root, "gamePeriod")
            db.gamePeriodDao().insertAll(periods.objects().map {
                GamePeriodEntity(
                    id = it.long("id"),
                    gameId = it.long("gameId"),
                    periodNo = it.int("periodNo"),
                    homeGoals = it.int("homeGoals"),
                    awayGoals = it.int("awayGoals")
                )
            })

            val runs = array(root, "calcRun")
            db.calcRunDao().insertAll(runs.objects().map {
                CalcRunEntity(
                    id = it.long("id"),
                    leagueCode = it.str("leagueCode"),
                    method = it.str("method"),
                    windowSize = it.int("windowSize", 10),
                    startedAt = it.str("startedAt"),
                    finishedAt = it.optStr("finishedAt"),
                    gamesTotal = it.int("gamesTotal"),
                    status = it.optStr("status") ?: CalcRunEntity.RUNNING,
                    message = it.optStr("message")
                )
            })

            val stats = array(root, "marketStat")
            db.marketStatDao().insertAll(stats.objects().map {
                MarketStatEntity(
                    id = it.long("id"),
                    calcRunId = it.long("calcRunId"),
                    leagueCode = it.str("leagueCode"),
                    season = it.optStr("season") ?: "",
                    method = it.str("method"),
                    market = it.str("market"),
                    side = it.str("side"),
                    line = it.dbl("line"),
                    teamRef = it.optStr("teamRef"),
                    wins = it.int("wins"),
                    losses = it.int("losses"),
                    pushes = it.int("pushes"),
                    priced = it.int("priced"),
                    maxStreak = it.int("maxStreak"),
                    currentStreak = it.int("currentStreak"),
                    avgStreak = it.dbl("avgStreak"),
                    currentDrawdown = it.dbl("currentDrawdown"),
                    maxDrawdown = it.dbl("maxDrawdown"),
                    roi = it.dbl("roi"),
                    avgCoef = it.optDbl("avgCoef")
                )
            })

            val odds = array(root, "oddsLine")
            db.oddsLineDao().insertAll(odds.objects().map {
                OddsLineEntity(
                    id = it.long("id"),
                    gameId = it.long("gameId"),
                    bookmaker = it.optStr("bookmaker") ?: "MANUAL",
                    market = it.str("market"),
                    side = it.str("side"),
                    line = it.dbl("line"),
                    coef = it.dbl("coef"),
                    teamRef = it.optStr("teamRef"),
                    capturedAt = it.optStr("capturedAt")
                )
            })

            val predictions = array(root, "prediction")
            db.predictionDao().insertAll(predictions.objects().map {
                PredictionEntity(
                    id = it.long("id"),
                    calcRunId = it.long("calcRunId"),
                    gameId = it.long("gameId"),
                    method = it.str("method"),
                    market = it.str("market"),
                    side = it.str("side"),
                    line = it.dbl("line"),
                    expected = it.optDbl("expected"),
                    hitRate = it.optDbl("hitRate"),
                    roi = it.optDbl("roi"),
                    samples = it.int("samples"),
                    maxStreak = it.int("maxStreak"),
                    note = it.optStr("note"),
                    createdAt = it.optStr("createdAt")
                )
            })

            val selections = array(root, "pickSelection")
            db.pickSelectionDao().insertAll(selections.objects().map {
                PickSelectionEntity(
                    id = it.long("id"),
                    leagueCode = it.str("leagueCode"),
                    method = it.str("method"),
                    market = it.str("market"),
                    side = it.str("side"),
                    line = it.dbl("line"),
                    teamRef = it.optStr("teamRef"),
                    createdAt = it.optStr("createdAt")
                )
            })

            Result(
                leagues = leagues.length(),
                teams = teams.length(),
                games = games.length(),
                periods = periods.length(),
                runs = runs.length(),
                stats = stats.length(),
                odds = odds.length(),
                predictions = predictions.length(),
                selections = selections.length(),
                source = root.optStr("source") ?: ""
            )
        }

    private fun array(root: JSONObject, name: String): JSONArray =
        root.optJSONArray(name) ?: JSONArray()

    /**
     * JSONArray как список объектов. У [JSONArray] нет `.map{}` в Kotlin, поэтому
     * строки дампа сначала приводятся к [List], и только потом маппятся в сущности.
     * Пустые/некорректные элементы пропускаются: дамп мог прийти с пропуском строки.
     */
    private fun JSONArray.objects(): List<JSONObject> {
        val out = ArrayList<JSONObject>(length())
        for (i in 0 until length()) {
            optJSONObject(i)?.let { out.add(it) }
        }
        return out
    }

    // --- Чтение полей с приведением типов ---
    //
    // Дамп приходит из Node, где целые и дробные значения неразличимы, а отсутствующая
    // колонка — это null, а не пустая строка. Поэтому каждое поле читается явно.

    private fun JSONObject.long(key: String): Long = optLong(key)

    private fun JSONObject.int(key: String, default: Int = 0): Int =
        if (isNull(key)) default else optInt(key, default)

    private fun JSONObject.dbl(key: String): Double = optDouble(key)

    private fun JSONObject.str(key: String): String = optString(key)

    private fun JSONObject.optStr(key: String): String? =
        if (isNull(key)) null else optString(key)

    private fun JSONObject.optInt(key: String): Int? =
        if (isNull(key)) null else optInt(key)

    private fun JSONObject.optDbl(key: String): Double? =
        if (isNull(key)) null else optDouble(key)
}