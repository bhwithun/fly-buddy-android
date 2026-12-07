package com.brian.flybuddy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.app.Activity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.viewmodel.compose.viewModel
import com.brian.flybuddy.data.DriveEstimate
import com.brian.flybuddy.data.FlightChoice
import com.brian.flybuddy.data.FlightSnapshot
import com.brian.flybuddy.domain.EARLY_BUFFERS
import com.brian.flybuddy.domain.MEET_BUFFERS
import com.brian.flybuddy.domain.TripMode
import com.brian.flybuddy.domain.arrivalInstant
import com.brian.flybuddy.domain.departureInstant
import com.brian.flybuddy.domain.dropoffBlocked
import com.brian.flybuddy.domain.formatClock
import com.brian.flybuddy.domain.formatLead
import com.brian.flybuddy.domain.formatMiles
import com.brian.flybuddy.domain.formatSpan
import com.brian.flybuddy.domain.planDropoff
import com.brian.flybuddy.domain.planLeave
import com.brian.flybuddy.domain.timeZoneName
import androidx.lifecycle.LifecycleEventObserver
import com.brian.flybuddy.domain.ReleaseOffer
import com.brian.flybuddy.update.AppUpdate
import com.brian.flybuddy.util.IntentUtils
import com.brian.flybuddy.viewmodel.TripUiState
import com.brian.flybuddy.viewmodel.TripViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripScreen(
    modifier: Modifier = Modifier,
    viewModel: TripViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) viewModel.onAppVisible()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.tick()
            delay(30_000)
        }
    }
    TripContent(
        state = state,
        onIdentChange = viewModel::onIdentChange,
        onSearch = viewModel::search,
        onRefresh = viewModel::refresh,
        onMode = viewModel::onMode,
        onBuffer = viewModel::onBuffer,
        onAddressChange = viewModel::onAddressChange,
        onChooseLeg = viewModel::chooseLeg,
        onClear = viewModel::clearTrip,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripContent(
    state: TripUiState,
    onIdentChange: (String) -> Unit,
    onSearch: () -> Unit,
    onRefresh: () -> Unit,
    onMode: (TripMode) -> Unit,
    onBuffer: (Int) -> Unit,
    onAddressChange: (String) -> Unit,
    onChooseLeg: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Fly Buddy") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.updateOffer?.let { offer ->
                UpdateCard(offer)
            }
            if (!state.storageReady) {
                CircularProgressIndicator()
                Text(
                    text = "Loading your trip…",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }

            OutlinedTextField(
                value = state.identInput,
                onValueChange = onIdentChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Flight number") },
                placeholder = { Text("WN4546") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            )
            Button(
                onClick = onSearch,
                enabled = !state.flightLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.flightLoading) "Looking up…" else "Look up flight")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.mode == TripMode.Pickup,
                    onClick = { onMode(TripMode.Pickup) },
                    label = { Text("Pickup") },
                )
                FilterChip(
                    selected = state.mode == TripMode.Dropoff,
                    onClick = { onMode(TripMode.Dropoff) },
                    label = { Text("Dropoff") },
                )
            }
            Text(
                text = if (state.mode == TripMode.Dropoff) {
                    "Dropoff times the drive to catch a departure."
                } else {
                    "Pickup times the drive to meet an arrival."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = state.address,
                onValueChange = onAddressChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Starting address") },
                placeholder = { Text("123 Main St, Detroit") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )

            BufferChips(
                mode = state.mode,
                selected = state.bufferMinutes,
                onBuffer = onBuffer,
            )

            if (state.flightError != null) {
                Text(
                    text = state.flightError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            when {
                state.flightLoading && state.flight == null && state.choices.isEmpty() -> {
                    CircularProgressIndicator()
                    Text(
                        text = "Looking up the flight…",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                state.choices.isNotEmpty() -> {
                    ChoiceList(
                        ident = state.choiceIdent.ifBlank { state.savedIdent },
                        choices = state.choices,
                        enabled = !state.flightLoading,
                        onChoose = onChooseLeg,
                    )
                }
                state.flight != null -> {
                    FlightSummary(flight = state.flight, mode = state.mode)
                    LeaveSection(state = state)
                    OutlinedButton(
                        onClick = onRefresh,
                        enabled = !state.flightLoading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.flightLoading) "Refreshing…" else "Refresh")
                    }
                }
                state.showEmpty -> {
                    Text(
                        text = "No flight looked up yet.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.savedIdent.isNotBlank() || state.flight != null || state.choices.isNotEmpty()) {
                OutlinedButton(
                    onClick = onClear,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Clear trip")
                }
            }
            PairingCard(url = state.pairingUrl)
        }
    }
}

@Composable
private fun UpdateCard(offer: ReleaseOffer) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Version ${offer.versionName} is available.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = {
                    val activity = context as? Activity ?: return@TextButton
                    AppUpdate.startInstall(activity, offer)
                },
            ) {
                Text("Update")
            }
        }
    }
}

