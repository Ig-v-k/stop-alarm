package stopalarm.core

data class TripStarted(val trip: Trip) : Event

data class TripCancelled(val trip: Trip) : Event

/** Published by the platform when the OS alarm goes off; the timer turns it into [AlarmFired]. */
data class AlarmDue(val tripId: String) : Event

/** Time to wake the user: notifiers start here. */
data class AlarmFired(val trip: Trip) : Event

/** The user stopped the alarm: notifiers stop here. */
data class AlarmStopped(val trip: Trip) : Event

data object ProfilesChanged : Event

data object ModulesChanged : Event

/** A route's planned departures changed (schedule edited or learned). */
data object SchedulesChanged : Event

/** Published by the platform when a wakeup set through [WakeupScheduler] is due. */
data class WakeupDue(val key: String) : Event

/** The user tapped an action of a [Notice] posted through [NoticePoster]. */
data class NoticeActionChosen(val noticeKey: String, val actionId: String) : Event

/** The user moved the alarm of the running trip. */
data class AlarmMoved(val trip: Trip) : Event

/** Some module's suggestions changed: the UI rereads them. */
data object SuggestionsChanged : Event
