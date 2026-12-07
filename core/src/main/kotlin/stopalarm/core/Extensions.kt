package stopalarm.core

/** A named slot modules plug implementations into. Compared by identity: declare each point once, in [Points]. */
class ExtensionPoint<T : Any>(val name: String) {
    override fun toString() = name
}

/** Read access to all current contributions. */
interface Extensions {
    fun <T : Any> all(point: ExtensionPoint<T>): List<T>

    fun <T : Any> first(point: ExtensionPoint<T>): T? = all(point).firstOrNull()
}

internal class ExtensionRegistry : Extensions {
    private class Contribution(val owner: ModuleId, val point: ExtensionPoint<*>, val implementation: Any)

    private val contributions = mutableListOf<Contribution>()

    fun <T : Any> add(owner: ModuleId, point: ExtensionPoint<T>, implementation: T) {
        contributions += Contribution(owner, point, implementation)
    }

    fun removeAll(owner: ModuleId) {
        contributions.removeAll { it.owner == owner }
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> all(point: ExtensionPoint<T>): List<T> =
        contributions.filter { it.point === point }.map { it.implementation as T }
}
