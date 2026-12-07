package com.brian.flybuddy.data

import com.brian.flybuddy.domain.TimeSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.coroutineContext

/** The only Fly Buddy API origin. */
const val FLY_BUDDY_API_BASE_URL = "https://fly.brianandkathi.com"

class FlyApiException(message: String) : Exception(message)

/**
 * GET client for the existing fly-buddy web API.
 * `fresh=1` is added only when [lookupFlight] is called with fresh = true.
 * `leg` is omitted unless a saved leg id is passed.
 */
class FlyBuddyApi {

    suspend fun lookupFlight(ident: String, legId: String?, fresh: Boolean): FlightLookup {
        val body = get(flightPath(ident, legId, fresh), "Couldn't look up that flight.")
        return parseFlightLookup(body)
    }

    suspend fun estimateDrive(address: String, lat: Double, lon: Double): DriveEstimate {
        val body = get(drivePath(address, lat, lon), "Couldn't estimate the drive.")
        return parseDrive(body)
    }

    /**
     * Published trip for this phone. 401, 404, 503, and network failures keep
     * the current trip. The token is not rotated here.
     */
    suspend fun fetchWatch(token: String): WatchFetch = withContext(Dispatchers.IO) {
        val connection = (URL("$FLY_BUDDY_API_BASE_URL/api/watch").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
        }
        coroutineContext[Job]?.invokeOnCompletion { connection.disconnect() }
        try {
            val code = connection.responseCode
            if (code == 401 || code == 404 || code == 503 || code !in 200..299) {
                return@withContext WatchFetch.Keep
            }
            val body = connection.inputStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            WatchFetch.Ok(parseWatch(body))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (!coroutineContext.isActive) throw CancellationException()
            WatchFetch.Keep
        } finally {
            connection.disconnect()
        }
    }

    private fun flightPath(ident: String, legId: String?, fresh: Boolean): String {
        val path = StringBuilder("/api/flight?ident=").append(encode(ident))
        if (!legId.isNullOrBlank()) {
            path.append("&leg=").append(encode(legId))
        }
        if (fresh) path.append("&fresh=1")
        return path.toString()
    }

    private fun drivePath(address: String, lat: Double, lon: Double): String =
        "/api/drive?address=${encode(address)}&lat=${encode(lat.toString())}&lon=${encode(lon.toString())}"

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private suspend fun get(path: String, fallbackError: String): String = withContext(Dispatchers.IO) {
        val connection = (URL(FLY_BUDDY_API_BASE_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
        }
        coroutineContext[Job]?.invokeOnCompletion { connection.disconnect() }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw FlyApiException(readError(body, fallbackError))
            body
        } catch (error: FlyApiException) {
            throw error
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (!coroutineContext.isActive) throw error
            throw FlyApiException(fallbackError)
        } finally {
            connection.disconnect()
        }
    }
}

private fun readError(body: String, fallback: String): String {
    return try {
        val message = JSONObject(body).optString("error").trim()
        message.ifBlank { fallback }
    } catch (_: Exception) {
        fallback
    }
}

internal fun parseFlightLookup(body: String): FlightLookup {
    val json = try {
        JSONObject(body)
    } catch (_: Exception) {
        throw FlyApiException("Couldn't look up that flight.")
    }
    val choices = parseChoices(json.optJSONArray("choices"))
    if (choices.isNotEmpty()) {
        return FlightLookup.Choices(ident = json.stringOrEmpty("ident"), choices = choices)
    }
    val flight = json.optJSONObject("flight") ?: throw FlyApiException("Couldn't look up that flight.")
    return FlightLookup.FlightFound(parseFlight(flight))
}

internal fun parseDrive(body: String): DriveEstimate {
    val json = try {
        JSONObject(body)
    } catch (_: Exception) {
        throw FlyApiException("Couldn't estimate the drive.")
    }
    val drive = json.optJSONObject("drive") ?: throw FlyApiException("Couldn't estimate the drive.")
    val duration = drive.numberOrNull("durationSeconds")
        ?: throw FlyApiException("Couldn't estimate the drive.")
    val distance = drive.numberOrNull("distanceMeters")
        ?: throw FlyApiException("Couldn't estimate the drive.")
    return DriveEstimate(
        label = drive.stringOrEmpty("label"),
        durationSeconds = duration.toLong(),
        distanceMeters = distance.toDouble(),
    )
}

