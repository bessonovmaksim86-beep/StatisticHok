package ru.hockey.stats.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Локальная база приложения.
 *
 * [exportSchema] и [version] заданы явно: схема повторяет MySQL бэкенда, и при её
 * изменении старую базу нужно уметь пересоздать, а не мигрировать на ходу.
 */
@Database(
    entities = [
        LeagueEntity::class,
        TeamEntity::class,
        GameEntity::class,
        GamePeriodEntity::class,
        OddsLineEntity::class,
        CalcRunEntity::class,
        MarketStatEntity::class,
        PredictionEntity::class,
        PickSelectionEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun leagueDao(): LeagueDao
    abstract fun teamDao(): TeamDao
    abstract fun gameDao(): GameDao
    abstract fun gamePeriodDao(): GamePeriodDao
    abstract fun oddsLineDao(): OddsLineDao
    abstract fun calcRunDao(): CalcRunDao
    abstract fun marketStatDao(): MarketStatDao
    abstract fun predictionDao(): PredictionDao
    abstract fun pickSelectionDao(): PickSelectionDao
    abstract fun importDao(): ImportDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "hockey_stats.db"
            )
                // Дамп может приехать с другой версии схемы: целиком пересоздать базу
                // дешевле и честнее, чем тащить миграции по девяти таблицам.
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
    }
}