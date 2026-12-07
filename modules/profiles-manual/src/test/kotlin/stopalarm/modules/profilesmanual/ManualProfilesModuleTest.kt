package stopalarm.modules.profilesmanual

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.Points
import stopalarm.core.ProfilesChanged
import stopalarm.core.TripProfile
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.recordEvents
import kotlin.time.Duration.Companion.minutes
import kotlin.test.Test
import kotlin.test.assertEquals

class ManualProfilesModuleTest {
    private val store = InMemorySettingsStore()
    private val route = TripProfile("route-1", "Trąbki | Wielkie\nnoc", travelTime = 40.minutes, warningLead = 3.minutes)

    private fun startKernel() = Kernel(listOf(ManualProfilesModule()), store, FakeClock()).also { it.start() }

    @Test
    fun `given saved route when kernel restarts then route is listed unchanged`() {
        // given
        startKernel().extensions.first(Points.PROFILE_EDITOR)!!.save(route)

        // when
        val profiles = startKernel().extensions.first(Points.TRIP_PROFILES)!!.profiles()

        // then
        assertEquals(listOf(route), profiles)
    }

    @Test
    fun `given saved route when saved again with same id then it is replaced`() {
        // given
        val kernel = startKernel()
        val editor = kernel.extensions.first(Points.PROFILE_EDITOR)!!
        editor.save(route)

        // when
        editor.save(route.copy(travelTime = 45.minutes))

        // then
        assertEquals(listOf(route.copy(travelTime = 45.minutes)), kernel.extensions.first(Points.TRIP_PROFILES)!!.profiles())
    }

    @Test
    fun `given two routes when one is removed then the other stays and change is announced`() {
        // given
        val kernel = startKernel()
        val editor = kernel.extensions.first(Points.PROFILE_EDITOR)!!
        val otherRoute = route.copy(id = "route-2", name = "Gdańsk")
        editor.save(route)
        editor.save(otherRoute)
        val events = kernel.recordEvents()

        // when
        editor.remove(route.id)

        // then
        assertEquals(listOf(otherRoute), kernel.extensions.first(Points.TRIP_PROFILES)!!.profiles())
        assertEquals(listOf(ProfilesChanged), events)
    }
}
