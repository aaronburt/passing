package io.github.aaronburt.passing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class MapTest {
    private val middle = Offset(500f, 400f)

    /** Where a place is drawn when [centre] is in the middle and the world is [world] pixels wide. */
    private fun draw(place: Spot, centre: Spot, world: Double) = Pair(
        middle.x + (place.x - centre.x) * world,
        middle.y + (place.y - centre.y) * world,
    )

    @Test
    fun draggingMovesTheMapWithTheFinger() {
        val from = Spot(0.5, 0.3)
        val to = moveSpot(from, middle, Offset(200f, 100f), Offset(30f, -50f), 1e6, 1e6)
        val (x, y) = draw(from, to, 1e6)
        assertEquals(530.0, x, 0.01)
        assertEquals(350.0, y, 0.01)
    }

    @Test
    fun pinchingKeepsThePlaceUnderTheFingers() {
        val from = Spot(0.5, 0.3)
        val touch = Offset(200f, 100f)
        val under = Spot(from.x + (touch.x - middle.x) / 1e6, from.y + (touch.y - middle.y) / 1e6)
        val (x, y) = draw(under, moveSpot(from, middle, touch, Offset.Zero, 1e6, 2e6), 2e6)
        assertEquals(200.0, x, 0.01)
        assertEquals(100.0, y, 0.01)
    }

    @Test
    fun markerSitsOnTheEdgeTowardsTheShop() {
        val box = Rect(100f, 100f, 900f, 700f)
        assertEquals(Offset(900f, 400f), onEdge(middle, Offset(2500f, 400f), box))
        assertEquals(Offset(300f, 100f), onEdge(middle, Offset(100f, -200f), box))
        assertEquals(Offset(600f, 450f), onEdge(middle, Offset(600f, 450f), box))
    }

    @Test
    fun squaresCoverTheScreenNearestTheMiddleFirst() {
        // Three squares wide from half way into square 2, one and a half high from the top of square 4.
        val keys = squaresIn(2.5 / 16, 4.0 / 16, 3.0 / 16, 1.5 / 16, 4)
        assertEquals((2..5).flatMap { x -> (4..5).map { y -> "4/$x/$y" } }.toSet(), keys.toSet())
        assertEquals("4/3/4", keys.first())
    }

    @Test
    fun squaresStopAtTheEdgeOfTheWorld() {
        assertEquals(setOf("1/0/0", "1/1/0", "1/0/1", "1/1/1"), squaresIn(-0.5, -0.5, 2.0, 2.0, 1).toSet())
    }
}
