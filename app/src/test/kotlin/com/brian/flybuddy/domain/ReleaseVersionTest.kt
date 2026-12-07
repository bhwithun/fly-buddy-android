package com.brian.flybuddy.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {

    @Test
    fun readsAThreePartTag() {
        assertEquals("1.2.0", releaseNameFromTag("v1.2.0"))
        assertEquals("1.2.0", releaseNameFromTag("V1.2.0"))
        assertEquals("1.2.0", releaseNameFromTag("1.2.0"))
        assertNull(releaseNameFromTag("v1.2"))
        assertNull(releaseNameFromTag("v1.2.0-beta"))
        assertNull(releaseNameFromTag("latest"))
    }

    @Test
    fun newerIsHigherAndSameOrOlderIsNot() {
        assertTrue(isNewerRelease("1.0.1", "1.0.0"))
        assertTrue(isNewerRelease("v1.1.0", "1.0.9"))
        assertFalse(isNewerRelease("1.0.0", "1.0.0"))
        assertFalse(isNewerRelease("v1.0.0", "1.0.0"))
        assertFalse(isNewerRelease("1.0.0", "1.0.1"))
        assertFalse(isNewerRelease("latest", "1.0.0"))
    }

    @Test
    fun oneHttpsApkIsTheOffer() {
        val offer = parseLatestRelease(
            """
            {"tag_name":"v1.2.0","draft":false,"prerelease":false,"assets":[
              {"name":"notes.txt","browser_download_url":"https://github.com/notes"},
              {"name":"fly-buddy.apk","browser_download_url":"https://github.com/fly-buddy.apk"}
            ]}
            """.trimIndent(),
        )
        assertEquals("1.2.0", offer?.versionName)
        assertEquals("https://github.com/fly-buddy.apk", offer?.apkUrl)
    }

    @Test
    fun noApkIsIgnored() {
        assertNull(parseLatestRelease("""{"tag_name":"v1.2.0","assets":[]}"""))
    }

    @Test
    fun httpUrlIsIgnored() {
        assertNull(
            parseLatestRelease(
                """
                {"tag_name":"v1.2.0","assets":[
                  {"name":"fly-buddy.apk","browser_download_url":"http://github.com/fly-buddy.apk"}
                ]}
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun draftIsIgnored() {
        assertNull(
            parseLatestRelease(
                """
                {"tag_name":"v1.2.0","draft":true,"assets":[
                  {"name":"fly-buddy.apk","browser_download_url":"https://github.com/fly-buddy.apk"}
                ]}
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun prereleaseIsIgnored() {
        assertNull(
            parseLatestRelease(
                """
                {"tag_name":"v1.2.0","prerelease":true,"assets":[
                  {"name":"fly-buddy.apk","browser_download_url":"https://github.com/fly-buddy.apk"}
                ]}
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun twoApksUseTheSingleNameThatContainsTheVersion() {
        val offer = parseLatestRelease(
            """
            {"tag_name":"v1.2.0","assets":[
              {"name":"other.apk","browser_download_url":"https://github.com/other.apk"},
              {"name":"fly-buddy-1.2.0.apk","browser_download_url":"https://github.com/fly-buddy.apk"}
            ]}
            """.trimIndent(),
        )
        assertEquals("https://github.com/fly-buddy.apk", offer?.apkUrl)
        assertNull(
            parseLatestRelease(
                """
                {"tag_name":"v1.2.0","assets":[
                  {"name":"a.apk","browser_download_url":"https://github.com/a.apk"},
                  {"name":"b.apk","browser_download_url":"https://github.com/b.apk"}
                ]}
                """.trimIndent(),
            ),
        )
    }
}
