package stopalarm.core

/** Marker for everything published on the [EventBus]. */
interface Event

fun interface Subscription {
    fun cancel()
}

/**
 * Synchronous publish/subscribe. A failing handler does not stop the others:
 * its exception goes to [errorListener], so one broken module cannot silence the alarm.
 */
class EventBus {
    private class Handler(val accepts: (Event) -> Boolean, val handle: (Event) -> Unit)

    private val handlers = mutableListOf<Handler>()

    var errorListener: (Exception) -> Unit = {}

    fun subscribe(accepts: (Event) -> Boolean, handle: (Event) -> Unit): Subscription {
        val handler = Handler(accepts, handle)
        handlers += handler
        return Subscription { handlers.remove(handler) }
    }

    inline fun <reified T : Event> on(noinline handler: (T) -> Unit): Subscription =
        subscribe({ it is T }) { handler(it as T) }

    fun publish(event: Event) {
        for (handler in handlers.toList()) {
            if (!handler.accepts(event)) continue
            try {
                handler.handle(event)
            } catch (exception: Exception) {
                errorListener(exception)
            }
        }
    }
}
