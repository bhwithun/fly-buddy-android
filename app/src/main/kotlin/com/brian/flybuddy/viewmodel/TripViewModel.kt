package com.brian.flybuddy.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.brian.flybuddy.data.AppStorage
import com.brian.flybuddy.data.DriveEstimate
import com.brian.flybuddy.data.FlightChoice
import com.brian.flybuddy.data.FlightLookup
import com.brian.flybuddy.data.FlightSnapshot
import com.brian.flybuddy.data.FlyBuddyApi
import com.brian.flybuddy.data.StoredTrip
import com.brian.flybuddy.data.pairingUrl
import com.brian.flybuddy.data.toWidgetFlight
import com.brian.flybuddy.domain.DEFAULT_EARLY_MINUTES
import com.brian.flybuddy.domain.ReleaseOffer
import com.brian.flybuddy.domain.DEFAULT_MEET_MINUTES
import com.brian.flybuddy.domain.TripMode
import com.brian.flybuddy.domain.cleanIdent
import com.brian.flybuddy.domain.normalizeBuffer
import com.brian.flybuddy.domain.normalizeEarly
import com.brian.flybuddy.domain.storedValue
import com.brian.flybuddy.domain.tripMode
import com.brian.flybuddy.update.AppUpdate
import com.brian.flybuddy.widget.WidgetUpdater
import com.brian.flybuddy.work.ReminderScheduler
import com.brian.flybuddy.work.WatchScheduler
import com.brian.flybuddy.work.WatchSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class TripUiState(
    val identInput: String = "",
    val savedIdent: String = "",
    val legId: String = "",
    val mode: TripMode = TripMode.Pickup,
    val address: String = "",
    val pickupBuffer: Int = DEFAULT_MEET_MINUTES,
    val dropoffBuffer: Int = DEFAULT_EARLY_MINUTES,
    val flight: FlightSnapshot? = null,
    val choices: List<FlightChoice> = emptyList(),
    val choiceIdent: String = "",
    val drive: DriveEstimate? = null,
    val nowUnix: Long = System.currentTimeMillis() / 1000L,
    val storageReady: Boolean = false,
    val flightLoading: Boolean = false,
    val driveLoading: Boolean = false,
    val flightError: String? = null,
    val driveError: String? = null,
    val pairingUrl: String = "",
    val updateOffer: ReleaseOffer? = null,
) {
    val bufferMinutes: Int
        get() = if (mode == TripMode.Dropoff) dropoffBuffer else pickupBuffer

    val showEmpty: Boolean
        get() = storageReady &&
            !flightLoading &&
            flight == null &&
            choices.isEmpty() &&
            flightError == null
}

class TripViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = AppStorage(application)
    private val api = FlyBuddyApi()

    private val _uiState = MutableStateFlow(TripUiState())
    val uiState: StateFlow<TripUiState> = _uiState.asStateFlow()

    private val persistMutex = Mutex()
    private val widgetMutex = Mutex()
    private var lookupJob: Job? = null
    private var lookupGeneration = 0
    private var driveJob: Job? = null
    private var addressJob: Job? = null
    private var driveKey: String? = null
    private var visibleJob: Job? = null
    private var shownKey: String? = null

    /** Poll the published watch, then reload the form when storage changed. */
    fun onAppVisible() {
        viewModelScope.launch {
            val offer = AppUpdate.refresh(getApplication())
            _uiState.update { it.copy(updateOffer = offer) }
        }
        visibleJob?.cancel()
        lookupJob?.cancel()
        lookupGeneration++
        visibleJob = viewModelScope.launch {
            WatchScheduler.ensure(getApplication())
            WatchSync.sync(getApplication())
            WidgetUpdater.updateAll(getApplication())
            val stored = storage.readTrip()
            val key = tripKey(stored)
            val url = pairingUrl(storage.pairToken())
            if (_uiState.value.storageReady && key == shownKey) {
                _uiState.update { it.copy(pairingUrl = url) }
                if (stored.ident.length >= 2 && (_uiState.value.flightLoading || _uiState.value.flight == null && _uiState.value.choices.isEmpty() && _uiState.value.flightError == null)) {
                    launchLookup(
                        ident = stored.ident,
                        legId = stored.legId.ifBlank { null },
                        fresh = false,
                        keepFlightOnError = _uiState.value.flight != null,
                    )
                }
                return@launch
            }
            shownKey = key
            val mode = tripMode(stored.mode)
            _uiState.update {
                it.copy(
                    storageReady = true,
                    identInput = stored.ident,
                    savedIdent = stored.ident,
                    legId = stored.legId,
                    mode = mode,
                    address = stored.address,
                    pickupBuffer = normalizeBuffer(stored.pickupBuffer),
                    dropoffBuffer = normalizeEarly(stored.dropoffBuffer),
                    pairingUrl = url,
                    nowUnix = System.currentTimeMillis() / 1000L,
                    flight = null,
                    choices = emptyList(),
                    choiceIdent = "",
                    flightError = null,
                    flightLoading = stored.ident.length >= 2,
                    drive = null,
                    driveError = null,
                    driveLoading = false,
                )
            }
            driveKey = null
            if (stored.ident.length >= 2) {
                launchLookup(
                    ident = stored.ident,
                    legId = stored.legId.ifBlank { null },
                    fresh = false,
                    keepFlightOnError = false,
                )
            }
        }
    }

    fun onIdentChange(value: String) {
        _uiState.update { it.copy(identInput = value) }
    }

    fun search() {
        val ident = cleanIdent(_uiState.value.identInput)
        if (ident.length < 2) {
            _uiState.update {
                it.copy(identInput = ident, flightError = "Enter a flight number, like WN4546.")
            }
            return
        }
        clearDrive()
        _uiState.update {
            it.copy(
                identInput = ident,
                savedIdent = ident,
                legId = "",
                flight = null,
                choices = emptyList(),
                choiceIdent = "",
                flightError = null,
                flightLoading = true,
            )
        }
        launchLookup(ident, legId = null, fresh = true, keepFlightOnError = false)
    }

    fun refresh() {
        val state = _uiState.value
        val ident = state.savedIdent.ifBlank { state.flight?.ident.orEmpty() }
        if (ident.length < 2 || state.flightLoading) return
        val legId = state.legId.ifBlank { state.flight?.legId }
        launchLookup(ident, legId?.ifBlank { null }, fresh = false, keepFlightOnError = true)
    }

    fun chooseLeg(id: String) {
        if (id.isBlank() || _uiState.value.flightLoading) return
        val ident = _uiState.value.savedIdent.ifBlank { _uiState.value.choiceIdent }
        if (ident.length < 2) return
        clearDrive()
        _uiState.update {
            it.copy(
                legId = id,
                choices = emptyList(),
                flight = null,
                flightError = null,
                flightLoading = true,
            )
        }
        launchLookup(ident, id, fresh = false, keepFlightOnError = false)
    }

    fun onMode(mode: TripMode) {
        if (mode == _uiState.value.mode) return
        _uiState.update { it.copy(mode = mode) }
        viewModelScope.launch { persist() }
        loadDrive()
    }

    fun onBuffer(minutes: Int) {
        _uiState.update { state ->
            if (state.mode == TripMode.Dropoff) {
                state.copy(dropoffBuffer = normalizeEarly(minutes))
            } else {
                state.copy(pickupBuffer = normalizeBuffer(minutes))
            }
        }
        viewModelScope.launch { persist() }
    }

    fun onAddressChange(value: String) {
        _uiState.update { it.copy(address = value) }
        addressJob?.cancel()
        addressJob = viewModelScope.launch {
            delay(400)
            persist()
            loadDrive()
        }
    }

    fun tick() {
        _uiState.update { it.copy(nowUnix = System.currentTimeMillis() / 1000L) }
    }

    fun clearTrip() {
        lookupJob?.cancel()
        lookupGeneration++
        addressJob?.cancel()
        clearDrive()
        _uiState.update {
            it.copy(
                identInput = "",
                savedIdent = "",
                legId = "",
                flight = null,
                choices = emptyList(),
                choiceIdent = "",
                flightError = null,
                flightLoading = false,
            )
        }
        viewModelScope.launch {
            persist()
            widgetMutex.withLock {
                storage.clearWidgetFlight()
                storage.clearScheduleBaseline()
                WidgetUpdater.updateAll(getApplication())
            }
            ReminderScheduler.clear(getApplication())
        }
    }

    private fun launchLookup(
        ident: String,
        legId: String?,
        fresh: Boolean,
        keepFlightOnError: Boolean,
    ) {
        lookupJob?.cancel()
        val generation = ++lookupGeneration
        lookupJob = viewModelScope.launch {
            persist()
            _uiState.update { it.copy(flightLoading = true, flightError = null) }
            try {
                val result = api.lookupFlight(ident, legId?.takeIf { it.isNotBlank() }, fresh)
                if (generation != lookupGeneration) return@launch
                when (result) {
                    is FlightLookup.Choices -> {
                        clearDrive()
                        _uiState.update {
                            it.copy(
                                flightLoading = false,
                                flight = null,
                                choices = result.choices,
                                choiceIdent = result.ident.ifBlank { ident },
                                legId = "",
                                flightError = null,
                            )
                        }
                        persist()
                    }
                    is FlightLookup.FlightFound -> {
                        _uiState.update {
                            it.copy(
                                flightLoading = false,
                                flight = result.flight,
                                choices = emptyList(),
                                choiceIdent = "",
                                legId = result.flight.legId,
                                flightError = null,
                            )
                        }
                        persist()
                        loadDrive()
                        try {
                            publishWidget(result.flight, generation)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            // The lookup already succeeded. A widget write must not blank it.
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != lookupGeneration) return@launch
                _uiState.update {
                    it.copy(
                        flightLoading = false,
                        flightError = error.message ?: "Couldn't look up that flight.",
                        flight = if (keepFlightOnError) it.flight else null,
                        choices = if (keepFlightOnError) it.choices else emptyList(),
                    )
                }
            }
        }
    }

    private fun loadDrive() {
        val state = _uiState.value
        val flight = state.flight
        val address = state.address.trim()
        if (flight == null || address.length < 3) {
            clearDrive()
            return
        }
        val airport = if (state.mode == TripMode.Dropoff) flight.origin else flight.destination
        val lat = airport.lat
        val lon = airport.lon
        if (lat == null || lon == null) {
            driveJob?.cancel()
            driveKey = null
            _uiState.update {
                it.copy(
                    drive = null,
                    driveLoading = false,
                    driveError = "This airport doesn't have a map location yet, so I can't estimate the drive.",
                )
            }
            return
        }
        val key = "${state.mode.name}|$address|$lat|$lon"
        if (key == driveKey && (state.drive != null || state.driveLoading)) return
        val keepDrive = key == driveKey && state.drive != null
        driveKey = key
        driveJob?.cancel()
        _uiState.update {
            it.copy(
                driveLoading = true,
                driveError = null,
                drive = if (keepDrive) it.drive else null,
            )
        }
        driveJob = viewModelScope.launch {
            try {
                val drive = api.estimateDrive(address, lat, lon)
                if (driveKey != key) return@launch
                _uiState.update { it.copy(drive = drive, driveLoading = false, driveError = null) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (driveKey != key) return@launch
                _uiState.update {
                    it.copy(
                        drive = null,
                        driveLoading = false,
                        driveError = error.message ?: "Couldn't estimate the drive.",
                    )
                }
            }
        }
    }

    private fun clearDrive() {
        driveJob?.cancel()
        driveKey = null
        _uiState.update { it.copy(drive = null, driveLoading = false, driveError = null) }
    }

    private suspend fun publishWidget(flight: FlightSnapshot, generation: Int) {
        widgetMutex.withLock {
            if (generation != lookupGeneration) return@withLock
            storage.saveWidgetFlight(flight.toWidgetFlight())
            if (generation != lookupGeneration) return@withLock
            WidgetUpdater.updateAll(getApplication())
        }
    }

    private suspend fun persist() {
        persistMutex.withLock {
            val state = _uiState.value
            val trip = StoredTrip(
                ident = state.savedIdent,
                legId = state.legId,
                mode = state.mode.storedValue(),
                address = state.address,
                bufferMinutes = state.bufferMinutes,
                pickupBuffer = state.pickupBuffer,
                dropoffBuffer = state.dropoffBuffer,
            )
            storage.saveTrip(trip)
            shownKey = tripKey(trip)
        }
    }

    private fun tripKey(trip: StoredTrip): String =
        listOf(
            trip.ident,
            trip.legId,
            trip.mode,
            trip.address,
            trip.pickupBuffer.toString(),
            trip.dropoffBuffer.toString(),
        ).joinToString("\u0000")
}
