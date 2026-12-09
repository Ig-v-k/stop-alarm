package app.stopalarm.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import stopalarm.core.Kernel
import stopalarm.core.LocalTime
import stopalarm.core.PlannedTrip
import stopalarm.core.Points
import stopalarm.core.ScheduleEditor
import stopalarm.core.StartOptions
import stopalarm.core.TripProfile
import stopalarm.core.WeeklySlot
import stopalarm.core.plannedTrips

private val WEEKDAY_NAMES = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

/** A departure worth offering on the trip tab: within the next 90 minutes, or already gone while its alarm is still ahead. */
internal fun upcomingPlanned(kernel: Kernel, profiles: List<TripProfile>): Pair<PlannedTrip, TripProfile>? {
    val control = kernel.extensions.first(Points.TRIP_CONTROL) ?: return null
    val now = kernel.clock.nowMillis()
    return kernel.extensions.plannedTrips(now - 2 * 60 * LocalTime.MINUTE_MILLIS, now + 90 * LocalTime.MINUTE_MILLIS)
        .firstNotNullOfOrNull { planned ->
            val profile = profiles.firstOrNull { it.id == planned.profileId } ?: return@firstNotNullOfOrNull null
            val alarmAhead = control.previewAlarm(profile.id, planned.departureMillis) > now + LocalTime.MINUTE_MILLIS
            if (alarmAhead) planned to profile else null
        }
}

/** The planned ride with its suggested alarm; the user may move the alarm before tapping "Start". */
@Composable
internal fun UpcomingTripCard(kernel: Kernel, planned: PlannedTrip, profile: TripProfile) {
    val context = LocalContext.current
    val control = kernel.extensions.first(Points.TRIP_CONTROL) ?: return
    val clock = kernel.clock
    val suggested = remember(planned) { control.previewAlarm(profile.id, planned.departureMillis) }
    var shiftMinutes by remember(planned) { mutableIntStateOf(0) }
    val alarm = suggested + shiftMinutes * LocalTime.MINUTE_MILLIS
    val departed = planned.departureMillis <= clock.nowMillis()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (planned.source == "schedule-learned") "Обычно вы едете в это время" else "По расписанию",
                style = MaterialTheme.typography.labelMedium,
            )
            Text(profile.name, style = MaterialTheme.typography.titleLarge)
            Text(
                (if (departed) "Отправление было в " else "Отправление в ") + LocalTime.format(clock, planned.departureMillis),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Будильник в ${LocalTime.format(clock, alarm)}", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { shiftMinutes-- }) { Text("−1") }
                OutlinedButton(onClick = { shiftMinutes++ }, modifier = Modifier.padding(start = 8.dp)) { Text("+1") }
            }
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val options = StartOptions(
                        startedAtMillis = planned.departureMillis,
                        alarmAtMillis = alarm.takeIf { shiftMinutes != 0 },
                    )
                    runCatching { control.start(profile.id, options) }
                        .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
                },
            ) { Text(if (departed) "Старт с ${LocalTime.format(clock, planned.departureMillis)}" else "Старт") }
        }
    }
}

/** Weekly departures of one route: list with remove buttons and a small form to add one. */
@Composable
internal fun RouteSchedule(editor: ScheduleEditor, profileId: String, slots: List<WeeklySlot>) {
    slots.forEach { slot ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🕒 ${weekdaysText(slot.weekdays)} ${LocalTime.formatMinute(slot.minuteOfDay)}", modifier = Modifier.weight(1f))
            TextButton(onClick = { editor.save(profileId, slots - slot) }) { Text("✕") }
        }
    }
    var adding by rememberSaveable(profileId) { mutableStateOf(false) }
    if (!adding) {
        TextButton(onClick = { adding = true }) { Text("+ время отправления") }
        return
    }
    var weekdays by rememberSaveable(profileId) { mutableStateOf((0..4).toList()) }
    var time by rememberSaveable(profileId) { mutableStateOf("") }
    val minuteOfDay = parseTime(time)
    WeekdayPicker(weekdays) { weekdays = it }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = time,
            onValueChange = { time = it.filter { char -> char.isDigit() || char == ':' }.take(5) },
            label = { Text("Время, ЧЧ:ММ") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(
            enabled = minuteOfDay != null && weekdays.isNotEmpty(),
            onClick = {
                editor.save(profileId, slots + WeeklySlot(weekdays.toSet(), minuteOfDay ?: 0))
                time = ""
                adding = false
            },
        ) { Text("Добавить") }
    }
}

/** Seven toggles, Monday first. */
@Composable
internal fun WeekdayPicker(weekdays: List<Int>, onChange: (List<Int>) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
        WEEKDAY_NAMES.forEachIndexed { day, name ->
            val toggle = { onChange(if (day in weekdays) weekdays - day else (weekdays + day).sorted()) }
            val modifier = Modifier.weight(1f)
            if (day in weekdays) {
                Button(onClick = toggle, modifier = modifier, contentPadding = PaddingValues(0.dp)) { Text(name) }
            } else {
                OutlinedButton(onClick = toggle, modifier = modifier, contentPadding = PaddingValues(0.dp)) { Text(name) }
            }
        }
    }
}

/** A hint from a module (or about a module that cannot run) with its buttons. */
@Composable
internal fun SuggestionCard(title: String, text: String, actions: List<Pair<String, () -> Unit>>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("💡 $title", style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall)
            if (actions.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEachIndexed { index, (label, onClick) ->
                        if (index == 0) Button(onClick = onClick) { Text(label) } else TextButton(onClick = onClick) { Text(label) }
                    }
                }
            }
        }
    }
}

internal fun parseTime(text: String): Int? {
    val parts = if (':' in text) text.split(':') else if (text.length in 3..4) listOf(text.dropLast(2), text.takeLast(2)) else return null
    val hours = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val minutes = parts.getOrNull(1)?.toIntOrNull() ?: return null
    return if (hours in 0..23 && minutes in 0..59) hours * 60 + minutes else null
}

private fun weekdaysText(weekdays: Set<Int>): String = when (weekdays) {
    (0..6).toSet() -> "ежедневно"
    (0..4).toSet() -> "Пн–Пт"
    setOf(5, 6) -> "Сб, Вс"
    else -> weekdays.sorted().joinToString(", ") { WEEKDAY_NAMES[it] }
}
