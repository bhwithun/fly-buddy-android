package com.brian.flybuddy.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.brian.flybuddy.domain.ScheduleSnapshot
import com.brian.flybuddy.domain.TimeSet
import com.brian.flybuddy.domain.WidgetFlight
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.flow.first

/**
 * Thin DataStore wrapper. The saved trip is one flight, one leg, one mode,
 * the starting address, and both buffers. The pairing token is created once.
 */
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_prefs")

data class StoredTrip(
    val ident: String,
    val legId: String,
    val mode: String,
    val address: String,
    val bufferMinutes: Int,
    val pickupBuffer: Int = 0,
    val dropoffBuffer: Int = 0,
)

class AppStorage(private val context: Context) {

    object Keys {
        val IDENT = stringPreferencesKey("trip_ident")
        val LEG_ID = stringPreferencesKey("trip_leg_id")
        val MODE = stringPreferencesKey("trip_mode")
        val ADDRESS = stringPreferencesKey("trip_address")
        val BUFFER = intPreferencesKey("trip_buffer")
        val PICKUP_BUFFER = intPreferencesKey("trip_pickup_buffer")
        val DROPOFF_BUFFER = intPreferencesKey("trip_dropoff_buffer")
        val PAIR_TOKEN = stringPreferencesKey("pair_token")
        val APPLIED_UPDATED_AT = stringPreferencesKey("watch_applied_at")
        val EXACT_ALARM_ASKED = booleanPreferencesKey("exact_alarm_asked")
        val BASELINE_PRESENT = booleanPreferencesKey("baseline_present")
        val BASELINE_IDENT = stringPreferencesKey("baseline_ident")
        val BASELINE_LEG = stringPreferencesKey("baseline_leg")
        val BASELINE_STATUS = stringPreferencesKey("baseline_status")
        val BASELINE_ORIGIN_TERMINAL = stringPreferencesKey("baseline_origin_terminal")
        val BASELINE_ORIGIN_TERMINAL_NAME = stringPreferencesKey("baseline_origin_terminal_name")
        val BASELINE_ORIGIN_GATE = stringPreferencesKey("baseline_origin_gate")
        val BASELINE_DEST_TERMINAL = stringPreferencesKey("baseline_dest_terminal")
        val BASELINE_DEST_TERMINAL_NAME = stringPreferencesKey("baseline_dest_terminal_name")
        val BASELINE_DEST_GATE = stringPreferencesKey("baseline_dest_gate")
        val BASELINE_DEP_EXPECTED = longPreferencesKey("baseline_dep_expected")
        val BASELINE_ARR_EXPECTED = longPreferencesKey("baseline_arr_expected")
        val CHANGE_KEY = stringPreferencesKey("schedule_change_key")
        val LEAVE_AT = longPreferencesKey("leave_at_unix")
        val LEAVE_NOTIFIED = longPreferencesKey("leave_notified_unix")

        val WIDGET_PRESENT = booleanPreferencesKey("widget_present")
        val WIDGET_IDENT = stringPreferencesKey("widget_ident")
        val WIDGET_DEP_SCHEDULED = longPreferencesKey("widget_dep_scheduled")
        val WIDGET_DEP_ESTIMATED = longPreferencesKey("widget_dep_estimated")
        val WIDGET_DEP_ACTUAL = longPreferencesKey("widget_dep_actual")
        val WIDGET_ARR_SCHEDULED = longPreferencesKey("widget_arr_scheduled")
        val WIDGET_ARR_ESTIMATED = longPreferencesKey("widget_arr_estimated")
        val WIDGET_ARR_ACTUAL = longPreferencesKey("widget_arr_actual")
        val WIDGET_ORIGIN_ZONE = stringPreferencesKey("widget_origin_zone")
        val WIDGET_DEST_ZONE = stringPreferencesKey("widget_dest_zone")
        val WIDGET_ORIGIN_CODE = stringPreferencesKey("widget_origin_code")
        val WIDGET_DEST_CODE = stringPreferencesKey("widget_dest_code")
        val WIDGET_TERMINAL = stringPreferencesKey("widget_terminal")
        val WIDGET_TERMINAL_NAME = stringPreferencesKey("widget_terminal_name")
        val WIDGET_GATE = stringPreferencesKey("widget_gate")
    }

