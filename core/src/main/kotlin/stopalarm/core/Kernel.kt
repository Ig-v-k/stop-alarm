package stopalarm.core

sealed interface ModuleStatus {
    data object Enabled : ModuleStatus

    data object Off : ModuleStatus

    /** Selected, but some required capabilities are not offered by any enabled module. */
    data class Blocked(val missing: Set<Capability>) : ModuleStatus

    /** onEnable threw; the module stays off until the user switches it again. */
    data class Failed(val message: String) : ModuleStatus
}

/**
 * Owns the modules: keeps the user's selection in settings, enables the selected modules whose
 * requirements are met (providers first) and disables the rest, releasing what they registered.
 */
class Kernel(
    modules: List<Module>,
    private val store: SettingsStore,
    val clock: Clock,
) {
    val modules: List<Module> = modules.toList()
    val events = EventBus()

    private val extensionRegistry = ExtensionRegistry()
    val extensions: Extensions get() = extensionRegistry

    private val active = LinkedHashMap<ModuleId, ActiveModule>()
    private val failures = mutableMapOf<ModuleId, String>()
    private var selected: Set<ModuleId> = emptySet()

    init {
        val duplicates = this.modules.groupBy { it.id }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Duplicate module ids: $duplicates" }
    }

    fun start() {
        selected = loadSelection()
        apply()
    }

    fun isSelected(id: ModuleId): Boolean = module(id).alwaysOn || id in selected

    fun setSelected(id: ModuleId, value: Boolean) {
        if (module(id).alwaysOn) return
        selected = if (value) selected + id else selected - id
        store.put(SELECTION_KEY, selected.joinToString(",") { it.value })
        failures.remove(id)
        apply()
    }

    fun status(id: ModuleId): ModuleStatus {
        val module = module(id)
        val failure = failures[id]
        return when {
            id in active -> ModuleStatus.Enabled
            failure != null -> ModuleStatus.Failed(failure)
            !isSelected(id) -> ModuleStatus.Off
            else -> ModuleStatus.Blocked(module.requires - activeCapabilities())
        }
    }

    fun providersOf(capability: Capability): List<Module> =
        modules.filter { capability in it.offeredCapabilities() }

    private fun module(id: ModuleId): Module =
        modules.firstOrNull { it.id == id } ?: throw IllegalArgumentException("Unknown module: $id")

    private fun loadSelection(): Set<ModuleId> {
        val stored = store.get(SELECTION_KEY)
            ?: return modules.filter { it.enabledByDefault }.map { it.id }.toSet()
        val known = modules.map { it.id.value }.toSet()
        return stored.split(',').filter { it in known }.map { ModuleId(it) }.toSet()
    }

    private fun apply() {
        val target = resolveEnableOrder()
        val targetIds = target.map { it.id }.toSet()
        active.keys.toList().asReversed().filter { it !in targetIds }.forEach { disable(it) }
        for (module in target) {
            if (module.id in active) continue
            if (activeCapabilities().containsAll(module.requires)) enable(module)
        }
        events.publish(ModulesChanged)
    }

    /** Selected modules whose requirements can all be met, ordered so that providers come before their users. */
    private fun resolveEnableOrder(): List<Module> {
        var candidates = modules.filter { isSelected(it.id) && it.id !in failures }
        while (true) {
            val offered = candidates.flatMap { it.offeredCapabilities() }.toSet()
            val satisfied = candidates.filter { offered.containsAll(it.requires) }
            if (satisfied.size == candidates.size) break
            candidates = satisfied
        }
        val ordered = mutableListOf<Module>()
        val offeredSoFar = mutableSetOf<Capability>()
        val remaining = candidates.toMutableList()
        while (remaining.isNotEmpty()) {
            // Modules in a requirement cycle never become ready and stay off.
            val next = remaining.firstOrNull { offeredSoFar.containsAll(it.requires) } ?: break
            ordered += next
            offeredSoFar += next.offeredCapabilities()
            remaining -= next
        }
        return ordered
    }

    private fun activeCapabilities(): Set<Capability> =
        active.values.flatMap { it.module.offeredCapabilities() }.toSet()

    private fun enable(module: Module) {
        val context = ActiveModule(module)
        try {
            module.onEnable(context)
            active[module.id] = context
        } catch (exception: Exception) {
            context.release()
            failures[module.id] = exception.message ?: exception::class.simpleName ?: "error"
        }
    }

    private fun disable(id: ModuleId) {
        val activeModule = active.remove(id) ?: return
        try {
            activeModule.module.onDisable()
        } catch (exception: Exception) {
            events.errorListener(exception)
        } finally {
            activeModule.release()
        }
    }

    private inner class ActiveModule(val module: Module) : ModuleContext {
        private val subscriptions = mutableListOf<Subscription>()

        override val events: EventBus get() = this@Kernel.events
        override val extensions: Extensions get() = this@Kernel.extensions
        override val clock: Clock get() = this@Kernel.clock
        override val settings = ScopedSettings(store, "module.${module.id.value}")

        override fun <T : Any> contribute(point: ExtensionPoint<T>, implementation: T) {
            extensionRegistry.add(module.id, point, implementation)
        }

        override fun track(subscription: Subscription) {
            subscriptions += subscription
        }

        fun release() {
            subscriptions.forEach { it.cancel() }
            subscriptions.clear()
            extensionRegistry.removeAll(module.id)
        }
    }

    private companion object {
        const val SELECTION_KEY = "core.selectedModules"
    }
}
