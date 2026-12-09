package app.stopalarm.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import stopalarm.core.Kernel
import stopalarm.core.Module
import stopalarm.core.ModuleStatus
import stopalarm.core.PlannedTrip
import stopalarm.core.Points
import stopalarm.core.Suggestion
import stopalarm.core.SuggestionSource
import stopalarm.core.Trip
import stopalarm.core.TripProfile
import stopalarm.core.WeeklySlot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.minutes

private enum class Tab(val label: String, val icon: String) {
    TRIP("Поездка", "🚌"),
    ROUTES("Маршруты", "🗺"),
    MODULES("Модули", "🧩"),
}

/** What the screens show, reread from the kernel whenever [revision] changes. */
private data class UiSnapshot(
    val profiles: List<TripProfile>,
    val activeTrip: Trip?,
    val canStartInApp: Boolean,
    val canEditProfiles: Boolean,
    val timeWarped: Boolean,
    val modules: List<ModuleRow>,
    val upcoming: Pair<PlannedTrip, TripProfile>?,
    val schedules: Map<String, List<WeeklySlot>>?,
    val suggestions: List<Pair<SuggestionSource, Suggestion>>,
)

private data class ModuleRow(val module: Module, val selected: Boolean, val status: ModuleStatus, val note: String?)

private fun snapshotOf(kernel: Kernel): UiSnapshot {
    val extensions = kernel.extensions
    val profiles = extensions.all(Points.TRIP_PROFILES).flatMap { it.profiles() }
    val scheduleEditor = extensions.first(Points.SCHEDULE_EDITOR)
    return UiSnapshot(
        profiles = profiles,
        activeTrip = extensions.first(Points.TRIP_CONTROL)?.activeTrip,
        canStartInApp = extensions.first(Points.IN_APP_START) != null,
        canEditProfiles = extensions.first(Points.PROFILE_EDITOR) != null,
        timeWarped = extensions.all(Points.SCHEDULE_TRANSFORMERS).isNotEmpty(),
        modules = kernel.modules.map { module ->
            val status = kernel.status(module.id)
            ModuleRow(module, kernel.isSelected(module.id), status, noteFor(kernel, module, status))
        },
        upcoming = upcomingPlanned(kernel, profiles),
        schedules = scheduleEditor?.let { editor -> profiles.associate { it.id to editor.slots(it.id) } },
        suggestions = extensions.all(Points.SUGGESTIONS).flatMap { source ->
            runCatching { source.suggestions() }.getOrDefault(emptyList()).map { source to it }
        },
    )
}

private fun noteFor(kernel: Kernel, module: Module, status: ModuleStatus): String? = when {
    module.alwaysOn -> "Включён всегда"
    status is ModuleStatus.Failed -> "Ошибка: ${status.message}"
    status is ModuleStatus.Blocked -> {
        val providers = status.missing.flatMap { kernel.providersOf(it) }.joinToString(" или ") { "«${it.title}»" }
        "Не работает: включите $providers"
    }
    else -> null
}

