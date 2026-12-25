package com.usbsmartconnect.app.data.local

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.usbsmartconnect.app.data.repository.SessionStore
import com.usbsmartconnect.app.data.repository.SettingsRepository
import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.domain.model.ConnectionPhase
import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.MethodPreference
import com.usbsmartconnect.app.domain.model.OperatingMode
import com.usbsmartconnect.app.domain.model.ThemeMode
import com.usbsmartconnect.app.domain.statemachine.MachineState
import com.usbsmartconnect.app.domain.usecase.SessionContinuity
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.settingsStore by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)
private val Context.sessionStore by preferencesDataStore(
    name = "session",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: default

private fun DataStore<Preferences>.safeData(): Flow<Preferences> =
    data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

class DataStoreSettingsRepository(context: Context) : SettingsRepository {
    private val store = context.settingsStore

    override val settings: Flow<AppSettings> = store.safeData().map(::read).distinctUntilChanged()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { write(it, transform(read(it))) }
    }

    override suspend fun reset() = update { AppSettings(onboardingDone = it.onboardingDone) }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            onboardingDone = p[ONBOARDING] ?: d.onboardingDone,
            monitoringEnabled = p[MONITORING] ?: d.monitoringEnabled,
            mode = enumOr(p[MODE], d.mode),
            startOnBoot = p[BOOT] ?: d.startOnBoot,
            detailedStatusNotification = p[STATUS] ?: d.detailedStatusNotification,
            askOncePerSession = p[ONCE] ?: d.askOncePerSession,
            askOnUsbPower = p[POWER] ?: d.askOnUsbPower,
            method = enumOr<MethodPreference>(p[METHOD], d.method),
            theme = enumOr<ThemeMode>(p[THEME], d.theme),
            detailedDiagnostics = p[DIAGNOSTICS] ?: d.detailedDiagnostics,
        )
    }

    private fun write(p: MutablePreferences, s: AppSettings) {
        p[ONBOARDING] = s.onboardingDone
        p[MONITORING] = s.monitoringEnabled
        p[MODE] = s.mode.name
        p[BOOT] = s.startOnBoot
        p[STATUS] = s.detailedStatusNotification
        p[ONCE] = s.askOncePerSession
        p[POWER] = s.askOnUsbPower
        p[METHOD] = s.method.name
        p[THEME] = s.theme.name
        p[DIAGNOSTICS] = s.detailedDiagnostics
    }

    private companion object {
        val ONBOARDING = booleanPreferencesKey("onboarding_done")
        val MONITORING = booleanPreferencesKey("monitoring")
        val MODE = stringPreferencesKey("mode")
        val BOOT = booleanPreferencesKey("start_on_boot")
        val STATUS = booleanPreferencesKey("detailed_status")
        val ONCE = booleanPreferencesKey("ask_once")
        val POWER = booleanPreferencesKey("ask_on_usb_power")
        val METHOD = stringPreferencesKey("method")
        val THEME = stringPreferencesKey("theme")
        val DIAGNOSTICS = booleanPreferencesKey("detailed_diagnostics")
    }
}

class DataStoreSessionStore(
    private val context: Context,
    private val isPromptShowing: (Long) -> Boolean,
) : SessionStore {
    private val store = context.sessionStore

    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    override suspend fun restore(): MachineState {
        val p = store.safeData().first()
        val lastId = p[LAST_ID] ?: 0
        val session = p[SESSION] ?: 0
        // A session cannot be trusted across a reboot; ids keep growing so old requests stay stale.
        if (session == 0L || p[BOOT_ID] != bootCount()) return MachineState(lastId = lastId)
        val declined = p[DECLINED] ?: false
        // A question that is still on screen can be answered now, so it needs no remembered consent.
        val waiting = !declined && isPromptShowing(session)
        return MachineState(
            phase = when {
                declined -> ConnectionPhase.CHARGING_ONLY
                waiting -> ConnectionPhase.WAITING_USER_CONFIRMATION
                else -> ConnectionPhase.CONNECTION_UNVERIFIED
            },
            link = LinkKind.USB_POWER_ONLY,
            sessionId = session,
            lastId = lastId,
            handled = p[HANDLED] ?: false,
            declined = declined,
            answered = p[ANSWERED] ?: false,
            uncertain = !waiting && !SessionContinuity.holds(lastProcessEnd(), System.currentTimeMillis()),
        )
    }

    /** When the previous main process ended, if Android recorded it. */
    private suspend fun lastProcessEnd(): Long? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return withContext(Dispatchers.IO) {
            try {
                context.getSystemService(ActivityManager::class.java)
                    .getHistoricalProcessExitReasons(null, 0, 5)
                    .firstOrNull { it.processName == context.packageName }
                    ?.timestamp
            } catch (_: RuntimeException) {
                null
            }
        }
    }

    override suspend fun save(state: MachineState) {
        val boot = bootCount()
        val current = store.safeData().first()
        val unchanged = current[SESSION] == state.sessionId && current[LAST_ID] == state.lastId &&
            current[HANDLED] == state.handled && current[DECLINED] == state.declined &&
            current[ANSWERED] == state.answered && current[BOOT_ID] == boot
        if (unchanged) return
        try {
            store.edit {
                it[SESSION] = state.sessionId
                it[LAST_ID] = state.lastId
                it[HANDLED] = state.handled
                it[DECLINED] = state.declined
                it[ANSWERED] = state.answered
                it[BOOT_ID] = boot
            }
        } catch (_: IOException) {
            // Losing this only means the user may be asked once more after a process restart.
        }
    }

    private companion object {
        val SESSION = longPreferencesKey("session")
        val LAST_ID = longPreferencesKey("last_id")
        val HANDLED = booleanPreferencesKey("handled")
        val DECLINED = booleanPreferencesKey("declined")
        val ANSWERED = booleanPreferencesKey("answered")
        val BOOT_ID = intPreferencesKey("boot")
    }
}
