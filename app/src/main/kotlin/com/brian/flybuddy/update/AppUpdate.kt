package com.brian.flybuddy.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import com.brian.flybuddy.domain.ReleaseOffer
import com.brian.flybuddy.domain.isNewerRelease
import com.brian.flybuddy.domain.parseLatestRelease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object AppUpdate {
    const val RELEASES_URL = "https://api.github.com/repos/bhwithun/fly-buddy-android/releases/latest"
    private const val PREFS = "fly_buddy_update"
    private const val KEY_CHECKED_AT = "checked_at"
    private const val KEY_VERSION = "version_name"
    private const val KEY_URL = "apk_url"
    private const val SIX_HOURS_MS = 6L * 60L * 60L * 1000L
    private const val APK_TYPE = "application/vnd.android.package-archive"
    private const val PACKAGE_NAME = "com.brian.flybuddy"

    private val gate = Mutex()
    @Volatile
    private var installInFlight = false

    suspend fun refresh(context: Context, nowMillis: Long = System.currentTimeMillis()): ReleaseOffer? {
        val app = context.applicationContext
        return gate.withLock {
            withContext(Dispatchers.IO) {
                val stored = storedOffer(app)
                if (!checkDue(app, nowMillis)) return@withContext stored
                try {
                    val body = fetchLatestBody()
                    if (body == null) {
                        stampChecked(app, nowMillis)
                        return@withContext stored
                    }
                    val parsed = parseLatestRelease(body)
                    if (parsed != null && isNewerRelease(parsed.versionName, installedVersionName(app))) {
                        store(app, parsed, nowMillis)
                        parsed
                    } else if (parsed != null) {
                        clearOffer(app, nowMillis)
                        null
                    } else {
                        stampChecked(app, nowMillis)
                        stored
                    }
                } catch (_: Exception) {
                    stampChecked(app, nowMillis)
                    stored
                }
            }
        }
    }

    fun startInstall(activity: Activity, offer: ReleaseOffer) {
        if (installInFlight) return
        if (!activity.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(activity, "Allow this app to install unknown apps.", Toast.LENGTH_SHORT).show()
            try {
                activity.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}"),
                    ),
                )
            } catch (_: Exception) {
                Toast.makeText(activity, "Couldn't open install settings.", Toast.LENGTH_SHORT).show()
            }
            return
        }
        installInFlight = true
        thread {
            val file = try {
                download(activity.applicationContext, offer)
            } catch (_: Exception) {
                null
            }
            activity.runOnUiThread {
                installInFlight = false
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (file == null || !apkCanUpgrade(activity, file) || !launchInstaller(activity, file)) {
                    Toast.makeText(activity, "Couldn't install that update.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun storedOffer(context: Context): ReleaseOffer? {
        val prefs = prefs(context)
        val versionName = prefs.getString(KEY_VERSION, null)?.trim().orEmpty()
        val apkUrl = prefs.getString(KEY_URL, null)?.trim().orEmpty()
        if (versionName.isEmpty() || !apkUrl.startsWith("https://")) return null
        if (!isNewerRelease(versionName, installedVersionName(context))) return null
        return ReleaseOffer(versionName, apkUrl)
    }

    private fun checkDue(context: Context, nowMillis: Long): Boolean {
        val checkedAt = prefs(context).getLong(KEY_CHECKED_AT, 0L)
        return nowMillis - checkedAt >= SIX_HOURS_MS
    }

    private fun stampChecked(context: Context, nowMillis: Long) {
        prefs(context).edit().putLong(KEY_CHECKED_AT, nowMillis).apply()
    }

    private fun store(context: Context, offer: ReleaseOffer, nowMillis: Long) {
        prefs(context).edit()
            .putLong(KEY_CHECKED_AT, nowMillis)
            .putString(KEY_VERSION, offer.versionName)
            .putString(KEY_URL, offer.apkUrl)
            .apply()
    }

    private fun clearOffer(context: Context, nowMillis: Long) {
        prefs(context).edit()
            .putLong(KEY_CHECKED_AT, nowMillis)
            .remove(KEY_VERSION)
            .remove(KEY_URL)
            .apply()
    }

    private fun fetchLatestBody(): String? {
        val connection = openHttps(
            RELEASES_URL,
            mapOf(
                "User-Agent" to "FlyBuddy",
                "Accept" to "application/vnd.github+json",
            ),
        )
        try {
            if (connection.responseCode !in 200..299) return null
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun download(context: Context, offer: ReleaseOffer): File {
        val dest = File(context.cacheDir, "fly-buddy-update.apk")
        val part = File(context.cacheDir, "fly-buddy-update.apk.part")
        val connection = openHttps(
            offer.apkUrl,
            mapOf(
                "User-Agent" to "FlyBuddy",
                "Accept" to APK_TYPE,
            ),
        )
        try {
            if (connection.responseCode !in 200..299) error("download failed")
            part.outputStream().use { out ->
                connection.inputStream.use { input -> input.copyTo(out) }
            }
        } finally {
            connection.disconnect()
        }
        val header = ByteArray(2)
        part.inputStream().use { input ->
            if (input.read(header) != 2 || header[0] != 'P'.code.toByte() || header[1] != 'K'.code.toByte()) {
                part.delete()
                error("not an apk")
            }
        }
        if (dest.exists() && !dest.delete()) error("replace failed")
        if (!part.renameTo(dest)) error("rename failed")
        return dest
    }

    private fun openHttps(url: String, headers: Map<String, String>): HttpURLConnection {
        var current = url
        repeat(5) {
            if (!current.startsWith("https://")) error("https only")
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                requestMethod = "GET"
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
            }
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank()) error("redirect")
                val next = URL(URL(current), location).toString()
                if (!next.startsWith("https://")) error("non-https redirect")
                current = next
                return@repeat
            }
            return connection
        }
        error("redirects")
    }

    private fun apkCanUpgrade(context: Context, file: File): Boolean {
        val archived = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: return false
        if (archived.packageName != PACKAGE_NAME) return false
        val installed = context.packageManager.getPackageInfo(PACKAGE_NAME, 0)
        return versionCode(archived) > versionCode(installed)
    }

    private fun versionCode(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    private fun launchInstaller(activity: Activity, file: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                activity,
                "${activity.packageName}.fileprovider",
                file,
            )
            activity.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, APK_TYPE)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun installedVersionName(context: Context): String {
        return context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
