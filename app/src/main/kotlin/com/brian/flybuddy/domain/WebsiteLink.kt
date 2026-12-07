package com.brian.flybuddy.domain

import java.net.URLEncoder

private const val SITE_ROOT = "https://fly.brianandkathi.com/"

/**
 * Where a paired widget tap should open. A blank ident is the site root.
 * A saved ident adds flight and mode. Leg is included only when it is present.
 */
fun websiteFlightUrl(ident: String, mode: String, legId: String): String {
    val flight = ident.trim()
    if (flight.isEmpty()) return SITE_ROOT
    val query = buildString {
        append("flight=")
        append(encodeQuery(flight))
        append("&mode=")
        append(encodeQuery(tripMode(mode).storedValue()))
        val leg = legId.trim()
        if (leg.isNotEmpty()) {
            append("&leg=")
            append(encodeQuery(leg))
        }
    }
    return "$SITE_ROOT?$query"
}

private fun encodeQuery(value: String): String = URLEncoder.encode(value, "UTF-8")
