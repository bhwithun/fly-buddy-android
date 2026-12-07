package com.brian.flybuddy.domain

import java.util.Locale

/** Uppercase, strip non-alphanumeric, max 12 characters. Matches web `cleanIdent`. */
fun cleanIdent(input: String): String =
    input.uppercase(Locale.US).replace(Regex("[^A-Z0-9]"), "").take(12)

enum class TripMode {
    Pickup,
    Dropoff,
}

fun tripMode(value: String?): TripMode =
    if (value == "dropoff") TripMode.Dropoff else TripMode.Pickup

fun TripMode.storedValue(): String =
    if (this == TripMode.Dropoff) "dropoff" else "pickup"
