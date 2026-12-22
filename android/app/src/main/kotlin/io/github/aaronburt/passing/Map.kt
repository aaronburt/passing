package io.github.aaronburt.passing

import android.location.Location
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAP_ZOOM = 17

/** Squares are 256 pixels wide. Drawn at this size they stay sharp on a phone. */
private val SQUARE = 160.dp

/** How much of the map the panel covers with its rounded corners. */
val PANEL_OVERLAP = 28.dp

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

/**
 * The map behind the lists. You're in the middle of the part between [top] and [panelTop], where
 * the glass panel holding the lists begins. The panel follows [scrolled] and the map moves at half
 * that speed. [checks] changes when it's worth trying again for squares that didn't load.
 */
@Composable
fun MapBackdrop(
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
        val square = with(density) { SQUARE.toPx() }
        val panel = with(density) { panelTop.toPx() }
        val area = IntSize(constraints.maxWidth, with(density) { (panelTop + PANEL_OVERLAP).roundToPx() })
        val middle = Offset(area.width / 2f, (with(density) { top.toPx() } + panel) / 2)
        // Where the map's top left corner is, in squares.
        val left = if (here == null) 0.0 else mapX(here.longitude, MAP_ZOOM) - middle.x / square
        val above = if (here == null) 0.0 else mapY(here.latitude, MAP_ZOOM) - middle.y / square
        val keys = if (here == null) {
            emptyList()
        } else {
            (floor(left).toInt()..floor(left + area.width / square).toInt()).flatMap { x ->
                (floor(above).toInt()..floor(above + area.height / square).toInt()).map { y -> "$MAP_ZOOM/$x/$y" }
            }
        }
        val squares = rememberSquares(keys, version, checks)

        val pins = if (here == null) {
            emptyList()
        } else {
            shops.map {
                it to Offset(
                    ((mapX(it.lon, MAP_ZOOM) - left) * square).toFloat(),
                    ((mapY(it.lat, MAP_ZOOM) - above) * square).toFloat(),
                )
            }.filter { (_, at) -> at.x in 0f..area.width.toFloat() && at.y in 0f..panel }
        }
        val measurer = rememberTextMeasurer()
        val labels = pins.map { (shop, at) ->
            measurer.measure(shop.name, TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium)) to at
        }
        val colors = MaterialTheme.colorScheme
        val dark = colors.surface.luminance() < 0.5f
        val description = "Map of where you are" +
            if (pins.isEmpty()) "" else ", with ${pins.joinToString(" and ") { it.first.name }} close by"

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
                        squares.forEach { (key, image) ->
                            val (x, y) = key.split('/').drop(1).map { it.toInt() }
                            drawSquare(image, (x - left) * square, (y - above) * square, square, filter)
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
                            val metres = metresPerSquare(here.latitude, MAP_ZOOM)
                            val radius = (NEAR_METRES / metres * square).toFloat()
                            drawCircle(colors.primary.copy(alpha = 0.14f), radius, middle)
                            drawCircle(colors.primary, radius, middle, style = Stroke(2.dp.toPx()))
                            drawCircle(Color.White, 11.dp.toPx(), middle)
                            drawCircle(colors.primary, 7.dp.toPx(), middle)
                            labels.forEach { (label, at) ->
                                // Standing in the shop, its pin would hide you.
                                val lift = if ((at - middle).getDistance() < 14.dp.toPx()) 14.dp.toPx() else 0f
                                drawPin(label, at.copy(y = at.y - lift), colors.primary, colors.onPrimary)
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
        squares.keys.retainAll(keys.toSet())
        keys.filter { it !in squares }.forEach { key ->
            launch {
                val image = withContext(downloads) { source.load(key)?.asImageBitmap() }
                if (image != null) squares[key] = image
            }
        }
    }
    return squares
}

private fun DrawScope.drawSquare(image: ImageBitmap, x: Double, y: Double, width: Float, filter: ColorFilter?) {
    // Round both edges, not the width, or hairlines show between squares.
    val from = IntOffset(x.roundToInt(), y.roundToInt())
    val to = IntOffset((x + width).roundToInt(), (y + width).roundToInt())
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
