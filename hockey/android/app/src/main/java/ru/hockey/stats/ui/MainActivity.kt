package ru.hockey.stats.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.hockey.stats.R
import ru.hockey.stats.alert.DrawdownAlerts
import ru.hockey.stats.calc.MarketLabels
import ru.hockey.stats.calc.MethodCatalog
import ru.hockey.stats.calc.MethodGroup
import ru.hockey.stats.data.db.MarketStatEntity

/**
 * Экран приложения: навигация с 7 вкладками как в десктопной версии.
 *
 * Вкладки: Дашборд, Статистика, Стратегии, Подбор, Прогнозы, Матчи, Методы.
 * Алерты по просадке остаются как отдельные уведомления через WorkManager.
 */
class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            MaterialTheme {
                val vm: AlertsViewModel = viewModel(factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T =
                        AlertsViewModel(application) as T
                })
                val state by vm.state.collectAsState()
                MainScreen(state, vm)
            }
        }
    }
}

/** Верхний уровень навигации: 7 вкладок как в браузере. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(state: AlertsUiState, vm: AlertsViewModel) {
    var selectedTab by remember { mutableStateOf(0) }
    val tabs = listOf(
        "Дашборд" to Icons.Default.Home,
        "Статистика" to Icons.Default.Info,
        "Стратегии" to Icons.Default.Star,
        "Подбор" to Icons.Default.Search,
        "Прогнозы" to Icons.Default.Star,
        "Матчи" to Icons.Default.List,
        "Методы" to Icons.Default.Info
    )

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, (label, icon) ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(icon, label) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> DashboardTab(state, vm, Modifier.padding(padding))
            1 -> StatsTab(state, vm, Modifier.padding(padding))
            2 -> StrategiesTab(state, vm, Modifier.padding(padding))
            3 -> PicksTab(state, vm, Modifier.padding(padding))
            4 -> PredictionsTab(state, vm, Modifier.padding(padding))
            5 -> GamesTab(state, vm, Modifier.padding(padding))
            6 -> MethodsTab(Modifier.padding(padding))
        }
    }
}

// ==================== ВКЛАДКИ ====================

/** Вкладка «Дашборд»: сводка и графики. */
@Composable
private fun DashboardTab(state: AlertsUiState, vm: AlertsViewModel, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Дашборд", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Матчей в базе: ${state.games.size}", style = MaterialTheme.typography.bodyLarge)
                    Text("Рынков статистики: ${state.stats.size}", style = MaterialTheme.typography.bodyLarge)
                    Text("Алертов: ${state.alerts.size}", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item {
            Text("Здесь будут графики: ROI по методам, распределение тоталов, скользящий средний тотал",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Вкладка «Статистика»: таблица рынков метода с фильтрами. */
@Composable
private fun StatsTab(state: AlertsUiState, vm: AlertsViewModel, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Статистика рынков", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { vm.setTab("stats") }, modifier = Modifier.weight(1f)) {
                    Text("Все рынки", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(onClick = { }, modifier = Modifier.weight(1f)) {
                    Text("Фильтры", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        if (state.stats.isEmpty()) {
            item { Text("Нет статистики по выбранному методу") }
        } else {
            items(state.stats, key = { "${it.market}|${it.side}|${it.line}|${it.teamRef}" }) { stat ->
                StatCard(stat)
            }
        }
    }
}

/** Вкладка «Стратегии»: таблицы стратегий на сериях. */
@Composable
private fun StrategiesTab(state: AlertsUiState, vm: AlertsViewModel, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Стратегии", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Text("Здесь будут: Март, Заслон, Качели, Трендовая — ROI, ставки, сигналы на ближайшие матчи",
                style = MaterialTheme.typography.bodySmall)
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Стратегии считаются на сериях результатов:", style = MaterialTheme.typography.bodyMedium)
                    Text("• Март: 3 победы подряд — на команду", style = MaterialTheme.typography.bodySmall)
                    Text("• Заслон: 3 поражения — ждём непроигрыша", style = MaterialTheme.typography.bodySmall)
                    Text("• Качели: 3 победы — играем против", style = MaterialTheme.typography.bodySmall)
                    Text("• Трендовая: 4 результата из 5", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Вкладка «Подбор ставок»: фильтры и таблица подбора. */
@Composable
private fun PicksTab(state: AlertsUiState, vm: AlertsViewModel, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Подбор ставок", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Text("Здесь будут: фильтр по коэффициентам, ROI, проходимости, типам ставок. " +
                "Одна ставка = одна строка с несколькими совпадениями методов.",
                style = MaterialTheme.typography.bodySmall)
        }
        item {
            OutlinedTextField(
                value = "",
                onValueChange = { },
                label = { Text("Коэф от") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedTextField(
                value = "",
                onValueChange = { },
                label = { Text("ROI от, %") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Button(onClick = { }, modifier = Modifier.fillMaxWidth()) {
                Text("Подобрать")
            }
        }
    }
}

/** Вкладка «Прогнозы»: прогнозы на ближайшие матчи по датам. */
@Composable
private fun PredictionsTab(state: AlertsUiState, vm: AlertsViewModel, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Прогнозы", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Text("Здесь будут: прогнозы на ближайшие 14 дней, сгруппированные по датам. " +
                "Ставка из предсказанного методам счёта, проходимость на выборке того же сезона.",
                style = MaterialTheme.typography.bodySmall)
        }
        item {
            Button(onClick = { }, modifier = Modifier.fillMaxWidth()) {
                Text("Пересчитать и собрать прогнозы")
            }
        }
    }
}

/** Вкладка «Матчи»: список матчей с фильтрами и поиском. */
@Composable
private fun GamesTab(state: AlertsUiState, vm: AlertsViewModel, modifier: Modifier = Modifier) {
    val filteredGames = remember(state.games, state.gameFilter, state.gameQuery) {
        val needle = state.gameQuery.trim().lowercase()
        state.games.filter { g ->
            when (state.gameFilter) {
                "FINAL" -> g.status == "FINAL"
                "UPCOMING" -> g.status != "FINAL"
                else -> true
            } && (needle.isEmpty() ||
                g.homeName.lowercase().contains(needle) ||
                g.awayName.lowercase().contains(needle))
        }
    }

    LazyColumn(modifier = modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Матчи", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterButton(
                    label = "Все",
                    selected = state.gameFilter == "ALL",
                    onClick = { vm.onGameFilterChange("ALL") },
                    modifier = Modifier.weight(1f)
                )
                FilterButton(
                    label = "Сыгранные",
                    selected = state.gameFilter == "FINAL",
                    onClick = { vm.onGameFilterChange("FINAL") },
                    modifier = Modifier.weight(1f)
                )
                FilterButton(
                    label = "Будущие",
                    selected = state.gameFilter == "UPCOMING",
                    onClick = { vm.onGameFilterChange("UPCOMING") },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        item {
            OutlinedTextField(
                value = state.gameQuery,
                onValueChange = vm::onGameQueryChange,
                label = { Text("Поиск по команде") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (filteredGames.isEmpty()) {
            item { Text("Матчей не найдено") }
        } else {
            items(filteredGames, key = { it.id }) { game ->
                GameCard(game)
            }
        }
    }
}

// ==================== КОМПОНЕНТЫ ====================

/** Кнопка фильтра статуса матчей: выбранная залита, остальные — контурные. */
@Composable
private fun FilterButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (selected) {
        Button(onClick = onClick, modifier = modifier) {
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier) {
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * Карточка одного рынка метода: та же строка, что и в таблице «Рынки метода» на
 * компьютере — проходимость, ROI, счёт и серии непопаданий.
 *
 * ROI показывается только у рынков с реальной линией букмекера ([MarketStatEntity.priced]):
 * у чемпионатов без линии он равен нулю и не о чём говорит.
 */
@Composable
private fun StatCard(stat: MarketStatEntity) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                MarketLabels.label(stat),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "Выход: %.1f%%   ROI: %s".format(stat.hitRate(), roiText(stat)),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                "Прошло ${stat.wins} · Не прошло ${stat.losses} · Выборка ${stat.samples()}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "Просадка ${stat.currentStreak} · Макс ${stat.maxStreak} · Ср. %.2f".format(stat.avgStreak),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** ROI в процентах со знаком; «—» если ни одной ставки с реальной линией нет. */
private fun roiText(stat: MarketStatEntity): String =
    if (stat.priced > 0) "%+.1f%%".format(stat.roi * 100) else "—"

/**
 * Карточка матча: дата, счёт, периоды, статус.
 *
 * Формат счёта и периодов совпадает с вкладкой «Матчи» на компьютере: «3 : 2» и
 * «1:0  1:1  1:1». Для запланированных матчей счёт скрыт.
 */
@Composable
private fun GameCard(game: GameRow) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(game.playDate, style = MaterialTheme.typography.bodySmall)
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    game.homeName,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                if (game.status == "FINAL") {
                    Text(
                        "${game.homeScore ?: 0} : ${game.awayScore ?: 0}",
                        style = MaterialTheme.typography.titleMedium
                    )
                } else {
                    Text("—", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    game.awayName,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End
                )
            }
            if (game.periods.isNotEmpty()) {
                Text(
                    game.periods.joinToString("  "),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                if (game.status == "FINAL") (game.periodType ?: "REG") else "анонс",
                style = MaterialTheme.typography.labelSmall,
                color = if (game.status == "FINAL") {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

// ==================== СПРАВОЧНИК МЕТОДОВ ====================

/**
 * Вкладка «Методы»: что считает каждый источник прогноза счёта.
 *
 * Список статический — берётся из [MethodCatalog], а не из базы: описания одинаковы
 * для всех чемпионатов и не зависят от импорта дампа.
 */
@Composable
private fun MethodsTab(modifier: Modifier = Modifier) {
    var group by remember { mutableStateOf<MethodGroup?>(null) }
    var query by remember { mutableStateOf("") }

    val items = MethodCatalog.all().filter { info ->
        (group == null || info.group == group) &&
            (query.isBlank() || info.name.contains(query, true)
                || info.title.contains(query, true)
                || info.description.contains(query, true)
                || info.markets.contains(query, true))
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Методы", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Как читать этот список", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Каждый метод предсказывает счёт матча (например, 2:3), а ставки "
                            + "выводятся из этого счёта: суммарное количество шайб — на общий "
                            + "тотал, счёт каждой команды — на её индивидуальный тотал, разница — "
                            + "на фору.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Страховка («_1», «_2») — это прибавление одной и двух шайб к суммарному "
                            + "счёту метода: «Метод1» насчитал 2:3 (пять шайб), значит «Метод1_1» — "
                            + "шесть, «Метод1_2» — семь. Поэтому она работает только на общем "
                            + "тотале матча: индивидуальный тотал, фора и исход задаются самим "
                            + "счётом, а не его суммой.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "ROI считается по коэффициентам из архива ставок. Просадка и серия "
                            + "ведутся по всем матчам метода независимо от наличия коэффициента.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterButton(
                    label = "Все",
                    selected = group == null,
                    onClick = { group = null },
                    modifier = Modifier.weight(1f)
                )
                MethodGroup.values().forEach { g ->
                    FilterButton(
                        label = g.title.split(" ").first(),
                        selected = group == g,
                        onClick = { group = g },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Поиск") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Text("Найдено: ${items.size}", style = MaterialTheme.typography.bodySmall)
        }

        items(items, key = { it.name }) { info ->
            MethodCard(info)
        }
    }
}

/** Карточка одного метода: имя, группа, описание и рынки. */
@Composable
private fun MethodCard(info: ru.hockey.stats.calc.MethodInfo) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(info.name, style = MaterialTheme.typography.titleMedium)
            Text(info.title, style = MaterialTheme.typography.bodyMedium)
            AssistChip(
                onClick = { },
                label = { Text(info.group.title, style = MaterialTheme.typography.labelSmall) }
            )
            Text(info.description, style = MaterialTheme.typography.bodySmall)
            Text(
                "Рынки: ${info.markets}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}