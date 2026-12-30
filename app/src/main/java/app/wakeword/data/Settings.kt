package app.wakeword.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.wakeword.schedule.ScheduleCodec
import app.wakeword.schedule.WeekSchedule
import app.wakeword.wake.EngineType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class Settings(
    val enabled: Boolean = false,
    val engine: EngineType = EngineType.PHRASE,
    /** What to say, for [EngineType.PHRASE]. */
    val phrase: String = "Hey Jarvis",
    /** 0..1, higher triggers more easily. */
    val sensitivity: Float = 0.5f,
    /** Pick Haiku in Claude's voice settings after each launch. */
    val chooseHaiku: Boolean = true,
    val schedule: WeekSchedule = WeekSchedule(),
)

private val Context.dataStore by preferencesDataStore(name = "settings")

private val ENABLED = booleanPreferencesKey("enabled")
private val ENGINE = stringPreferencesKey("engine_2")
private val PHRASE = stringPreferencesKey("phrase")
private val SENSITIVITY = floatPreferencesKey("sensitivity")
private val CHOOSE_HAIKU = booleanPreferencesKey("choose_haiku")
private val SCHEDULE = stringPreferencesKey("schedule")

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    val settings: Flow<Settings> = store.data.map { it.toSettings() }

    suspend fun current(): Settings = settings.first()

    suspend fun update(change: (Settings) -> Settings) {
        store.edit { prefs -> prefs.write(change(prefs.toSettings())) }
    }

    private fun Preferences.toSettings() = Settings(
        enabled = this[ENABLED] ?: false,
        engine = EngineType.entries.find { it.name == this[ENGINE] } ?: EngineType.PHRASE,
        phrase = this[PHRASE] ?: "Hey Jarvis",
        sensitivity = this[SENSITIVITY] ?: 0.5f,
        chooseHaiku = this[CHOOSE_HAIKU] ?: true,
        schedule = ScheduleCodec.decode(this[SCHEDULE]),
    )

    private fun MutablePreferences.write(s: Settings) {
        this[ENABLED] = s.enabled
        this[ENGINE] = s.engine.name
        this[PHRASE] = s.phrase
        this[SENSITIVITY] = s.sensitivity
        this[CHOOSE_HAIKU] = s.chooseHaiku
        this[SCHEDULE] = ScheduleCodec.encode(s.schedule)
    }
}
