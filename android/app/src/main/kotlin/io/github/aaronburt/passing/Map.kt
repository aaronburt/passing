package io.github.aaronburt.passing

import android.location.Location
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val START_ZOOM = 17.0

/** From the whole country to single buildings, the closest OpenStreetMap draws. */
private const val MIN_ZOOM = 6.0
private const val MAX_ZOOM = 19.0

/** Squares are 256 pixels wide. Drawn at about this size they stay sharp on a phone. */
private val SQUARE = 160.dp

/** How much of the map the panel covers with its rounded corners. */
val PANEL_OVERLAP = 28.dp

/** A few screens' worth to keep in memory while the map is moving. */
private const val MAX_SQUARES = 120

/** Two at a time, to go easy on a free server. */
private val downloads = Dispatchers.IO.limitedParallelism(2)

/** The colour of land on OpenStreetMap, for squares that haven't arrived. */
private val Land = Color(0xFFF2EFE9)

/** Swaps light for dark but keeps the hues, so parks stay green. */
private val Night = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.46f, -1.14f, -0.12f, 0f, 218f,
            -0.34f, -0.34f, -0.12f, 0f, 218f,
            -0.34f, -1.14f, 0.68f, 0f, 218f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** Which part of the map to show: where you are, until you move it. */
class MapCamera(private val square: Float) {
    private var chosen by mutableStateOf<Spot?>(null)
    var zoom by mutableDoubleStateOf(START_ZOOM)
        private set
    val moved get() = chosen != null

    /** How wide the whole world would be, in pixels. */
    val world get() = worldAt(zoom)

    /** Where on the screen the camera's place is drawn. */
    var middle = Offset.Zero

    private fun worldAt(zoom: Double) = square * 2.0.pow(zoom)

    fun spot(here: Location) = chosen ?: spotOf(here.latitude, here.longitude)

    fun move(here: Location, touch: Offset, drag: Offset, pinch: Float) {
        val next = (zoom + log2(pinch.toDouble())).coerceIn(MIN_ZOOM, MAX_ZOOM)
        chosen = moveSpot(spot(here), middle, touch, drag, world, worldAt(next))
        zoom = next
    }

    fun reset() {
        chosen = null
        zoom = START_ZOOM
    }
}

@Composable
fun rememberMapCamera(): MapCamera {
    val square = with(LocalDensity.current) { SQUARE.toPx() }
    return remember(square) { MapCamera(square) }
}

/**
 * The map behind the lists. The camera's place, normally where you are, is in the middle of the
 * part between [top] and [panelTop], where the glass panel holding the lists begins. The panel
 * follows [scrolled] and the map moves at half that speed. [checks] changes when it's worth trying
 * again for squares that didn't load.
 */
