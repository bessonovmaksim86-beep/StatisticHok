package ru.hockey.stats.alert

import ru.hockey.stats.calc.MarketLabels
import ru.hockey.stats.data.db.AppDatabase
import ru.hockey.stats.data.db.GameEntity
import ru.hockey.stats.data.db.MarketStatEntity
import java.time.LocalDate

/**
 * Алерты «просадка на исходе»: у выбранного метода текущая серия непопаданий сравнялась
 * с худшей за историю или отстала от неё на одну.
 *
 * Порт [ru.hockey.stats.service.DrawdownAlertService] — правило то же, что и на бэкенде,
 * чтобы телефон и веб-интерфейс не расходились в оценках.
 *
 * Считаются именно **серии непопаданий** ([MarketStatEntity.currentStreak] и
 * [MarketStatEntity.maxStreak]), а не падение счёта в единицах ставки: условие
 * «текущая ≥ максимум − 1» для дробной просадки зависело бы от коэффициентов и не
 * читалось бы как «3 из 3».
 */
object DrawdownAlerts {

    /**
     * Насколько текущая просадка может отставать от максимальной и всё ещё считаться
     * сигналом. Значение совпадает с [ru.hockey.stats.service.DrawdownAlertService].
     */
    const val NEAR_MAX_GAP = 1

    /** Сколько ближайших дней матчей показывать в алерте. */
    const val HORIZON_DAYS = 7

    /** Сколько ставок показывать на один матч: у метода их много, уведомление не резиновое. */
    const val MAX_PICKS_PER_GAME = 5

    /** Рынок без такой истории — не провал, а обычное начало работы метода. */
    const val MIN_HISTORY = 2

    /** Состояние алерта: серия достигла рекорда или осталась в одной от него. */
    enum class Status { MAX, NEAR_MAX }

    /**
     * Один рынок метода, дошедший до порога.
     *
     * @param bet    название ставки в том виде, в каком его показывает интерфейс
     * @param status [Status.MAX] — текущая серия равна рекорду, [Status.NEAR_MAX] — на
     *               [NEAR_MAX_GAP] меньше: если ставка не зайдёт, рекорд будет побит
     */
    data class Alert(
        val method: String,
        val bet: String,
        val currentStreak: Int,
        val maxStreak: Int,
        val status: Status,
        val matches: List<Match>
    )

    /** Матч, на который можно поставить этим рынком. */
    data class Match(
        val gameId: Long,
        val league: String,
        val playDate: String,
        val home: String,
        val away: String,
        val status: String
    )

    /**
     * Алерты по методу чемпионата.
     *
     * Серия ведётся по всей хронологии метода и не режется сезоном, поэтому строки разных
     * сезонов одного рынка несут одинаковые current/max: дубли убираются по ключу рынка.
     */
    suspend fun forMethod(db: AppDatabase, league: String, method: String): List<Alert> {
        val run = db.calcRunDao().latestDone(league, method) ?: return emptyList()
        val stats = db.marketStatDao().byRunIds(listOf(run.id))

        val byMarket = LinkedHashMap<String, MarketStatEntity>()
        for (s in stats) {
            byMarket.putIfAbsent(marketKey(s), s)
        }

        val today = LocalDate.now()
        val from = today.minusDays(1).toString()
        val to = today.plusDays(HORIZON_DAYS.toLong()).toString()
        val upcoming = db.gameDao().upcoming(league, from, to)

        return byMarket.values
            .filter { it.maxStreak >= MIN_HISTORY }
            .filter { it.currentStreak >= it.maxStreak - NEAR_MAX_GAP }
            .map { stat ->
                Alert(
                    method = stat.method,
                    bet = MarketLabels.label(stat),
                    currentStreak = stat.currentStreak,
                    maxStreak = stat.maxStreak,
                    status = if (stat.currentStreak == stat.maxStreak) Status.MAX else Status.NEAR_MAX,
                    matches = upcoming
                        .filter { matches(it, stat.teamRef) }
                        .take(MAX_PICKS_PER_GAME)
                        .map { it.toMatch() }
                )
            }
            .sortedByDescending { it.currentStreak }
    }

    /**
     * Подходит ли матч под рынок.
     *
     * У тотала команды в `teamRef` хранится сторона ([MarketLabels.HOME]/
     * [MarketLabels.AWAY]), а не имя клуба, поэтому «командный» рынок разрешён каждому
     * матчу — какая из команд будет хозяином, для алерта не важно. Рынки матча
     * (`teamRef == null`) тоже подходят всегда. Ветка по имени клуба оставлена на случай
     * импорта, где `teamRef` может содержать именно название.
     */
    private fun matches(game: GameEntity, teamRef: String?): Boolean {
        if (teamRef == null) return true
        if (MarketLabels.HOME == teamRef || MarketLabels.AWAY == teamRef) return true
        return game.homeName.equals(teamRef, ignoreCase = true)
            || game.awayName.equals(teamRef, ignoreCase = true)
    }

    private fun GameEntity.toMatch() = Match(id, leagueCode, playDate, homeName, awayName, status)

    /** Ключ рынка: тот же состав, что и в бэкенде, — рынок + сторона + линия + команда. */
    private fun marketKey(s: MarketStatEntity): String =
        "${s.market}|${s.side}|${s.line}|${s.teamRef ?: ""}"

    /**
     * Готовый текст уведомления: «Матч … . Ставка … . Просадка 3 из 3 макс».
     *
     * Формулировка намеренно сдержанная: алерт сообщает, что метод в худшем за историю
     * провале, а не что ставка плохая.
     */
    fun notificationText(alert: Alert): String = buildString {
        append("Просадка ${alert.currentStreak} из ${alert.maxStreak} макс")
        if (alert.status == Status.NEAR_MAX) {
            append(" (ещё одна — новый рекорд)")
        }
        append(". Ставка: ").append(alert.bet)
        val first = alert.matches.firstOrNull()
        if (first != null) {
            append(". Матч: ").append(first.home).append(" — ").append(first.away)
            append(" (").append(first.playDate).append(')')
        }
    }
}