@Composable
private fun PairingCard(url: String) {
    if (url.isBlank()) return
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Pair this phone",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Open this once in the browser you use for fly-buddy.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = url, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { IntentUtils.copyText(context, url) }) {
                Text("Copy")
            }
        }
    }
}

@Composable
private fun BufferChips(
    mode: TripMode,
    selected: Int,
    onBuffer: (Int) -> Unit,
) {
    val pickup = mode == TripMode.Pickup
    Text(
        text = if (pickup) "Be at the curb after arrival" else "Arrive before departure",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val minutes = if (pickup) MEET_BUFFERS else EARLY_BUFFERS
        minutes.forEach { value ->
            FilterChip(
                selected = selected == value,
                onClick = { onBuffer(value) },
                label = { Text(if (pickup) "${value}m" else formatLead(value)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ChoiceList(
    ident: String,
    choices: List<FlightChoice>,
    enabled: Boolean,
    onChoose: (String) -> Unit,
) {
    Text(text = "Which flight?", style = MaterialTheme.typography.titleMedium)
    Text(
        text = if (choices.size > 1) {
            "$ident has more than one flight today."
        } else {
            "Tap a departure to continue."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    choices.forEach { choice ->
        val whenLabel = choice.departure?.let { departure ->
            val clock = formatClock(departure, choice.departureZone)
            val zone = timeZoneName(departure, choice.departureZone)
            if (zone.isBlank()) "Departs $clock" else "Departs $clock $zone"
        } ?: "Departure time isn't posted"
        Card(
            onClick = { onChoose(choice.id) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(text = choice.ident, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = choice.statusLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = "${choice.originCode} ${choice.originCity} → ${choice.destinationCode} ${choice.destinationCity}",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = whenLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FlightSummary(flight: FlightSnapshot, mode: TripMode) {
    val stop = if (mode == TripMode.Dropoff) flight.origin else flight.destination
    val terminalLabel = if (mode == TripMode.Dropoff) "Depart terminal" else "Arrival terminal"
    val gateLabel = if (mode == TripMode.Dropoff) "Depart gate" else "Arrival gate"
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = flight.ident,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "${flight.origin.code} → ${flight.destination.code}",
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = flight.statusLabel,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = terminalLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = stop.terminal ?: "Not posted", style = MaterialTheme.typography.titleMedium)
        if (!stop.terminalName.isNullOrBlank()) {
            Text(
                text = stop.terminalName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(text = gateLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = stop.gate ?: "Not posted", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun LeaveSection(state: TripUiState) {
    val flight = state.flight ?: return
    val description = describeLeave(state)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = "Leave by", style = MaterialTheme.typography.titleMedium)
        Text(
            text = if (state.mode == TripMode.Dropoff) {
                "A typical drive to ${flight.origin.code}, timed so you arrive before departure. This is not live traffic."
            } else {
                "A typical drive to ${flight.destination.code}, plus time for them to reach the curb. This is not live traffic."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (description.message != null) {
            Text(
                text = description.message,
                color = if (description.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (description.clock != null) {
            Text(
                text = description.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = description.clock,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (description.detail != null) {
            Text(
                text = description.detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.driveLoading) {
            Text(text = "Estimating the drive…", style = MaterialTheme.typography.bodyMedium)
        }
        if (state.driveError != null) {
            Text(
                text = state.driveError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        val label = state.drive?.label
        if (!label.isNullOrBlank() && description.clock != null) {
            Text(
                text = "From $label",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class LeaveDescription(
    val label: String = "Leave by",
    val clock: String? = null,
    val detail: String? = null,
    val message: String? = null,
    val isError: Boolean = false,
)

private fun describeLeave(state: TripUiState): LeaveDescription {
    val flight = state.flight ?: return LeaveDescription()
    val drive = state.drive
    return if (state.mode == TripMode.Dropoff) {
        describeDropoff(flight, drive, state.bufferMinutes, state.nowUnix)
    } else {
        describePickup(flight, drive, state.bufferMinutes, state.nowUnix)
    }
}

private fun describePickup(
    flight: FlightSnapshot,
    drive: DriveEstimate?,
    bufferMinutes: Int,
    nowUnix: Long,
): LeaveDescription {
    if (flight.status == "cancelled") {
        return LeaveDescription(
            message = "This flight is cancelled, so there is no pickup time.",
            isError = true,
        )
    }
    val arrival = arrivalInstant(flight.arrival)
    if (arrival == null) {
        return LeaveDescription(message = "I need an arrival time before I can say when to leave.")
    }
    if (drive == null) return LeaveDescription()
    val plan = planLeave(
        arrivalUnix = arrival,
        driveSeconds = drive.durationSeconds,
        bufferMinutes = bufferMinutes,
        nowUnix = nowUnix,
    )
    val late = if (!plan.leaveNow) {
        " Reach the curb about ${plan.bufferMinutes} min after ${formatClock(plan.arrivalUnix, flight.destination.timeZone)}."
    } else if (plan.lateBySeconds > 60) {
        " You'll get there about ${formatSpan(plan.lateBySeconds)} after the meet time."
    } else {
        " You'll still make the meet time if you go now."
    }
    return LeaveDescription(
        label = if (plan.leaveNow) "Leave now" else "Leave by",
        clock = if (plan.leaveNow) "Now" else formatClock(plan.leaveUnix),
        detail = "${formatSpan(drive.durationSeconds)} · ${formatMiles(drive.distanceMeters)} to ${flight.destination.code}.$late",
    )
}

private fun describeDropoff(
    flight: FlightSnapshot,
    drive: DriveEstimate?,
    earlyMinutes: Int,
    nowUnix: Long,
): LeaveDescription {
    if (flight.status == "cancelled") {
        return LeaveDescription(
            message = "This flight is cancelled, so there is no drop-off time.",
            isError = true,
        )
    }
    if (dropoffBlocked(flight.status, flight.departure.actual)) {
        return LeaveDescription(message = "This flight has already left, so there is no drop-off time.")
    }
    val departAt = departureInstant(flight.departure)
    if (departAt == null) {
        return LeaveDescription(message = "I need a departure time before I can say when to leave.")
    }
    if (drive == null) return LeaveDescription()
    val plan = planDropoff(
        departUnix = departAt,
        driveSeconds = drive.durationSeconds,
        earlyMinutes = earlyMinutes,
        nowUnix = nowUnix,
    )
    val late = when {
        plan.leaveNow && nowUnix + plan.driveSeconds > departAt ->
            " The flight leaves before you would get there."
        plan.leaveNow ->
            " You'll arrive about ${formatSpan(plan.lateBySeconds)} after the ${formatLead(plan.bufferMinutes)} early target."
        else ->
            " Be at the airport about ${formatLead(plan.bufferMinutes)} before the ${formatClock(departAt, flight.origin.timeZone)} departure."
    }
    return LeaveDescription(
        label = if (plan.leaveNow) "Leave now" else "Leave by",
        clock = if (plan.leaveNow) "Now" else formatClock(plan.leaveUnix),
        detail = "${formatSpan(drive.durationSeconds)} · ${formatMiles(drive.distanceMeters)} to ${flight.origin.code}.$late",
    )
}
