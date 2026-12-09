package stopalarm.core

/**
 * Local calendar arithmetic on epoch millis, without java.time (core stays pure Kotlin).
 * Days are numbered from 1970-01-01 in local time; weekdays go Monday = 0 .. Sunday = 6.
 */
object LocalTime {
    const val MINUTE_MILLIS = 60_000L
    const val DAY_MINUTES = 24 * 60
    const val DAY_MILLIS = DAY_MINUTES * MINUTE_MILLIS

    /** 1970-01-01 was a Thursday. */
    private const val EPOCH_WEEKDAY = 3

    fun dayIndex(clock: Clock, atMillis: Long): Long = local(clock, atMillis).floorDiv(DAY_MILLIS)

    fun weekday(clock: Clock, atMillis: Long): Int = weekdayOfDay(dayIndex(clock, atMillis))

    fun weekdayOfDay(dayIndex: Long): Int = (dayIndex + EPOCH_WEEKDAY).mod(7L).toInt()

    fun minuteOfDay(clock: Clock, atMillis: Long): Int =
        (local(clock, atMillis).mod(DAY_MILLIS) / MINUTE_MILLIS).toInt()

    /** Epoch millis of [minuteOfDay] on local day [dayIndex]. */
    fun at(clock: Clock, dayIndex: Long, minuteOfDay: Int): Long {
        val localMillis = dayIndex * DAY_MILLIS + minuteOfDay * MINUTE_MILLIS
        val guess = localMillis - clock.utcOffsetMillis(localMillis)
        return localMillis - clock.utcOffsetMillis(guess)
    }

    fun formatMinute(minuteOfDay: Int): String =
        "${(minuteOfDay / 60).toString().padStart(2, '0')}:${(minuteOfDay % 60).toString().padStart(2, '0')}"

    fun format(clock: Clock, atMillis: Long): String = formatMinute(minuteOfDay(clock, atMillis))

    private fun local(clock: Clock, atMillis: Long) = atMillis + clock.utcOffsetMillis(atMillis)
}
