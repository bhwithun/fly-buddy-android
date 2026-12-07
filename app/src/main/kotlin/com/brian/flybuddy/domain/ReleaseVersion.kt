package com.brian.flybuddy.domain

import org.json.JSONArray
import org.json.JSONObject

data class ReleaseOffer(
    val versionName: String,
    val apkUrl: String,
)

/** Three numeric parts, with an optional v or V prefix. Anything else is ignored. */
fun releaseNameFromTag(tag: String): String? {
    val cleaned = tag.trim().removePrefix("v").removePrefix("V")
    val parts = cleaned.split('.')
    if (parts.size != 3) return null
    val numbers = parts.map { part ->
        if (part.isEmpty() || part.any { it !in '0'..'9' }) return null
        part.toInt()
    }
    return numbers.joinToString(".")
}

/** Higher major, minor, or patch is newer. Equal or lower is not an update. */
fun isNewerRelease(remoteName: String, installedName: String): Boolean {
    val remote = releaseNameFromTag(remoteName)?.split('.')?.map { it.toInt() } ?: return false
    val installed = releaseNameFromTag(installedName)?.split('.')?.map { it.toInt() } ?: return false
    for (index in 0..2) {
        if (remote[index] != installed[index]) return remote[index] > installed[index]
    }
    return false
}

/**
 * A published release with one https apk, or the single apk whose file name
 * contains the version when several apks are attached. Drafts and prereleases are ignored.
 */
fun parseLatestRelease(json: String): ReleaseOffer? {
    val release = try {
        JSONObject(json)
    } catch (_: Exception) {
        return null
    }
    if (release.optBoolean("draft", false) || release.optBoolean("prerelease", false)) return null
    val versionName = releaseNameFromTag(release.optString("tag_name")) ?: return null
    val assets = release.optJSONArray("assets") ?: JSONArray()
    val apks = buildList {
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            val name = asset.optString("name")
            val url = asset.optString("browser_download_url")
            if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                add(name to url)
            }
        }
    }
    val url = when (apks.size) {
        0 -> return null
        1 -> apks[0].second
        else -> {
            val named = apks.filter { (name, _) -> name.contains(versionName) }
            if (named.size == 1) named[0].second else return null
        }
    }
    return ReleaseOffer(versionName, url)
}
