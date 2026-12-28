package ru.hockey.stats.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/**
 * Запросы к локальной базе.
 *
 * Формулировки повторяют запросы бэкенда ([ru.hockey.stats.repo.MarketStatRepository]),
 * чтобы алерты на телефоне давали те же рынки, что и веб-интерфейс.
 */

@Dao
interface LeagueDao {

    @Query("select * from league order by code")
    suspend fun all(): List<LeagueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<LeagueEntity>)
}

@Dao
interface TeamDao {

    @Query("select * from team where leagueId = :leagueId order by name")
    suspend fun byLeague(leagueId: Long): List<TeamEntity>

    @Query("select * from team where id in (:ids)")
    suspend fun byIds(ids: List<Long>): List<TeamEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<TeamEntity>)
}

@Dao
interface GameDao {

    /**
     * Ближайшие матчи чемпионата в диапазоне дат. Верхняя граница нужна так же, как
     * в бэкенде: алерт показывает ставку на несколько дней вперёд, а не на весь сезон.
     */
    @Query("""
        select * from game
        where leagueCode = :league and status in ('SCHEDULED','LIVE')
          and playDate between :from and :to
        order by playDate asc, id asc
        """)
    suspend fun upcoming(league: String, from: String, to: String): List<GameEntity>

    /**
     * Все будущие матчи (любой лиги) в диапазоне дат: подкачка линии ищет матч среди
     * всего расписания, а не только выбранного чемпионата.
     */
    @Query("""
        select * from game
        where status in ('SCHEDULED','LIVE') and playDate between :from and :to
        order by playDate asc
        """)
    suspend fun upcomingAll(from: String, to: String): List<GameEntity>

    /**
     * Все матчи чемпионата, сортировка по дате убыв. — вкладка «Матчи» показывает
     * свежие сверху. Лимит не ставим: на телефоне фильтрует пользователь, а не база.
     */
    @Query("select * from game where leagueCode = :league order by playDate desc, id desc")
    suspend fun byLeague(league: String): List<GameEntity>

    @Query("select count(*) from game")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<GameEntity>)

    @Query("delete from game")
    suspend fun clear()
}

@Dao
interface CalcRunDao {

    /**
     * Последний завершённый прогон метода. В бэкенде это
     * [ru.hockey.stats.repo.CalcRunRepository.findDoneByLeagueAndMethod].
     */
    @Query("""
        select * from calc_run
        where leagueCode = :league and method = :method and status = 'DONE'
        order by id desc limit 1
        """)
    suspend fun latestDone(league: String, method: String): CalcRunEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<CalcRunEntity>)
}

@Dao
interface MarketStatDao {

    /**
     * Рынки последнего прогона метода.
     *
     * Серия непопаданий ([MarketStatEntity.currentStreak]) ведётся по всей хронологии
     * метода и не режется сезоном, поэтому строки разных сезонов одного рынка несут
     * одинаковые current/max: дубли убираются на стороне сервис-слоя.
     */
    @Query("""
        select * from market_stat
        where calcRunId in (:runIds)
        order by method asc, roi desc
        """)
    suspend fun byRunIds(runIds: List<Long>): List<MarketStatEntity>

    @Query("select distinct method from calc_run where leagueCode = :league and status = 'DONE' order by method")
    suspend fun methods(league: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<MarketStatEntity>)
}

@Dao
interface GamePeriodDao {

    @Query("select * from game_period where gameId = :gameId order by periodNo")
    suspend fun byGame(gameId: Long): List<GamePeriodEntity>

    /** Все периоды: для вкладки «Матчи» грузим пачкой и группируем по gameId в памяти. */
    @Query("select * from game_period order by gameId, periodNo")
    suspend fun all(): List<GamePeriodEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<GamePeriodEntity>)
}

@Dao
interface OddsLineDao {

    @Query("select * from odds_line where gameId = :gameId")
    suspend fun byGame(gameId: Long): List<OddsLineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<OddsLineEntity>)
}

@Dao
interface PredictionDao {

    @Query("""
        select * from prediction where gameId = :gameId order by roi desc
        """)
    suspend fun byGame(gameId: Long): List<PredictionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<PredictionEntity>)
}

@Dao
interface PickSelectionDao {

    @Query("select * from pick_selection where leagueCode = :league")
    suspend fun byLeague(league: String): List<PickSelectionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<PickSelectionEntity>)
}

/**
 * Полная замена справочников при импорте дампа. В одной транзакции, чтобы приложение
 * не показало половину данных: импорт либо прошёл целиком, либо база осталась прежней.
 */
@Dao
interface ImportDao {

    @Query("delete from market_stat")
    suspend fun clearMarketStat()

    @Query("delete from prediction")
    suspend fun clearPrediction()

    @Query("delete from calc_run")
    suspend fun clearCalcRun()

    @Query("delete from odds_line")
    suspend fun clearOddsLine()

    @Query("delete from game_period")
    suspend fun clearGamePeriod()

    @Query("delete from pick_selection")
    suspend fun clearPickSelection()

    @Query("delete from team")
    suspend fun clearTeam()

    @Query("delete from league")
    suspend fun clearLeague()

    @Transaction
    suspend fun clearAll() {
        clearMarketStat()
        clearPrediction()
        clearCalcRun()
        clearOddsLine()
        clearGamePeriod()
        clearPickSelection()
        clearTeam()
        clearLeague()
    }
}