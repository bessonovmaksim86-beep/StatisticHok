package ru.hockey.stats.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.hockey.stats.R
import ru.hockey.stats.alert.DrawdownAlerts
import ru.hockey.stats.calc.MarketLabels
import ru.hockey.stats.data.db.MarketStatEntity

/**
 * Экран алертов: выбор чемпионата и метода, список рынков, дошедших до порога
 * просадки, и кнопка повторной загрузки дампа.
 */
class MainActivity : ComponentActivity() {

    // Уведомления на Android 13+ требуют явного разрешения: без него Worker отработает,
    // но показать ничего не сможет.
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
                AlertsScreen(state, vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsScreen(state: AlertsUiState, vm: AlertsViewModel) {
    val appName = stringResource(R.string.app_name)

    // Фильтрация матчей вынесена на уровень композабла: `remember` и `items` должны
    // быть на уровне LazyColumn, а не внутри `item`.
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

    Scaffold(
        topBar = { TopAppBar(title = { Text(appName) }) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Selector(
                        label = "Чемпионат",
                        value = state.league,
                        options = state.leagues,
                        onPick = vm::onLeagueChange,
                        modifier = Modifier.weight(1f)
                    )
                    Selector(
                        label = "Метод",
                        value = state.method,
                        options = state.methods,
                        onPick = vm::onMethodChange,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (state.error != null) {
                item { Text(state.error!!, color = MaterialTheme.colorScheme.error) }
            }

            if (state.imported != null) {
                item {
                    Text(
                        "Импортировано строк: ${state.imported}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Итог подкачки котировок: успех и отказ источника выглядят по-разному,
            // иначе «обновлено» при пустом ответе вводило бы в заблуждение.
            if (state.oddsUpdated != null) {
                item {
                    Text(
                        state.oddsUpdated!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.oddsUpdated!!.startsWith("Котировок")) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )
                }
            }

            if (state.leagues.isEmpty() && !state.loading) {
                item {
                    Button(onClick = vm::importDump, enabled = !state.importing) {
                        Text(if (state.importing) "Загрузка…" else "Загрузить данные")
                    }
                }
            }

            // Вкладки: «Алерты» — рынки на исходе просадки, «Статистика» — все рынки
            // метода, «Матчи» — список матчей чемпионата. Активная залита, остальные — контурные.
            if (state.leagues.isNotEmpty()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = { vm.setTab("alerts") },
                            modifier = Modifier.weight(1f),
                            enabled = state.showStats || state.showGames
                        ) {
                            Text("Алерты", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = { vm.setTab("stats") },
                            modifier = Modifier.weight(1f),
                            enabled = !state.showStats && !state.showGames
                        ) {
                            Text("Статистика", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = { vm.setTab("games") },
                            modifier = Modifier.weight(1f),
                            enabled = !state.showGames
                        ) {
                            Text("Матчи", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            if (!state.showStats && !state.showGames) {
                // Вкладка «Алерты»
                if (!state.loading && state.leagues.isNotEmpty() && state.alerts.isEmpty()) {
                    item { Text("Нет рынков, у которых просадка достигла максимума") }
                }

                items(state.alerts, key = { "${it.method}|${it.bet}|${it.currentStreak}" }) { alert ->
                    AlertCard(alert)
                }
            } else if (state.showStats) {
                // Вкладка «Статистика»
                if (!state.loading && state.leagues.isNotEmpty() && state.stats.isEmpty()) {
                    item { Text("Нет статистики по выбранному методу") }
                }

                items(state.stats, key = { "${it.market}|${it.side}|${it.line}|${it.teamRef}" }) { stat ->
                    StatCard(stat)
                }
            } else {
                // Вкладка «Матчи»: фильтры + поиск + список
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

            item {
                OutlinedButton(onClick = vm::refreshOdds, enabled = !state.refreshing) {
                    Text(if (state.refreshing) "Обновление…" else "Обновить котировки")
                }
            }

            item {
                OutlinedButton(onClick = vm::importDump, enabled = !state.importing) {
                    Text(if (state.importing) "Загрузка…" else "Обновить данные")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Selector(
    label: String,
    value: String,
    options: List<String>,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        ) {
            Text(value.ifEmpty { label })
        }
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onPick(option)
                        expanded = false
                    },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) }
                )
            }
        }
    }
}

/** Карточка одного алерта: ставка, серия и ближайшие матчи. */
@Composable
private fun AlertCard(alert: DrawdownAlerts.Alert) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Просадка ${alert.currentStreak} из ${alert.maxStreak} макс" +
                    if (alert.status == DrawdownAlerts.Status.NEAR_MAX) " (ещё одна — новый рекорд)" else "",
                style = MaterialTheme.typography.titleMedium,
                color = if (alert.status == DrawdownAlerts.Status.MAX) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
            Text("Ставка: ${alert.bet}", style = MaterialTheme.typography.bodyLarge)
            Text("Метод: ${alert.method}", style = MaterialTheme.typography.bodySmall)

            if (alert.matches.isEmpty()) {
                Text("Ближайших матчей нет", style = MaterialTheme.typography.bodySmall)
            } else {
                alert.matches.forEach { m ->
                    Text(
                        "Матч: ${m.home} — ${m.away} (${m.playDate})",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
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
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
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