package stopalarm.core

/** What an enabled module sees of the kernel. Everything registered here is released when the module is disabled. */
interface ModuleContext {
    val events: EventBus
    val extensions: Extensions
    val clock: Clock

    /** Settings scoped to this module: keys cannot collide with other modules. */
    val settings: ScopedSettings

    fun <T : Any> contribute(point: ExtensionPoint<T>, implementation: T)

    /** Hand a subscription to the kernel, which cancels it when the module is disabled. */
    fun track(subscription: Subscription)
}

/** Subscribe to events of type [T] for as long as the module stays enabled. */
inline fun <reified T : Event> ModuleContext.on(noinline handler: (T) -> Unit) {
    track(events.on(handler))
}
