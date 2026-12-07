package stopalarm.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KernelTest {
    private val greeting = ExtensionPoint<String>("greeting")
    private val speech = Capability("speech")

    private class TestModule(
        name: String,
        override val provides: Set<Capability> = emptySet(),
        override val requires: Set<Capability> = emptySet(),
        override val enabledByDefault: Boolean = false,
        override val alwaysOn: Boolean = false,
        private val enable: (ModuleContext) -> Unit = {},
    ) : Module {
        override val id = ModuleId(name)
        override val title = name
        override val description = name
        var disabledCount = 0

        override fun onEnable(context: ModuleContext) = enable(context)

        override fun onDisable() {
            disabledCount++
        }
    }

    private fun kernelOf(vararg modules: Module, store: SettingsStore = InMemorySettingsStore()) =
        Kernel(modules.toList(), store, Clock { 0L }).also { it.start() }

    @Test
    fun `given fresh settings when started then only default modules are enabled`() {
        // given
        val defaultModule = TestModule("default-module", enabledByDefault = true)
        val optionalModule = TestModule("optional-module")

        // when
        val kernel = kernelOf(defaultModule, optionalModule)

        // then
        assertEquals(ModuleStatus.Enabled, kernel.status(defaultModule.id))
        assertEquals(ModuleStatus.Off, kernel.status(optionalModule.id))
    }

    @Test
    fun `given missing provider when module is selected then it is blocked and contributes nothing`() {
        // given
        val speaker = TestModule("speaker", requires = setOf(speech), enabledByDefault = true) {
            it.contribute(greeting, "hello")
        }
        val voice = TestModule("voice", provides = setOf(speech))
        val kernel = kernelOf(speaker, voice)

        // when
        val status = kernel.status(speaker.id)

        // then
        assertEquals(ModuleStatus.Blocked(setOf(speech)), status)
        assertEquals(emptyList(), kernel.extensions.all(greeting))
    }

    @Test
    fun `given blocked module when provider is selected then module starts`() {
        // given
        val speaker = TestModule("speaker", requires = setOf(speech), enabledByDefault = true) {
            it.contribute(greeting, "hello")
        }
        val voice = TestModule("voice", provides = setOf(speech))
        val kernel = kernelOf(speaker, voice)

        // when
        kernel.setSelected(voice.id, true)

        // then
        assertEquals(ModuleStatus.Enabled, kernel.status(speaker.id))
        assertEquals(listOf("hello"), kernel.extensions.all(greeting))
    }

    @Test
    fun `given running dependent when provider is switched off then dependent is released`() {
        // given
        var heard = 0
        val speaker = TestModule("speaker", requires = setOf(speech), enabledByDefault = true) { context ->
            context.contribute(greeting, "hello")
            context.on<ModulesChanged> { heard++ }
        }
        val voice = TestModule("voice", provides = setOf(speech), enabledByDefault = true)
        val kernel = kernelOf(speaker, voice)
        val heardBeforeSwitch = heard

        // when
        kernel.setSelected(voice.id, false)
        kernel.events.publish(ModulesChanged)

        // then
        assertEquals(ModuleStatus.Blocked(setOf(speech)), kernel.status(speaker.id))
        assertEquals(1, speaker.disabledCount)
        assertEquals(emptyList(), kernel.extensions.all(greeting))
        assertEquals(heardBeforeSwitch, heard)
    }

    @Test
    fun `given saved selection when kernel restarts then selection is restored`() {
        // given
        val store = InMemorySettingsStore()
        val optionalModule = TestModule("optional-module")
        kernelOf(optionalModule, store = store).setSelected(optionalModule.id, true)

        // when
        val restarted = kernelOf(TestModule("optional-module"), store = store)

        // then
        assertEquals(ModuleStatus.Enabled, restarted.status(optionalModule.id))
    }

    @Test
    fun `given always-on module when user switches it off then it keeps running`() {
        // given
        val infrastructure = TestModule("infrastructure", alwaysOn = true)
        val kernel = kernelOf(infrastructure)

        // when
        kernel.setSelected(infrastructure.id, false)

        // then
        assertEquals(ModuleStatus.Enabled, kernel.status(infrastructure.id))
    }

    @Test
    fun `given module failing on enable when started then it is marked failed and others run`() {
        // given
        val broken = TestModule("broken", enabledByDefault = true) {
            it.contribute(greeting, "partial")
            throw IllegalStateException("no speaker")
        }
        val healthy = TestModule("healthy", enabledByDefault = true)

        // when
        val kernel = kernelOf(broken, healthy)

        // then
        assertEquals(ModuleStatus.Failed("no speaker"), kernel.status(broken.id))
        assertEquals(ModuleStatus.Enabled, kernel.status(healthy.id))
        assertEquals(emptyList(), kernel.extensions.all(greeting))
    }

    @Test
    fun `given failing event handler when event is published then other handlers still run`() {
        // given
        val kernel = kernelOf()
        val errors = mutableListOf<Exception>()
        kernel.events.errorListener = { errors += it }
        var delivered = false
        kernel.events.on<ProfilesChanged> { throw IllegalStateException("broken handler") }
        kernel.events.on<ProfilesChanged> { delivered = true }

        // when
        kernel.events.publish(ProfilesChanged)

        // then
        assertTrue(delivered)
        assertEquals("broken handler", errors.single().message)
    }
}
