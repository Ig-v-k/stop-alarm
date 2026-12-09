package stopalarm.modules.profilesmanual

import stopalarm.core.Capabilities
import stopalarm.core.FieldCodec
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.Points
import stopalarm.core.ProfileEditor
import stopalarm.core.ProfilesChanged
import stopalarm.core.TripCodec
import stopalarm.core.TripProfile
import stopalarm.core.TripProfileSource

/** Routes the user types in: name, travel time, how early to wake. */
class ManualProfilesModule : Module {
    override val id = ModuleId("profiles-manual")
    override val title = "Мои маршруты"
    override val description = "Маршруты, которые вы вводите сами: название, время в пути и за сколько минут будить."
    override val provides = setOf(Capabilities.TRIP_PROFILES, Capabilities.PROFILE_EDITOR)
    override val enabledByDefault = true

    override fun onEnable(context: ModuleContext) {
        val store = ManualProfileStore(context)
        context.contribute(Points.TRIP_PROFILES, store)
        context.contribute(Points.PROFILE_EDITOR, store)
    }
}

internal class ManualProfileStore(private val context: ModuleContext) : TripProfileSource, ProfileEditor {
    override fun profiles(): List<TripProfile> =
        FieldCodec.decodeRows(context.settings.string(PROFILES_KEY).orEmpty()).mapNotNull(TripCodec::profileFrom)

    override fun save(profile: TripProfile) {
        val others = profiles().filterNot { it.id == profile.id }
        write(others + profile)
    }

    override fun remove(profileId: String) {
        write(profiles().filterNot { it.id == profileId })
    }

    private fun write(profiles: List<TripProfile>) {
        context.settings.putString(PROFILES_KEY, FieldCodec.encodeRows(profiles.map(TripCodec::profileFields)))
        context.events.publish(ProfilesChanged)
    }

    private companion object {
        const val PROFILES_KEY = "profiles"
    }
}
