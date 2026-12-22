package io.github.aaronburt.passing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.floor
import kotlin.math.hypot

// Apart from Map.kt so that it can be tested without Android.

/** A place on the map of the world, which is 1 wide and 1 high. */
data class Spot(val x: Double, val y: Double)

fun spotOf(lat: Double, lon: Double) = Spot(mapX(lon, 0), mapY(lat, 0))

/**
 * What to show in the [middle] of the map after a drag or pinch at [touch], so that the place under
 * the fingers stays under them. The world is [before] pixels wide, then [after].
 */
fun moveSpot(from: Spot, middle: Offset, touch: Offset, drag: Offset, before: Double, after: Double) = Spot(
    (from.x + (touch.x - middle.x) / before - (touch.x + drag.x - middle.x) / after).coerceIn(0.0, 1.0),
    (from.y + (touch.y - middle.y) / before - (touch.y + drag.y - middle.y) / after).coerceIn(0.0, 1.0),
)

/** Where the line from [from] to [to] leaves [box], or [to] itself if it never does. */
fun onEdge(from: Offset, to: Offset, box: Rect): Offset {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val across = if (dx > 0) (box.right - from.x) / dx else if (dx < 0) (box.left - from.x) / dx else 1f
    val down = if (dy > 0) (box.bottom - from.y) / dy else if (dy < 0) (box.top - from.y) / dy else 1f
    val part = minOf(across, down, 1f).coerceAtLeast(0f)
    return Offset(from.x + dx * part, from.y + dy * part)
}

/** Keys ("zoom/x/y") of the squares covering part of the map, nearest the middle first. */
fun squaresIn(left: Double, above: Double, width: Double, height: Double, zoom: Int): List<String> {
    val count = 1 shl zoom
    fun range(from: Double, length: Double) =
        floor(from * count).toInt().coerceAtLeast(0)..floor((from + length) * count).toInt().coerceAtMost(count - 1)
    val middleX = (left + width / 2) * count - 0.5
    val middleY = (above + height / 2) * count - 0.5
    return range(left, width).flatMap { x -> range(above, height).map { y -> x to y } }
        .sortedBy { (x, y) -> hypot(x - middleX, y - middleY) }
        .map { (x, y) -> "$zoom/$x/$y" }
}