    suspend fun readTrip(): StoredTrip {
        val prefs = context.dataStore.data.first()
        val mode = prefs[Keys.MODE] ?: "pickup"
        val legacy = prefs[Keys.BUFFER] ?: 0
        val pickup = prefs[Keys.PICKUP_BUFFER] ?: if (mode != "dropoff") legacy else 0
        val dropoff = prefs[Keys.DROPOFF_BUFFER] ?: if (mode == "dropoff") legacy else 0
        return StoredTrip(
            ident = prefs[Keys.IDENT].orEmpty(),
            legId = prefs[Keys.LEG_ID].orEmpty(),
            mode = mode,
            address = prefs[Keys.ADDRESS].orEmpty(),
            bufferMinutes = prefs[Keys.BUFFER] ?: legacy,
            pickupBuffer = pickup,
            dropoffBuffer = dropoff,
        )
    }

    suspend fun saveTrip(trip: StoredTrip) {
        context.dataStore.edit { prefs ->
            prefs[Keys.IDENT] = trip.ident
            prefs[Keys.LEG_ID] = trip.legId
            prefs[Keys.MODE] = trip.mode
            prefs[Keys.ADDRESS] = trip.address
            prefs[Keys.BUFFER] = trip.bufferMinutes
            prefs[Keys.PICKUP_BUFFER] = trip.pickupBuffer
            prefs[Keys.DROPOFF_BUFFER] = trip.dropoffBuffer
        }
    }

