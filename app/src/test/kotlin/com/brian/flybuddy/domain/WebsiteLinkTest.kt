package com.brian.flybuddy.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class WebsiteLinkTest {

    @Test
    fun noIdentOpensTheSiteRoot() {
        assertEquals("https://fly.brianandkathi.com/", websiteFlightUrl("", "pickup", "leg-1"))
        assertEquals("https://fly.brianandkathi.com/", websiteFlightUrl("  ", "dropoff", ""))
    }

    @Test
    fun identWithoutLegOmitsTheLeg() {
        assertEquals(
            "https://fly.brianandkathi.com/?flight=WN4546&mode=pickup",
            websiteFlightUrl("WN4546", "pickup", ""),
        )
        assertEquals(
            "https://fly.brianandkathi.com/?flight=WN4546&mode=pickup",
            websiteFlightUrl(" WN4546 ", "pickup", "  "),
        )
    }

    @Test
    fun identWithLegAndDropoffIncludesBoth() {
        assertEquals(
            "https://fly.brianandkathi.com/?flight=WN4546&mode=dropoff&leg=leg-9",
            websiteFlightUrl("WN4546", "dropoff", "leg-9"),
        )
    }

    @Test
    fun queryValuesAreEncoded() {
        assertEquals(
            "https://fly.brianandkathi.com/?flight=WN4546&mode=pickup&leg=a%2Fb",
            websiteFlightUrl("WN4546", "pickup", "a/b"),
        )
    }
}
