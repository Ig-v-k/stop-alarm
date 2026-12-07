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
