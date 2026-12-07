package stopalarm.core

/** Unique module identifier; stored in settings, so it never changes. Lowercase letters, digits, dashes. */
data class ModuleId(val value: String) {
    init {
        require(value.matches(Regex("[a-z0-9-]+"))) { "Invalid module id: $value" }
    }

    override fun toString() = value
}

/** Something a module offers to others, e.g. "alarm-scheduler". Modules depend on capabilities, never on each other. */
data class Capability(val value: String) {
    override fun toString() = value
}

/**
 * One switchable feature. The kernel enables it only when it is selected in the settings
 * (or [alwaysOn]) and every capability in [requires] is offered by another enabled module.
 */
interface Module {
    val id: ModuleId
    val title: String
    val description: String

    /** Capabilities this module offers besides the implicit one named after its [id]. */
    val provides: Set<Capability> get() = emptySet()

    /** Capabilities other enabled modules must offer before this one can run. */
    val requires: Set<Capability> get() = emptySet()

    /** Selected on first start, before the user changes anything. */
    val enabledByDefault: Boolean get() = false

    /** Infrastructure the user cannot switch off. */
    val alwaysOn: Boolean get() = false

    /** Register contributions and subscriptions through [context]; the kernel releases them on disable. */
    fun onEnable(context: ModuleContext)

    /** Release resources not registered through the context (players, vibrators). */
    fun onDisable() {}
}

/** Every capability the module offers, including the one named after its id. */
fun Module.offeredCapabilities(): Set<Capability> = provides + Capability(id.value)