private fun parseChoices(array: JSONArray?): List<FlightChoice> {
    if (array == null) return emptyList()
    return buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.stringOrNull("id") ?: continue
            add(
                FlightChoice(
                    id = id,
                    ident = item.stringOrEmpty("ident"),
                    originCode = item.stringOrEmpty("originCode"),
                    originCity = item.stringOrEmpty("originCity"),
                    destinationCode = item.stringOrEmpty("destinationCode"),
                    destinationCity = item.stringOrEmpty("destinationCity"),
                    departure = item.longOrNull("departure"),
                    departureZone = item.stringOrNull("departureZone"),
                    status = item.stringOrEmpty("status"),
                    statusLabel = item.stringOrNull("statusLabel") ?: item.stringOrEmpty("status"),
                ),
            )
        }
    }
}

private fun parseFlight(json: JSONObject): FlightSnapshot {
    val status = json.stringOrNull("status") ?: "unknown"
    return FlightSnapshot(
        ident = json.stringOrEmpty("ident"),
        legId = json.stringOrEmpty("legId"),
        status = status,
        statusLabel = json.stringOrNull("statusLabel") ?: status,
        origin = parseAirport(json.optJSONObject("origin")),
        destination = parseAirport(json.optJSONObject("destination")),
        departure = parseTimeSet(json.optJSONObject("departure")),
        arrival = parseTimeSet(json.optJSONObject("arrival")),
    )
}

private fun parseAirport(json: JSONObject?): AirportStop {
    if (json == null) {
        return AirportStop("", "", "", null, null, null, null, null, null)
    }
    return AirportStop(
        code = json.stringOrEmpty("code"),
        name = json.stringOrEmpty("name"),
        location = json.stringOrEmpty("location"),
        lat = json.doubleOrNull("lat"),
        lon = json.doubleOrNull("lon"),
        terminal = json.stringOrNull("terminal"),
        terminalName = json.stringOrNull("terminalName"),
        gate = json.stringOrNull("gate"),
        timeZone = json.stringOrNull("timeZone"),
    )
}

private fun parseTimeSet(json: JSONObject?): TimeSet {
    if (json == null) return TimeSet()
    return TimeSet(
        scheduled = json.longOrNull("scheduled"),
        estimated = json.longOrNull("estimated"),
        actual = json.longOrNull("actual"),
    )
}

private fun JSONObject.longOrNull(key: String): Long? = numberOrNull(key)?.toLong()

private fun JSONObject.doubleOrNull(key: String): Double? = numberOrNull(key)?.toDouble()

private fun JSONObject.numberOrNull(key: String): Number? {
    if (!has(key) || isNull(key)) return null
    return opt(key) as? Number
}

private fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val text = (opt(key) as? String)?.trim()
    return text?.takeIf { it.isNotEmpty() }
}

private fun JSONObject.stringOrEmpty(key: String): String = stringOrNull(key).orEmpty()

data class PublishedWatch(
    val ident: String,
    val legId: String,
    val mode: String,
    val address: String,
    val bufferMinutes: Int,
    val earlyMinutes: Int,
    val cleared: Boolean,
    val updatedAt: String,
)

sealed class WatchFetch {
    data class Ok(val watch: PublishedWatch?) : WatchFetch()
    data object Keep : WatchFetch()
}

fun pairingUrl(token: String): String =
    "$FLY_BUDDY_API_BASE_URL/pair?token=" + URLEncoder.encode(token, "UTF-8")

internal fun parseWatch(body: String): PublishedWatch? {
    val json = JSONObject(body)
    if (!json.has("watch") || json.isNull("watch")) return null
    val watch = json.optJSONObject("watch") ?: return null
    return PublishedWatch(
        ident = watch.optString("ident"),
        legId = watch.optString("legId"),
        mode = watch.optString("mode"),
        address = watch.optString("address"),
        bufferMinutes = watch.numberOrNull("bufferMinutes")?.toInt() ?: 0,
        earlyMinutes = watch.numberOrNull("earlyMinutes")?.toInt() ?: 0,
        cleared = watch.optBoolean("cleared", false),
        updatedAt = watch.optString("updatedAt"),
    )
}