@Composable
fun MapBackdrop(
    camera: MapCamera,
    here: Location?,
    shops: List<Shop>,
    version: String,
    checks: Int,
    top: Dp,
    panelTop: Dp,
    scrolled: () -> Float,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val panel = with(density) { panelTop.toPx() }
        val area = IntSize(constraints.maxWidth, with(density) { (panelTop + PANEL_OVERLAP).roundToPx() })
        val middle = Offset(area.width / 2f, (with(density) { top.toPx() } + panel) / 2)
        SideEffect { camera.middle = middle }
        val world = camera.world
        val level = camera.zoom.roundToInt()
        val spot = here?.let(camera::spot)
        // Where the map's top left corner is.
        val left = if (spot == null) 0.0 else spot.x - middle.x / world
        val above = if (spot == null) 0.0 else spot.y - middle.y / world
        fun onScreen(place: Spot) = Offset(((place.x - left) * world).toFloat(), ((place.y - above) * world).toFloat())

        val keys = if (spot == null) {
            emptyList()
        } else {
            squaresIn(left, above, area.width / world, area.height / world, level)
        }
        val squares = rememberSquares(keys, version, checks)

        val pins = if (spot == null) {
            emptyList()
        } else {
            shops.map { it to onScreen(spotOf(it.lat, it.lon)) }
                .filter { (_, at) -> at.x in 0f..area.width.toFloat() && at.y in 0f..panel }
        }
        val measurer = rememberTextMeasurer()
        // The closest shop, which comes last, when it's too far away to have a pin.
        val away = shops.lastOrNull()?.takeIf { closest -> spot != null && pins.none { it.first == closest } }
        val marker = away?.let { shop ->
            val metres = here?.let { metresBetween(it.latitude, it.longitude, shop.lat, shop.lon) }
            Marker(
                measurer.measure(shop.name, TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)),
                // You can drag the map off a shop you're standing in; "0 m away" would read oddly.
                measurer.measure(
                    if (metres != null && metres <= NEAR_METRES) "Closest" else distanceLabel(metres),
                    TextStyle(fontSize = 12.sp),
                ),
                onScreen(spotOf(shop.lat, shop.lon)),
            )
        }
        val labels = pins.map { (shop, at) ->
            measurer.measure(shop.name, TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)) to at
        }
        val colors = MaterialTheme.colorScheme
        val dark = colors.surface.luminance() < 0.5f
        val description = "Map of where you are" +
            (if (pins.isEmpty()) "" else ", showing ${pins.joinToString(" and ") { it.first.name }}") +
            (away?.let { ". ${it.name} is off the map" } ?: "")

        Spacer(
            Modifier.fillMaxSize().clipToBounds()
                .semantics { contentDescription = description }
                .drawWithCache {
                    val map = obtainGraphicsLayer()
                    // Squares hang over the edge, and the copy below would show the overhang.
                    map.clip = true
                    map.record(this, layoutDirection, area) {
                        val filter = if (dark) Night else null
                        drawRect(Land, colorFilter = filter)
                        // Squares from the last zoom fill in below until the new ones arrive.
                        squares.entries.map { (key, image) -> key.split('/').map { it.toInt() } to image }
                            .filter { (key) -> abs(key[0] - level) <= 2 }
                            .sortedBy { (key) -> if (key[0] == level) 1 else 0 }
                            .forEach { (key, image) ->
                                val (zoom, x, y) = key
                                val count = 1 shl zoom
                                val from = Spot(x.toDouble() / count, y.toDouble() / count)
                                drawSquare(image, onScreen(from), (world / count).toFloat(), filter)
                            }
                    }
                    // Under the glass there's no more map to download, only this part again, mirrored.
                    val length = area.height.toFloat()
                    val whole = obtainGraphicsLayer()
                    whole.record(this, layoutDirection, IntSize(area.width, area.height * 3)) {
                        translate(top = length) {
                            scale(1f, -1f, Offset(0f, length / 2)) { drawLayer(map) }
                        }
                        translate(top = length * 2) { drawLayer(map) }
                        // Last, and only once: there's one of you, and one of each shop.
                        drawLayer(map)
                        if (here != null) {
                            val you = onScreen(spotOf(here.latitude, here.longitude))
                            val radius = (NEAR_METRES / metresPerSquare(here.latitude, 0) * world).toFloat()
                            drawCircle(colors.primary.copy(alpha = 0.14f), radius, you)
                            drawCircle(colors.primary, radius, you, style = Stroke(2.dp.toPx()))
                            drawCircle(Color.White, 11.dp.toPx(), you)
                            drawCircle(colors.primary, 7.dp.toPx(), you)
                            labels.forEach { (label, at) ->
                                // Standing in the shop, its pin would hide you.
                                val lift = if ((at - you).getDistance() < 14.dp.toPx()) 14.dp.toPx() else 0f
                                drawPin(label, at.copy(y = at.y - lift), colors.primary, colors.onPrimary)
                            }
                            if (marker != null) {
                                // Clear of the credit above, and of the button below when there is one.
                                val edge = 10.dp.toPx()
                                val below = if (camera.moved) 56.dp.toPx() else edge
                                val room = Rect(edge, top.toPx() + 46.dp.toPx(), area.width - edge, panel - below)
                                drawMarker(marker, middle, room, colors.primary, colors.onPrimary)
                            }
                        }
                    }
                    val glass = obtainGraphicsLayer()
                    glass.record(this, layoutDirection, IntSize(area.width, area.height * 3)) { drawLayer(whole) }
                    // Before Android 12 there's no blur, so the panel is nearly solid instead.
                    val blurs = Build.VERSION.SDK_INT >= 31
                    if (blurs) glass.renderEffect = BlurEffect(11.dp.toPx(), 11.dp.toPx(), TileMode.Clamp)
                    val tint = colors.surface.copy(alpha = if (blurs) 0.25f else 0.92f)
                    val corner = CornerRadius(28.dp.toPx())
                    val shape = Path()

                    onDrawBehind {
                        val moved = scrolled()
                        translate(top = -moved / 2) { drawLayer(whole) }
                        shape.reset()
                        shape.addRoundRect(
                            RoundRect(
                                Rect(0f, panel - moved, this.size.width, this.size.height + corner.y),
                                topLeft = corner,
                                topRight = corner,
                            ),
                        )
                        clipPath(shape) {
                            translate(top = -moved / 2) { drawLayer(glass) }
                            drawRect(tint)
                        }
                        drawPath(shape, colors.surfaceContainerLowest.copy(alpha = 0.6f), style = Stroke(1.dp.toPx()))
                    }
                },
        )
    }
}

/** The squares that have arrived so far, by key. */
@Composable
private fun rememberSquares(keys: List<String>, version: String, checks: Int): Map<String, ImageBitmap> {
    val context = LocalContext.current
    val source = remember { MapTiles(File(context.cacheDir, "map"), version) }
    val squares = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(Unit) { withContext(downloads) { source.tidy() } }
    LaunchedEffect(keys, checks) {
        if (squares.size > MAX_SQUARES) squares.keys.retainAll(keys.toSet())
        delay(80) // while the map is moving, only fetch what it settles on
        coroutineScope {
            keys.filter { it !in squares }.forEach { key ->
                launch {
                    val image = withContext(downloads) { source.load(key)?.asImageBitmap() }
                    if (image != null) squares[key] = image
                }
            }
        }
        squares.keys.retainAll(keys.toSet())
    }
    return squares
}

