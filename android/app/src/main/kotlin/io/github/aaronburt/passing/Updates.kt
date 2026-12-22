package io.github.aaronburt.passing

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

private const val LATEST_URL = "https://api.github.com/repos/aaronburt/passing/releases/latest"

/** A published build. [build] is the app's version code, the last number of the "v0.N" tag. */
data class Release(val build: Long, val version: String, val url: String)

fun parseRelease(text: String): Release {
    val json = JSONObject(text)
    val version = json.getString("tag_name").removePrefix("v")
    val apk = json.getJSONArray("assets").objects().firstOrNull { it.getString("name") == "passing.apk" }
    return Release(
        version.substringAfterLast('.').toLong(),
        version,
        apk?.getString("browser_download_url") ?: json.getString("html_url"),
    )
}

/** The newest release, or null if there hasn't been one. Blocks. */
fun latestRelease(): Release? {
    val connection = URL(LATEST_URL).openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 20_000
    try {
        return when (val code = connection.responseCode) {
            200 -> parseRelease(connection.inputStream.use { it.readBytes() }.decodeToString())
            404 -> null
            else -> throw IOException("HTTP $code")
        }
    } finally {
        connection.disconnect()
    }
}
