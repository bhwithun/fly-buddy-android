package com.brian.flybuddy.work

import android.content.Context
import com.brian.flybuddy.data.AppStorage
import com.brian.flybuddy.data.FlightLookup
import com.brian.flybuddy.data.FlyBuddyApi
import com.brian.flybuddy.data.PublishedWatch
import com.brian.flybuddy.data.StoredTrip
import com.brian.flybuddy.data.WatchFetch
import com.brian.flybuddy.data.toScheduleSnapshot
import com.brian.flybuddy.data.toWidgetFlight
import com.brian.flybuddy.domain.TripMode
import com.brian.flybuddy.domain.cleanIdent
import com.brian.flybuddy.domain.isNewerUpdatedAt
import com.brian.flybuddy.domain.normalizeBuffer
import com.brian.flybuddy.domain.normalizeEarly
import com.brian.flybuddy.domain.scheduleChange
import com.brian.flybuddy.domain.storedValue
import com.brian.flybuddy.domain.tripMode
import com.brian.flybuddy.domain.watchLeaveUnix
import com.brian.flybuddy.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pulls the published watch. A rejected token, a missing route, or a failed
 * flight fetch keeps the current trip and widget.
 */
object WatchSync {
    private val mutex = Mutex()
    private val api = FlyBuddyApi()

    suspend fun sync(context: Context) {
        val app = context.applicationContext
        mutex.withLock {
            try {
                syncLocked(app)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Leave the stored trip and widget alone.
            }
            // A missed binder push is corrected the next time this runs.
            try {
                WidgetUpdater.updateAll(app)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun syncLocked(app: Context) {
        val storage = AppStorage(app)
        val token = storage.pairToken()
        when (val fetched = api.fetchWatch(token)) {
            WatchFetch.Keep -> ReminderScheduler.restore(app)
            is WatchFetch.Ok -> applyWatch(app, storage, fetched.watch)
        }
    }

    private suspend fun applyWatch(app: Context, storage: AppStorage, watch: PublishedWatch?) {
        if (watch == null) {
            ReminderScheduler.restore(app)
            return
        }
        if (!isNewerUpdatedAt(watch.updatedAt, storage.readAppliedUpdatedAt())) {
            ReminderScheduler.restore(app)
            return
        }
        if (watch.cleared) {
            clearWatch(app, storage, watch.updatedAt)
            return
        }
        val ident = cleanIdent(watch.ident)
        if (ident.length < 2) return
        val mode = tripMode(watch.mode)
        val pickup = normalizeBuffer(watch.bufferMinutes)
        val dropoff = normalizeEarly(watch.earlyMinutes)
        storage.saveTrip(
            storedTrip(
                ident = ident,
                legId = watch.legId,
                mode = mode,
                address = watch.address,
                pickup = pickup,
                dropoff = dropoff,
            ),
        )
        val lookup = try {
            api.lookupFlight(ident, watch.legId.ifBlank { null }, fresh = false)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return
        }
        if (lookup !is FlightLookup.FlightFound) return
        val flight = lookup.flight
        val legId = watch.legId.ifBlank { flight.legId }
        storage.saveTrip(
            storedTrip(
                ident = ident,
                legId = legId,
                mode = mode,
                address = watch.address,
                pickup = pickup,
                dropoff = dropoff,
            ),
        )
        val airport = if (mode == TripMode.Dropoff) flight.origin else flight.destination
        val address = watch.address.trim()
        val driveSeconds = if (address.length >= 3 && airport.lat != null && airport.lon != null) {
            try {
                api.estimateDrive(address, airport.lat, airport.lon).durationSeconds
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val next = flight.toScheduleSnapshot()
        val previous = storage.readScheduleBaseline()
        val key = scheduleChange(previous, next)
        val sameTrip = previous != null && previous.ident == next.ident && previous.legId == next.legId
        var holdApplied = false
        if (key != null && key != storage.readChangeKey()) {
            if (FlightNotifier.postScheduleChange(app, next.ident)) {
                storage.saveChangeKey(key)
            } else {
                holdApplied = true
            }
        } else if (!sameTrip) {
            storage.clearScheduleBaseline()
        }
        if (!holdApplied) storage.saveScheduleBaseline(next)
        storage.saveWidgetFlight(flight.toWidgetFlight())
        val leaveUnix = watchLeaveUnix(
            mode = mode,
            status = flight.status,
            departure = flight.departure,
            arrival = flight.arrival,
            driveSeconds = driveSeconds,
            bufferMinutes = pickup,
            earlyMinutes = dropoff,
        )
        ReminderScheduler.apply(app, leaveUnix)
        if (!holdApplied) storage.setAppliedUpdatedAt(watch.updatedAt)
    }

    private suspend fun clearWatch(app: Context, storage: AppStorage, updatedAt: String) {
        val existing = storage.readTrip()
        storage.saveTrip(existing.copy(ident = "", legId = ""))
        storage.clearWidgetFlight()
        storage.clearScheduleBaseline()
        ReminderScheduler.clear(app)
        storage.setAppliedUpdatedAt(updatedAt)
    }

    private fun storedTrip(
        ident: String,
        legId: String,
        mode: TripMode,
        address: String,
        pickup: Int,
        dropoff: Int,
    ): StoredTrip = StoredTrip(
        ident = ident,
        legId = legId,
        mode = mode.storedValue(),
        address = address,
        bufferMinutes = if (mode == TripMode.Dropoff) dropoff else pickup,
        pickupBuffer = pickup,
        dropoffBuffer = dropoff,
    )
}