    /** One token for the life of the install. A rejected token is not replaced. */
    suspend fun pairToken(): String {
        val existing = context.dataStore.data.first()[Keys.PAIR_TOKEN]
        if (!existing.isNullOrBlank()) return existing
        val created = newPairToken()
        var saved = created
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.PAIR_TOKEN]
            if (current.isNullOrBlank()) {
                prefs[Keys.PAIR_TOKEN] = created
            } else {
                saved = current
            }
        }
        return saved
    }

    suspend fun readAppliedUpdatedAt(): String =
        context.dataStore.data.first()[Keys.APPLIED_UPDATED_AT].orEmpty()

    suspend fun setAppliedUpdatedAt(value: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPLIED_UPDATED_AT] = value
        }
    }

    suspend fun wasExactAlarmAsked(): Boolean =
        context.dataStore.data.first()[Keys.EXACT_ALARM_ASKED] == true

    suspend fun markExactAlarmAsked() {
        context.dataStore.edit { prefs ->
            prefs[Keys.EXACT_ALARM_ASKED] = true
        }
    }

    suspend fun readScheduleBaseline(): ScheduleSnapshot? {
        val prefs = context.dataStore.data.first()
        if (prefs[Keys.BASELINE_PRESENT] != true) return null
        return ScheduleSnapshot(
            ident = prefs[Keys.BASELINE_IDENT].orEmpty(),
            legId = prefs[Keys.BASELINE_LEG].orEmpty(),
            status = prefs[Keys.BASELINE_STATUS].orEmpty(),
            originTerminal = prefs[Keys.BASELINE_ORIGIN_TERMINAL].blankToNull(),
            originTerminalName = prefs[Keys.BASELINE_ORIGIN_TERMINAL_NAME].blankToNull(),
            originGate = prefs[Keys.BASELINE_ORIGIN_GATE].blankToNull(),
            destinationTerminal = prefs[Keys.BASELINE_DEST_TERMINAL].blankToNull(),
            destinationTerminalName = prefs[Keys.BASELINE_DEST_TERMINAL_NAME].blankToNull(),
            destinationGate = prefs[Keys.BASELINE_DEST_GATE].blankToNull(),
            departureExpected = prefs[Keys.BASELINE_DEP_EXPECTED],
            arrivalExpected = prefs[Keys.BASELINE_ARR_EXPECTED],
        )
    }

    suspend fun saveScheduleBaseline(snapshot: ScheduleSnapshot) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BASELINE_PRESENT] = true
            prefs[Keys.BASELINE_IDENT] = snapshot.ident
            prefs[Keys.BASELINE_LEG] = snapshot.legId
            prefs[Keys.BASELINE_STATUS] = snapshot.status
            prefs.putText(Keys.BASELINE_ORIGIN_TERMINAL, snapshot.originTerminal)
            prefs.putText(Keys.BASELINE_ORIGIN_TERMINAL_NAME, snapshot.originTerminalName)
            prefs.putText(Keys.BASELINE_ORIGIN_GATE, snapshot.originGate)
            prefs.putText(Keys.BASELINE_DEST_TERMINAL, snapshot.destinationTerminal)
            prefs.putText(Keys.BASELINE_DEST_TERMINAL_NAME, snapshot.destinationTerminalName)
            prefs.putText(Keys.BASELINE_DEST_GATE, snapshot.destinationGate)
            prefs.putLong(Keys.BASELINE_DEP_EXPECTED, snapshot.departureExpected)
            prefs.putLong(Keys.BASELINE_ARR_EXPECTED, snapshot.arrivalExpected)
        }
    }

    suspend fun clearScheduleBaseline() {
        context.dataStore.edit { prefs ->
            prefs[Keys.BASELINE_PRESENT] = false
            prefs.remove(Keys.BASELINE_IDENT)
            prefs.remove(Keys.BASELINE_LEG)
            prefs.remove(Keys.BASELINE_STATUS)
            prefs.remove(Keys.BASELINE_ORIGIN_TERMINAL)
            prefs.remove(Keys.BASELINE_ORIGIN_TERMINAL_NAME)
            prefs.remove(Keys.BASELINE_ORIGIN_GATE)
            prefs.remove(Keys.BASELINE_DEST_TERMINAL)
            prefs.remove(Keys.BASELINE_DEST_TERMINAL_NAME)
            prefs.remove(Keys.BASELINE_DEST_GATE)
            prefs.remove(Keys.BASELINE_DEP_EXPECTED)
            prefs.remove(Keys.BASELINE_ARR_EXPECTED)
            prefs.remove(Keys.CHANGE_KEY)
        }
    }

    suspend fun readChangeKey(): String =
        context.dataStore.data.first()[Keys.CHANGE_KEY].orEmpty()

    suspend fun saveChangeKey(key: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CHANGE_KEY] = key
        }
    }

    suspend fun readLeaveAt(): Long? = context.dataStore.data.first()[Keys.LEAVE_AT]

    suspend fun readLeaveNotified(): Long? = context.dataStore.data.first()[Keys.LEAVE_NOTIFIED]

    suspend fun saveLeaveAt(unix: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LEAVE_AT] = unix
        }
    }

    suspend fun saveLeaveNotified(unix: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LEAVE_NOTIFIED] = unix
        }
    }

    suspend fun clearLeaveAt() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.LEAVE_AT)
        }
    }

    suspend fun clearLeavePlan() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.LEAVE_AT)
            prefs.remove(Keys.LEAVE_NOTIFIED)
        }
    }

    suspend fun readWidgetFlight(): WidgetFlight? {
        val prefs = context.dataStore.data.first()
        if (prefs[Keys.WIDGET_PRESENT] != true) return null
        val ident = prefs[Keys.WIDGET_IDENT].orEmpty()
        if (ident.isBlank()) return null
        return WidgetFlight(
            ident = ident,
            departure = TimeSet(
                scheduled = prefs[Keys.WIDGET_DEP_SCHEDULED],
                estimated = prefs[Keys.WIDGET_DEP_ESTIMATED],
                actual = prefs[Keys.WIDGET_DEP_ACTUAL],
            ),
            arrival = TimeSet(
                scheduled = prefs[Keys.WIDGET_ARR_SCHEDULED],
                estimated = prefs[Keys.WIDGET_ARR_ESTIMATED],
                actual = prefs[Keys.WIDGET_ARR_ACTUAL],
            ),
            originZone = prefs[Keys.WIDGET_ORIGIN_ZONE].blankToNull(),
            destinationZone = prefs[Keys.WIDGET_DEST_ZONE].blankToNull(),
            originCode = prefs[Keys.WIDGET_ORIGIN_CODE].orEmpty(),
            destinationCode = prefs[Keys.WIDGET_DEST_CODE].orEmpty(),
            terminal = prefs[Keys.WIDGET_TERMINAL].blankToNull(),
            terminalName = prefs[Keys.WIDGET_TERMINAL_NAME].blankToNull(),
            gate = prefs[Keys.WIDGET_GATE].blankToNull(),
        )
    }

    suspend fun saveWidgetFlight(flight: WidgetFlight) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WIDGET_PRESENT] = true
            prefs[Keys.WIDGET_IDENT] = flight.ident
            prefs.putLong(Keys.WIDGET_DEP_SCHEDULED, flight.departure.scheduled)
            prefs.putLong(Keys.WIDGET_DEP_ESTIMATED, flight.departure.estimated)
            prefs.putLong(Keys.WIDGET_DEP_ACTUAL, flight.departure.actual)
            prefs.putLong(Keys.WIDGET_ARR_SCHEDULED, flight.arrival.scheduled)
            prefs.putLong(Keys.WIDGET_ARR_ESTIMATED, flight.arrival.estimated)
            prefs.putLong(Keys.WIDGET_ARR_ACTUAL, flight.arrival.actual)
            prefs.putText(Keys.WIDGET_ORIGIN_ZONE, flight.originZone)
            prefs.putText(Keys.WIDGET_DEST_ZONE, flight.destinationZone)
            prefs.putText(Keys.WIDGET_ORIGIN_CODE, flight.originCode)
            prefs.putText(Keys.WIDGET_DEST_CODE, flight.destinationCode)
            prefs.putText(Keys.WIDGET_TERMINAL, flight.terminal)
            prefs.putText(Keys.WIDGET_TERMINAL_NAME, flight.terminalName)
            prefs.putText(Keys.WIDGET_GATE, flight.gate)
        }
    }

    suspend fun clearWidgetFlight() {
        context.dataStore.edit { prefs ->
            prefs[Keys.WIDGET_PRESENT] = false
            prefs.remove(Keys.WIDGET_IDENT)
            prefs.remove(Keys.WIDGET_DEP_SCHEDULED)
            prefs.remove(Keys.WIDGET_DEP_ESTIMATED)
            prefs.remove(Keys.WIDGET_DEP_ACTUAL)
            prefs.remove(Keys.WIDGET_ARR_SCHEDULED)
            prefs.remove(Keys.WIDGET_ARR_ESTIMATED)
            prefs.remove(Keys.WIDGET_ARR_ACTUAL)
            prefs.remove(Keys.WIDGET_ORIGIN_ZONE)
            prefs.remove(Keys.WIDGET_DEST_ZONE)
            prefs.remove(Keys.WIDGET_ORIGIN_CODE)
            prefs.remove(Keys.WIDGET_DEST_CODE)
            prefs.remove(Keys.WIDGET_TERMINAL)
            prefs.remove(Keys.WIDGET_TERMINAL_NAME)
            prefs.remove(Keys.WIDGET_GATE)
        }
    }
}

private fun String?.blankToNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

private fun newPairToken(): String {
    val bytes = ByteArray(32)
    SecureRandom().nextBytes(bytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

private fun androidx.datastore.preferences.core.MutablePreferences.putLong(
    key: androidx.datastore.preferences.core.Preferences.Key<Long>,
    value: Long?,
) {
    if (value == null) remove(key) else set(key, value)
}

private fun androidx.datastore.preferences.core.MutablePreferences.putText(
    key: androidx.datastore.preferences.core.Preferences.Key<String>,
    value: String?,
) {
    val text = value?.trim().orEmpty()
    if (text.isEmpty()) remove(key) else set(key, text)
}