private fun DrawScope.drawSquare(image: ImageBitmap, at: Offset, width: Float, filter: ColorFilter?) {
    // Round both edges, not the width, or hairlines show between squares.
    val from = at.round()
    val to = (at + Offset(width, width)).round()
    drawImage(
        image,
        dstOffset = from,
        dstSize = IntSize(to.x - from.x, to.y - from.y),
        colorFilter = filter,
    )
}

/** A label whose point is at [tip]. */
private fun DrawScope.drawPin(label: TextLayoutResult, tip: Offset, color: Color, onColor: Color) {
    val point = 7.dp.toPx()
    val box = Size(label.size.width + 28.dp.toPx(), label.size.height + 12.dp.toPx())
    // Keep the label on the screen when the shop is near its edge.
    val edge = 8.dp.toPx()
    val x = (tip.x - box.width / 2).coerceIn(edge, maxOf(edge, size.width - box.width - edge))
    val corner = Offset(x, tip.y - point - box.height)
    drawRoundRect(color, corner, box, CornerRadius(box.height / 2))
    drawPath(
        Path().apply {
            moveTo(tip.x - point, tip.y - point - 1)
            lineTo(tip.x + point, tip.y - point - 1)
            lineTo(tip.x, tip.y)
            close()
        },
        color,
    )
    drawText(label, onColor, corner + Offset(14.dp.toPx(), 6.dp.toPx()))
}

/** Drag to move the map, pinch to zoom. [toMap] turns a touch here into a place on the map as drawn. */
fun Modifier.movesMap(camera: MapCamera, here: Location?, toMap: (Offset) -> Offset) =
    if (here == null) {
        this
    } else {
        pointerInput(camera, here) {
            detectTransformGestures { touch, drag, pinch, _ -> camera.move(here, toMap(touch), drag, pinch) }
        }
    }

@Composable
fun BackToYou(camera: MapCamera, modifier: Modifier = Modifier) {
    if (!camera.moved) return
    Surface(
        onClick = camera::reset,
        modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
    ) {
        Icon(
            painterResource(R.drawable.ic_here),
            contentDescription = "Back to where you are",
            modifier = Modifier.padding(10.dp).size(22.dp),
        )
    }
}

private class Marker(val name: TextLayoutResult, val distance: TextLayoutResult, val shop: Offset)

/** A label at the edge of the map, with an arrow towards a shop that's further out. */
private fun DrawScope.drawMarker(marker: Marker, middle: Offset, room: Rect, color: Color, onColor: Color) {
    val arrow = 18.dp.toPx()
    val gap = 8.dp.toPx()
    val start = 10.dp.toPx()
    val text = maxOf(marker.name.size.width, marker.distance.size.width)
    val lines = marker.name.size.height + marker.distance.size.height
    val box = Size(start + arrow + gap + text + 14.dp.toPx(), lines + 12.dp.toPx())
    val inside = Rect(
        room.left + box.width / 2,
        room.top + box.height / 2,
        room.right - box.width / 2,
        room.bottom - box.height / 2,
    )
    val corner = onEdge(middle, marker.shop, inside) - Offset(box.width / 2, box.height / 2)
    drawRoundRect(color, corner, box, CornerRadius(box.height / 2))
    val towards = marker.shop - middle
    val centre = corner + Offset(start + arrow / 2, box.height / 2)
    rotate(Math.toDegrees(atan2(towards.x, -towards.y).toDouble()).toFloat(), centre) {
        val half = arrow / 2 - 2.dp.toPx()
        val tip = centre - Offset(0f, half)
        listOf(centre + Offset(0f, half), tip + Offset(-half, half), tip + Offset(half, half)).forEach {
            drawLine(onColor, tip, it, 2.5.dp.toPx(), StrokeCap.Round)
        }
    }
    val words = corner + Offset(start + arrow + gap, 6.dp.toPx())
    drawText(marker.name, onColor, words)
    drawText(marker.distance, onColor, words + Offset(0f, marker.name.size.height.toFloat()))
}

/** OpenStreetMap's credit, which has to be on the map. It tucks itself into the (i) after five seconds. */
@Composable
fun MapCredit(modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(true) }
    val uri = LocalUriHandler.current
    LaunchedEffect(open) {
        if (open) {
            delay(5_000)
            open = false
        }
    }
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(open, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                Text(
                    "© OpenStreetMap contributors",
                    Modifier.clickable { uri.openUri("https://www.openstreetmap.org/copyright") }
                        .padding(start = 12.dp),
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Icon(
                painterResource(R.drawable.ic_info),
                contentDescription = "Map credit",
                modifier = Modifier.clickable { open = !open }.padding(6.dp).size(18.dp),
            )
        }
    }
}
