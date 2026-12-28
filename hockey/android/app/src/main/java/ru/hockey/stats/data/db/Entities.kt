package ru.hockey.stats.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Локальные таблицы приложения — повторение схемы MySQL бэкенда.
 *
 * Названия колонок совпадают с базой, чтобы дамп переносился один в один и его можно
 * было сверить с тем, что показывает веб-интерфейс.
 */

@Entity(tableName = "league")
data class LeagueEntity(
    @PrimaryKey val id: Long,
    val code: String,
    val name: String,
    val country: String? = null,
    val source: String = "MANUAL"
)

@Entity(
    tableName = "team",
    indices = [Index(value = ["leagueId", "name"], unique = true)]
)
data class TeamEntity(
    @PrimaryKey val id: Long,
    val leagueId: Long,
    val name: String,
    val shortName: String? = null,
    val externalId: String? = null
)

/**
 * Матч. [homeTeamId]/[awayTeamId] ссылаются на [TeamEntity.id]; в Room внешние ключи
 * не объявлены намеренно — дамп может приехать в любом порядке, а связность
 * обеспечивается импортом.
 */
@Entity(
    tableName = "game",
    indices = [Index("playDate"), Index("status"), Index(value = ["leagueCode", "season"])]
)
data class GameEntity(
    @PrimaryKey val id: Long,
    val leagueId: Long,
    val season: String,
    val playDate: String,
    val kickoffAt: String? = null,
    val homeTeamId: Long,
    val awayTeamId: Long,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val status: String = "SCHEDULED",
    val periodType: String? = null,
    val source: String = "MANUAL",
    val externalId: String? = null,
    val leagueCode: String = "",
    val homeName: String = "",
    val awayName: String = ""
) {
    companion object {
        const val FINAL = "FINAL"
        const val SCHEDULED = "SCHEDULED"
        const val LIVE = "LIVE"
    }

    fun isFinal() = status == FINAL

    fun isUpcoming() = status == SCHEDULED || status == LIVE
}

@Entity(tableName = "game_period")
data class GamePeriodEntity(
    @PrimaryKey val id: Long,
    val gameId: Long,
    val periodNo: Int,
    val homeGoals: Int = 0,
    val awayGoals: Int = 0
)

/** Коэффициент на рынок матча: [teamRef] заполнен у рынков одной команды. */
@Entity(
    tableName = "odds_line",
    indices = [Index("gameId"), Index(value = ["gameId", "bookmaker"], name = "index_odds_line_game_book")]
)
data class OddsLineEntity(
    // id присваивает база: котировки приходят из фида пачкой и без внешних ключей,
    // а повторная загрузка линии должна заменять прежние значения, а не плодить дубли.
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameId: Long,
    val bookmaker: String = "MANUAL",
    val market: String,
    val side: String,
    val line: Double,
    val coef: Double,
    val teamRef: String? = null,
    val capturedAt: String? = null
)

/** Запуск расчёта: по нему находится «свежая» статистика метода. */
@Entity(
    tableName = "calc_run",
    indices = [Index(value = ["leagueCode", "method", "status"])]
)
data class CalcRunEntity(
    @PrimaryKey val id: Long,
    val leagueCode: String,
    val method: String,
    val windowSize: Int = 10,
    val startedAt: String,
    val finishedAt: String? = null,
    val gamesTotal: Int = 0,
    val status: String = "RUNNING",
    val message: String? = null
) {
    companion object {
        const val DONE = "DONE"
        const val RUNNING = "RUNNING"
    }
}

/**
 * Статистика рынка метода. Именно отсюда берутся серии для алертов:
 * [currentStreak] — сколько ставок подряд не зашло, [maxStreak] — худшая такая серия.
 *
 * [leagueCode] хранится в строке, а не ссылкой на [LeagueEntity]: в исходной схеме
 * статистика привязана к прогону ([calcRunId]), а лига дублируется для быстрых выборок.
 */
@Entity(
    tableName = "market_stat",
    indices = [Index("calcRunId"), Index(value = ["leagueCode", "method"])]
)
data class MarketStatEntity(
    @PrimaryKey val id: Long,
    val calcRunId: Long,
    val leagueCode: String,
    val season: String = "",
    val method: String,
    val market: String,
    val side: String,
    val line: Double,
    val teamRef: String? = null,
    val wins: Int = 0,
    val losses: Int = 0,
    val pushes: Int = 0,
    val priced: Int = 0,
    val maxStreak: Int = 0,
    val currentStreak: Int = 0,
    val avgStreak: Double = 0.0,
    val currentDrawdown: Double = 0.0,
    val maxDrawdown: Double = 0.0,
    val roi: Double = 0.0,
    val avgCoef: Double? = null
) {
    fun samples() = wins + losses

    fun hitRate(): Double = if (samples() == 0) 0.0 else wins * 100.0 / samples()
}

/** Прогноз на конкретный матч — источник списка «где ставить». */
@Entity(
    tableName = "prediction",
    indices = [Index("gameId"), Index("calcRunId")]
)
data class PredictionEntity(
    @PrimaryKey val id: Long,
    val calcRunId: Long,
    val gameId: Long,
    val method: String,
    val market: String,
    val side: String,
    val line: Double,
    val expected: Double? = null,
    val hitRate: Double? = null,
    val roi: Double? = null,
    val samples: Int = 0,
    val maxStreak: Int = 0,
    val note: String? = null,
    val createdAt: String? = null
)

/** Отметки «в подбор» из веб-интерфейса: ограничивают, что попадает в прогнозы. */
@Entity(tableName = "pick_selection")
data class PickSelectionEntity(
    @PrimaryKey val id: Long,
    val leagueCode: String,
    val method: String,
    val market: String,
    val side: String,
    val line: Double,
    val teamRef: String? = null,
    val createdAt: String? = null
)