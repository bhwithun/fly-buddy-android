package com.brian.flybuddy.data

import com.brian.flybuddy.domain.ScheduleSnapshot
import com.brian.flybuddy.domain.TimeSet
import com.brian.flybuddy.domain.WidgetFlight
import com.brian.flybuddy.domain.expectedInstant

data class AirportStop(
    val code: String,
    val name: String,
    val location: String,
    val lat: Double?,
    val lon: Double?,
    val terminal: String?,
    val terminalName: String?,
    val gate: String?,
    val timeZone: String?,
)

data class FlightSnapshot(
    val ident: String,
    val legId: String,
    val status: String,
    val statusLabel: String,
    val origin: AirportStop,
    val destination: AirportStop,
    val departure: TimeSet,
    val arrival: TimeSet,
)

data class FlightChoice(
    val id: String,
    val ident: String,
    val originCode: String,
    val originCity: String,
    val destinationCode: String,
    val destinationCity: String,
    val departure: Long?,
    val departureZone: String?,
    val status: String,
    val statusLabel: String,
)

data class DriveEstimate(
    val label: String,
    val durationSeconds: Long,
    val distanceMeters: Double,
)

fun FlightSnapshot.toScheduleSnapshot(): ScheduleSnapshot = ScheduleSnapshot(
    ident = ident,
    legId = legId,
    status = status,
    originTerminal = origin.terminal,
    originTerminalName = origin.terminalName,
    originGate = origin.gate,
    destinationTerminal = destination.terminal,
    destinationTerminalName = destination.terminalName,
    destinationGate = destination.gate,
    departureExpected = expectedInstant(departure),
    arrivalExpected = expectedInstant(arrival),
)

fun FlightSnapshot.toWidgetFlight(): WidgetFlight = WidgetFlight(
    ident = ident,
    departure = departure,
    arrival = arrival,
    originZone = origin.timeZone,
    destinationZone = destination.timeZone,
    originCode = origin.code,
    destinationCode = destination.code,
    terminal = destination.terminal,
    terminalName = destination.terminalName,
    gate = destination.gate,
)

sealed class FlightLookup {
    data class FlightFound(val flight: FlightSnapshot) : FlightLookup()
    data class Choices(val ident: String, val choices: List<FlightChoice>) : FlightLookup()
}
