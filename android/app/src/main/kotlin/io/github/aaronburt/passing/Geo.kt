package io.github.aaronburt.passing

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** How close counts as being at a shop. Android suggests 100 to 150 m. */
const val NEAR_METRES = 150f

/** Shops are loaded within 20 miles. */
const val SEARCH_METRES = 32_187.0

/** Android allows 100 geofences per app; one is kept for noticing you've moved. */
const val MAX_SHOP_FENCES = 99

data class Shop(val id: String, val brand: String, val name: String, val lat: Double, val lon: Double)

/** The shops to watch, and how far you can go before they should be picked again. */
data class FencePlan(val shops: List<Shop>, val moveRadius: Float)

fun metresBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * 6_371_000 * asin(sqrt(a))
}

// OpenStreetMap "slippy map" numbering, matching shopdata/main.go.
fun mapX(lon: Double, zoom: Int): Double = (lon + 180) / 360 * (1 shl zoom)

fun mapY(lat: Double, zoom: Int): Double = (1 - asinh(tan(Math.toRadians(lat))) / PI) / 2 * (1 shl zoom)

fun tileX(lon: Double, zoom: Int): Int = floor(mapX(lon, zoom)).toInt()

fun tileY(lat: Double, zoom: Int): Int = floor(mapY(lat, zoom)).toInt()

fun metresPerSquare(lat: Double, zoom: Int): Double = 40_075_017 * cos(Math.toRadians(lat)) / (1 shl zoom)

/** Keys ("x/y") of every square touching the box around a position. */
fun tilesAround(lat: Double, lon: Double, radius: Double, zoom: Int): List<String> {
    val dLat = radius / 111_320
    val dLon = radius / (111_320 * cos(Math.toRadians(lat)))
    return (tileX(lon - dLon, zoom)..tileX(lon + dLon, zoom)).flatMap { x ->
        (tileY(lat + dLat, zoom)..tileY(lat - dLat, zoom)).map { y -> "$x/$y" }
    }
}

fun planFences(shops: List<Shop>, lat: Double, lon: Double, max: Int = MAX_SHOP_FENCES): FencePlan {
    val inRange = shops
        .map { it to metresBetween(lat, lon, it.lat, it.lon) }
        .filter { it.second <= SEARCH_METRES }
        .sortedBy { it.second }
    val chosen = inRange.take(max)
    // Look again well before running past the shops being watched.
    val reach = if (inRange.size > max) chosen.last().second else SEARCH_METRES
    return FencePlan(chosen.map { it.first }, (reach / 2).coerceIn(500.0, 5_000.0).toFloat())
}

fun nearestByBrand(shops: List<Shop>, lat: Double, lon: Double): Map<String, Shop> =
    shops.groupBy { it.brand }.mapValues { (_, list) ->
        list.minBy { metresBetween(lat, lon, it.lat, it.lon) }
    }

fun distanceLabel(metres: Double?): String = when {
    metres == null -> "None within 20 miles"
    metres < 1000 -> "${metres.toInt()} m away"
    else -> "%.1f miles".format(metres / 1609.34)
}
