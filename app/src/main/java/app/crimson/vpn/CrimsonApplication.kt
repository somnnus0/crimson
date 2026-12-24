package app.crimson.vpn

import android.app.Application
import android.content.Context

class CrimsonApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        settingsStore = SettingsStore(this)
        AwgStore.ensureLoaded(this)
        LocationStore.ensureLoaded(this)
        TrafficStatsStore.ensureLoaded(this)
    }

    companion object {
        @Volatile
        lateinit var instance: CrimsonApplication
            private set

        @Volatile
        lateinit var settingsStore: SettingsStore
            private set

        fun sharedSettings(context: Context): SettingsStore {
            return if (::settingsStore.isInitialized) settingsStore else SettingsStore(context.applicationContext)
        }
    }
}
