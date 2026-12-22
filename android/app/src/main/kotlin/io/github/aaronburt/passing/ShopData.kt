package io.github.aaronburt.passing

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONObject

private const val BASE_URL = "https://aaronburt.github.io/passing/v1/"
private const val DAY_MS = 24 * 60 * 60 * 1000L

data class Index(val zoom: Int, val hashes: Map<String, String>)

data class Brand(val key: String, val name: String)

/** complete is false if a square could not be downloaded and had no cached copy. */
data class Shops(val shops: List<Shop>, val complete: Boolean)

fun parseIndex(text: String): Index {
    val json = JSONObject(text)
    if (json.getInt("version") != 1) throw IOException("The shop data needs a newer app")
    val tiles = json.getJSONObject("tiles")
    return Index(json.getInt("zoom"), tiles.keys().asSequence().associateWith {
        tiles.getJSONObject(it).getString("hash")
    })
}

fun parseTile(text: String): List<Shop> = JSONObject(text).getJSONArray("shops").objects().map {
    Shop(it.getString("id"), it.getString("b"), it.getString("n"), it.getDouble("lat"), it.getDouble("lon"))
}

fun parseBrands(text: String): List<Brand> = JSONObject(text).getJSONArray("brands").objects().map {
    Brand(it.getString("key"), it.getString("name"))
}

fun shortHash(data: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(data).take(6).joinToString("") { "%02x".format(it) }

/** Downloads the published files and keeps them on the phone. */
class ShopData(private val dir: File) {
    fun brands(): List<Brand> = parseBrands(daily("brands.json", ::parseBrands))

    fun around(lat: Double, lon: Double): Shops {
        val index = parseIndex(daily("index.json", ::parseIndex))
        var complete = true
        val shops = tilesAround(lat, lon, SEARCH_METRES, index.zoom).flatMap { key ->
            val hash = index.hashes[key] ?: return@flatMap emptyList() // no shops there
            try {
                tile("tiles/${index.zoom}/$key.json", hash)
            } catch (e: IOException) {
                complete = false
                emptyList()
            }
        }
        return Shops(shops, complete)
    }

    private fun tile(path: String, hash: String): List<Shop> {
        val file = File(dir, path)
        val cached = if (file.exists()) file.readBytes() else null
        if (cached != null && shortHash(cached) == hash) return parseTile(cached.decodeToString())
        return try {
            val data = download(BASE_URL + path)
            val shops = parseTile(data.decodeToString())
            store(file, data)
            shops
        } catch (e: Exception) {
            // An old square is better than none.
            cached?.let { parseTile(it.decodeToString()) } ?: throw IOException(e)
        }
    }

    /** A file that is fetched at most once a day, falling back to the old copy. */
    private fun daily(path: String, check: (String) -> Any): String {
        val file = File(dir, path)
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < DAY_MS
        if (fresh) return file.readText()
        return try {
            val data = download(BASE_URL + path)
            check(data.decodeToString()) // never replace good data with a bad download
            store(file, data)
            data.decodeToString()
        } catch (e: Exception) {
            if (file.exists()) file.readText() else throw IOException(e)
        }
    }
}

/** Blocks. */
fun download(url: String, userAgent: String? = null): ByteArray {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 20_000
    if (userAgent != null) connection.setRequestProperty("User-Agent", userAgent)
    try {
        if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
        return connection.inputStream.use { it.readBytes() }
    } finally {
        connection.disconnect()
    }
}

/** Never leaves half a file behind. */
fun store(file: File, data: ByteArray) {
    file.parentFile?.mkdirs()
    val temp = File.createTempFile("download", null, file.parentFile)
    temp.writeBytes(data)
    if (!temp.renameTo(file)) temp.delete()
}