@Composable
fun StopAlarmScreen(kernel: Kernel, revision: Int, themeMode: ThemeMode, onThemeModeChange: (ThemeMode) -> Unit) {
    val snapshot = remember(revision) { snapshotOf(kernel) }
    var tab by rememberSaveable { mutableStateOf(Tab.TRIP) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = { Text(item.icon, fontSize = 20.sp) },
                        label = { Text(item.label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (tab) {
                Tab.TRIP -> TripTab(kernel, snapshot)
                Tab.ROUTES -> RoutesTab(kernel, snapshot)
                Tab.MODULES -> ModulesTab(kernel, snapshot, themeMode, onThemeModeChange)
            }
        }
    }
}

@Composable
private fun TripTab(kernel: Kernel, snapshot: UiSnapshot) {
    val context = LocalContext.current
    if (snapshot.timeWarped) {
        Text(
            "Тестовый режим: время ускорено (модуль «Ускорение времени»).",
            color = MaterialTheme.colorScheme.error,
        )
    }
    val trip = snapshot.activeTrip
    val control = kernel.extensions.first(Points.TRIP_CONTROL)
    if (trip?.ringing != true) Hints(kernel, snapshot)
    when {
        trip != null && trip.ringing -> {
            Text(trip.profile.name, style = MaterialTheme.typography.headlineMedium)
            Text("Пора выходить!", style = MaterialTheme.typography.displaySmall)
            Button(
                onClick = { control?.stopAlarm() },
                modifier = Modifier.fillMaxWidth().height(120.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Text("СТОП", fontSize = 36.sp)
            }
        }
        trip != null -> {
            Text(trip.profile.name, style = MaterialTheme.typography.headlineMedium)
            Countdown(kernel, trip)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Сдвинуть будильник", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { control?.moveAlarm(trip.alarmAtMillis - MINUTE_MILLIS) }) { Text("−1 мин") }
                OutlinedButton(
                    onClick = { control?.moveAlarm(trip.alarmAtMillis + MINUTE_MILLIS) },
                    modifier = Modifier.padding(start = 8.dp),
                ) { Text("+1 мин") }
            }
            OutlinedButton(onClick = { control?.cancel() }, modifier = Modifier.fillMaxWidth()) {
                Text("Отменить поездку")
            }
        }
        snapshot.profiles.isEmpty() -> Text("Добавьте маршрут во вкладке «Маршруты».")
        !snapshot.canStartInApp -> Text("Простой запуск выключен. Включите модуль «Простой запуск» во вкладке «Модули».")
        else -> {
            snapshot.upcoming?.let { (planned, profile) -> UpcomingTripCard(kernel, planned, profile) }
            Text("Сели в автобус? Нажмите «Старт».", style = MaterialTheme.typography.titleMedium)
            snapshot.profiles.forEach { profile ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleLarge)
                            Text(profileDetails(profile), style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = {
                                runCatching { kernel.extensions.first(Points.IN_APP_START)?.start(profile.id) }
                                    .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                            },
                        ) { Text("Старт") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Countdown(kernel: Kernel, trip: Trip) {
    var now by remember { mutableLongStateOf(kernel.clock.nowMillis()) }
    LaunchedEffect(trip.id) {
        while (true) {
            now = kernel.clock.nowMillis()
            delay(1_000)
        }
    }
    val remainingSeconds = ((trip.alarmAtMillis - now) / 1_000).coerceAtLeast(0)
    Text(
        "Будильник через %d:%02d".format(remainingSeconds / 60, remainingSeconds % 60),
        style = MaterialTheme.typography.displaySmall,
    )
    Text("в " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(trip.alarmAtMillis)))
}

@Composable
private fun RoutesTab(kernel: Kernel, snapshot: UiSnapshot) {
    val editor = kernel.extensions.first(Points.PROFILE_EDITOR)
    if (!snapshot.canEditProfiles || editor == null) {
        Text("Модуль «Мои маршруты» выключен. Включите его во вкладке «Модули».")
        return
    }
    snapshot.profiles.forEach { profile ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(profile.name, style = MaterialTheme.typography.titleMedium)
                Text(profileDetails(profile), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(
                onClick = {
                    // The route's departures go with it, otherwise reminders would wake up for a route that is gone.
                    kernel.extensions.first(Points.SCHEDULE_EDITOR)?.save(profile.id, emptyList())
                    editor.remove(profile.id)
                },
            ) { Text("Удалить") }
        }
        val scheduleEditor = kernel.extensions.first(Points.SCHEDULE_EDITOR)
        val slots = snapshot.schedules?.get(profile.id)
        if (scheduleEditor != null && slots != null) RouteSchedule(scheduleEditor, profile.id, slots)
    }
    if (snapshot.profiles.isNotEmpty()) HorizontalDivider()

    var name by rememberSaveable { mutableStateOf("") }
    var travelMinutes by rememberSaveable { mutableStateOf("") }
    var leadMinutes by rememberSaveable { mutableStateOf("3") }
    var departureTime by rememberSaveable { mutableStateOf("") }
    var departureDays by rememberSaveable { mutableStateOf((0..4).toList()) }
    val scheduleEditor = kernel.extensions.first(Points.SCHEDULE_EDITOR)
    val travel = travelMinutes.toIntOrNull()
    val lead = leadMinutes.toIntOrNull()
    val departureMinute = parseTime(departureTime)
    val departureValid = departureTime.isBlank() || (departureMinute != null && departureDays.isNotEmpty())
    val valid = name.isNotBlank() && travel != null && travel > 0 && lead != null && lead >= 0 && departureValid

    Text("Новый маршрут", style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Куда (например, Trąbki Wielkie)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = travelMinutes,
        onValueChange = { travelMinutes = it.filter(Char::isDigit) },
        label = { Text("Время в пути, минут") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = leadMinutes,
        onValueChange = { leadMinutes = it.filter(Char::isDigit) },
        label = { Text("Будить за, минут до остановки") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (scheduleEditor != null) {
        Text("Когда обычно едете (необязательно)", style = MaterialTheme.typography.bodyMedium)
        WeekdayPicker(departureDays) { departureDays = it }
        OutlinedTextField(
            value = departureTime,
            onValueChange = { departureTime = it.filter { char -> char.isDigit() || char == ':' }.take(5) },
            label = { Text("Время отправления, ЧЧ:ММ") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Button(
        enabled = valid,
        onClick = {
            val profileId = "route-${kernel.clock.nowMillis()}"
            editor.save(
                TripProfile(
                    id = profileId,
                    name = name.trim(),
                    travelTime = (travel ?: 0).minutes,
                    warningLead = (lead ?: 0).minutes,
                ),
            )
            if (scheduleEditor != null && departureMinute != null) {
                scheduleEditor.save(profileId, listOf(WeeklySlot(departureDays.toSet(), departureMinute)))
            }
            name = ""
            travelMinutes = ""
            departureTime = ""
        },
    ) { Text("Сохранить") }
}

@Composable
private fun ModulesTab(kernel: Kernel, snapshot: UiSnapshot, themeMode: ThemeMode, onThemeModeChange: (ThemeMode) -> Unit) {
    ThemeChooser(themeMode, onThemeModeChange)
    HorizontalDivider()
    Text("Каждая функция — отдельный модуль. Включайте только нужные.", style = MaterialTheme.typography.bodyMedium)
    snapshot.modules.forEach { row ->
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(row.module.title, style = MaterialTheme.typography.titleMedium)
                    Text(row.module.description, style = MaterialTheme.typography.bodySmall)
                    row.note?.let {
                        Spacer(Modifier.height(4.dp))
                        val isProblem = row.status is ModuleStatus.Blocked || row.status is ModuleStatus.Failed
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                        )
                    }
                }
                Switch(
                    checked = row.selected,
                    enabled = !row.module.alwaysOn,
                    onCheckedChange = { kernel.setSelected(row.module.id, it) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeChooser(themeMode: ThemeMode, onThemeModeChange: (ThemeMode) -> Unit) {
    Text("Тема", style = MaterialTheme.typography.titleMedium)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        ThemeMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = themeMode == mode,
                onClick = { onThemeModeChange(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                label = { Text(mode.label, maxLines = 1) },
            )
        }
    }
}

private const val MINUTE_MILLIS = 60_000L

/** Hints from modules, plus a note for each switched-on module that cannot run and why. */
@Composable
private fun Hints(kernel: Kernel, snapshot: UiSnapshot) {
    snapshot.modules.filter { it.selected && it.status is ModuleStatus.Blocked }.forEach { row ->
        SuggestionCard(
            title = "«${row.module.title}» не работает",
            text = (row.note ?: "") + ". Или выключите этот модуль во вкладке «Модули».",
            actions = emptyList(),
        )
    }
    snapshot.suggestions.forEach { (source, suggestion) ->
        SuggestionCard(
            title = suggestion.title,
            text = suggestion.text,
            actions = suggestion.actions.map { action -> action.label to { source.choose(suggestion.id, action.id) } },
        )
    }
}

private fun profileDetails(profile: TripProfile) =
    "в пути ${profile.travelTime.inWholeMinutes} мин, будить за ${profile.warningLead.inWholeMinutes} мин"
