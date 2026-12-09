package stopalarm.core

/** Port to persistent key-value storage; the platform supplies the implementation. A null value removes the key. */
interface SettingsStore {
    fun get(key: String): String?

    fun put(key: String, value: String?)
}

class InMemorySettingsStore : SettingsStore {
    private val values = mutableMapOf<String, String>()

    override fun get(key: String): String? = values[key]

    override fun put(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}

/** View of a [SettingsStore] where every key gets a prefix, e.g. "module.timer.". */
class ScopedSettings(private val store: SettingsStore, private val prefix: String) {
    fun string(key: String): String? = store.get(fullKey(key))

    fun putString(key: String, value: String?) = store.put(fullKey(key), value)

    fun int(key: String, default: Int): Int = string(key)?.toIntOrNull() ?: default

    fun putInt(key: String, value: Int) = putString(key, value.toString())

    private fun fullKey(key: String) = "$prefix.$key"
}

/** Port to the current time, replaced by a fake in tests. */
fun interface Clock {
    fun nowMillis(): Long

    /** Offset of the user's local time from UTC at [atMillis] (time zone and DST). Schedules are local. */
    fun utcOffsetMillis(atMillis: Long): Long = 0
}
