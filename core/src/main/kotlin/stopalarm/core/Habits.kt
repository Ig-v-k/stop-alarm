package stopalarm.core

/**
 * Finds habits in past trip starts: the same weekday at about the same time, again and again.
 * Shared by the modules that predict departures and suggest schedules, so both read habits the same way.
 */
object Habits {
    const val MIN_OCCURRENCES = 3
    const val SPREAD_MINUTES = 30
    const val LOOKBACK_DAYS = 28
    /** Weekdays whose usual times are this close become one weekly slot. */
    const val MERGE_MINUTES = 15

    /**
     * Usual start minute on local [day], from starts on the same weekday in the [LOOKBACK_DAYS] before it:
     * the median of the largest group within [SPREAD_MINUTES], if it has at least [MIN_OCCURRENCES] starts.
     */
    fun usualMinute(clock: Clock, startsMillis: List<Long>, day: Long): Int? {
        val weekday = LocalTime.weekdayOfDay(day)
        val minutes = startsMillis.filter {
            val startDay = LocalTime.dayIndex(clock, it)
            startDay in (day - LOOKBACK_DAYS) until day && LocalTime.weekdayOfDay(startDay) == weekday
        }.map { LocalTime.minuteOfDay(clock, it) }.sorted()
        val best = minutes.indices
            .map { first -> minutes.drop(first).takeWhile { it - minutes[first] <= SPREAD_MINUTES } }
            .maxByOrNull { it.size }
            ?: return null
        return if (best.size >= MIN_OCCURRENCES) best[best.size / 2] else null
    }

    /** The habits as weekly slots for the coming week after local day [today]; weekdays with close times merge. */
    fun weeklySlots(clock: Clock, startsMillis: List<Long>, today: Long): List<WeeklySlot> {
        val usual = (today + 1..today + 7).mapNotNull { day ->
            usualMinute(clock, startsMillis, day)?.let { LocalTime.weekdayOfDay(day) to it }
        }.sortedBy { it.second }
        val groups = mutableListOf<MutableList<Pair<Int, Int>>>()
        for (entry in usual) {
            val group = groups.lastOrNull()
            if (group != null && entry.second - group.first().second <= MERGE_MINUTES) group += entry else groups += mutableListOf(entry)
        }
        return groups.map { group ->
            val minutes = group.map { it.second }.sorted()
            WeeklySlot(group.map { it.first }.toSet(), minutes[minutes.size / 2])
        }
    }
}
