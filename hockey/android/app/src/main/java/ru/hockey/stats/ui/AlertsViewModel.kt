package ru.hockey.stats.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.hockey.stats.alert.DrawdownAlerts
import ru.hockey.stats.data.db.AppDatabase
import ru.hockey.stats.data.db.MarketStatEntity
import ru.hockey.stats.data.importdump.DumpImporter
import ru.hockey.stats.feed.BetCityFeed
import ru.hockey.stats.feed.MarathonFeed
import ru.hockey.stats.notify.AlertPrefs

/**
 * Состояние экрана алертов.
 *
 * [loading] и [importing] раздельны: первая загрузка дампа из assets занимает секунды
 * и не должна выглядеть так же, как пересчёт списка алертов.
 */
data class AlertsUiState(
    val leagues: List<String> = emptyList(),
    val methods: List<String> = emptyList(),
    val league: String = "",
    val method: String = "",
    val alerts: List<DrawdownAlerts.Alert> = emptyList(),
    /** Рынки метода выбранного чемпионата: та же таблица, что и на вкладке «Статистика». */
    val stats: List<MarketStatEntity> = emptyList(),
    /** Матчи чемпионата для вкладки «Матчи». */
    val games: List<GameRow> = emptyList(),
    /** Фильтр статуса матчей: ALL / FINAL / UPCOMING. */
    val gameFilter: String = "ALL",
    /** Поисковый запрос по названию команды (вкладка «Матчи»). */
    val gameQuery: String = "",
    /** false — вкладка «Алерты», true — «Статистика» или «Матчи». */
    val showStats: Boolean = false,
    val showGames: Boolean = false,
    val loading: Boolean = false,
    val importing: Boolean = false,
    val imported: Int? = null,
    val refreshing: Boolean = false,
    /** Итог последней подкачки котировок: сколько линий пришло из источников. */
    val oddsUpdated: String? = null,
    val error: String? = null
)

/**
 * Строка вкладки «Матчи»: матч + его периоды в человекочитаемом виде.
 *
 * Периоды хранятся отдельной таблицей ([ru.hockey.stats.data.db.GamePeriodEntity]),
 * но для списка нужны только «1:0  1:1  1:1» — поэтому сразу форматируем в строки.
 */
data class GameRow(
    val id: Long,
    val playDate: String,
    val homeName: String,
    val awayName: String,
    val homeScore: Int?,
    val awayScore: Int?,
    val status: String,
    val periodType: String?,
    val periods: List<String>
)

class AlertsViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.get(app)
    private val prefs = AlertPrefs(app)

    private val _state = MutableStateFlow(AlertsUiState())
    val state: StateFlow<AlertsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true)
            try {
                val games = db.gameDao().count()
                if (games == 0) {
                    importDump()
                } else {
                    loadSelectors()
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message, loading = false)
            }
        }
    }

    /**
     * Загружает список чемпионатов и методов из базы. Методы берутся из завершённых
     * прогонов: метод без прогона не о чем сообщать.
     */
    private suspend fun loadSelectors() {
        val leagues = db.leagueDao().all().map { it.code }
        _state.value = _state.value.copy(leagues = leagues)

        // Чемпионат по умолчанию: сохранённый, иначе первый с данными.
        val savedLeague = prefs.league
        val league = when {
            savedLeague != null && leagues.contains(savedLeague) -> savedLeague
            else -> leagues.firstOrNull() ?: ""
        }

        val methods = if (league.isEmpty()) emptyList() else db.marketStatDao().methods(league)
        val savedMethod = prefs.method
        val method = when {
            savedMethod != null && methods.contains(savedMethod) -> savedMethod
            else -> methods.firstOrNull() ?: ""
        }

        _state.value = _state.value.copy(league = league, methods = methods, method = method)
        if (league.isNotEmpty() && method.isNotEmpty()) {
            prefs.league = league
            prefs.method = method
            reloadAlerts()
        }
        loadGames()
        _state.value = _state.value.copy(loading = false)
    }

    fun onLeagueChange(code: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(league = code, method = "")
            val methods = db.marketStatDao().methods(code)
            _state.value = _state.value.copy(methods = methods, method = methods.firstOrNull() ?: "")
            prefs.league = code
            if (methods.isNotEmpty()) {
                prefs.method = methods.first()
                reloadAlerts()
            }
            loadGames()
        }
    }

    fun onMethodChange(method: String) {
        _state.value = _state.value.copy(method = method)
        prefs.method = method
        viewModelScope.launch { reloadAlerts() }
    }

    private suspend fun reloadAlerts() {
        val s = _state.value
        if (s.league.isEmpty() || s.method.isEmpty()) return
        _state.value = s.copy(loading = true)
        try {
            val alerts = DrawdownAlerts.forMethod(db, s.league, s.method)
            _state.value = _state.value.copy(alerts = alerts, loading = false)
            loadStats()
        } catch (e: Exception) {
            _state.value = _state.value.copy(error = e.message, loading = false)
        }
    }

    /**
     * Рынки метода последнего прогона — те же строки, что показывает вкладка
     * «Статистика» на компьютере. Дубли по ключу рынка убираются: серия ведётся по
     * всей хронологии метода, поэтому строки разных сезонов одного рынка несут
     * одинаковые current/max.
     */
    private suspend fun loadStats() {
        val s = _state.value
        if (s.league.isEmpty() || s.method.isEmpty()) {
            _state.value = _state.value.copy(stats = emptyList())
            return
        }
        val run = db.calcRunDao().latestDone(s.league, s.method)
        if (run == null) {
            _state.value = _state.value.copy(stats = emptyList())
            return
        }
        val stats = db.marketStatDao().byRunIds(listOf(run.id))
        val byMarket = LinkedHashMap<String, MarketStatEntity>()
        for (st in stats) {
            byMarket.putIfAbsent("${st.market}|${st.side}|${st.line}|${st.teamRef ?: ""}", st)
        }
        _state.value = _state.value.copy(stats = byMarket.values.toList())
    }

    /** Переключение вкладки: "alerts" / "stats" / "games". */
    fun setTab(tab: String) {
        _state.value = _state.value.copy(
            showStats = tab == "stats",
            showGames = tab == "games"
        )
    }

    /**
     * Загружает матчи чемпионата и их периоды. Периоды грузятся пачкой и группируются
     * по gameId: 6-7 тысяч строк для всего дампа — это не теоретическая экономия,
     * а реальный способ не делать 2500 отдельных запросов.
     */
    private suspend fun loadGames() {
        val league = _state.value.league
        if (league.isEmpty()) {
            _state.value = _state.value.copy(games = emptyList())
            return
        }
        val games = db.gameDao().byLeague(league)
        val periods = db.gamePeriodDao().all().groupBy { it.gameId }
        val rows = games.map { g ->
            GameRow(
                id = g.id,
                playDate = g.playDate,
                homeName = g.homeName,
                awayName = g.awayName,
                homeScore = g.homeScore,
                awayScore = g.awayScore,
                status = g.status,
                periodType = g.periodType,
                periods = periods[g.id]?.map { "${it.homeGoals}:${it.awayGoals}" } ?: emptyList()
            )
        }
        _state.value = _state.value.copy(games = rows)
    }

    /** Смена фильтра статуса матчей: ALL / FINAL / UPCOMING. */
    fun onGameFilterChange(filter: String) {
        _state.value = _state.value.copy(gameFilter = filter)
    }

    /** Поисковый запрос по названию команды (вкладка «Матчи»). */
    fun onGameQueryChange(query: String) {
        _state.value = _state.value.copy(gameQuery = query)
    }

    /** Повторный импорт: нужен после обновления дампа на сервере. */
    fun importDump() {
        viewModelScope.launch {
            _state.value = _state.value.copy(importing = true, error = null)
            try {
                val result = DumpImporter.importFromAssets(getApplication())
                _state.value = _state.value.copy(imported = result.total, importing = false)
                loadSelectors()
            } catch (e: Exception) {
                _state.value = _state.value.copy(importing = false, error = e.message)
            }
        }
    }

    /**
     * Подкачивает коэффициенты из внешних линий и пересчитывает алерты.
     *
     * Источники опрашиваются последовательно и каждый по своему try: недоступный
     * Marathon не должен лишать пользователя котировок BetCity. Ошибки собираются
     * в одну строку — на телефоне это видно в кнопке обновления, а не в логе.
     */
    fun refreshOdds() {
        viewModelScope.launch {
            _state.value = _state.value.copy(refreshing = true, error = null, oddsUpdated = null)
            val app = getApplication<Application>()
            var lines = 0
            val problems = mutableListOf<String>()

            try {
                val r = BetCityFeed.refresh(app)
                lines += r.lines
                if (r.error != null) problems += "BetCity: ${r.error}"
            } catch (e: Exception) {
                problems += "BetCity: ${e.message}"
            }

            try {
                val r = MarathonFeed.refresh(app)
                lines += r.lines
                if (r.error != null) problems += "Marathon: ${r.error}"
            } catch (e: Exception) {
                problems += "Marathon: ${e.message}"
            }

            val summary = when {
                lines > 0 -> "Котировок обновлено: $lines"
                problems.isEmpty() -> "Новых котировок нет"
                else -> problems.joinToString("; ")
            }
            _state.value = _state.value.copy(refreshing = false, oddsUpdated = summary)
            reloadAlerts()
        }
    }
}