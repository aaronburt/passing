package io.github.aaronburt.passing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    private fun shop(id: String, brand: String, lat: Double) = Shop(id, brand, brand, lat, -2.5)

    @Test
    fun tileNumbersMatchTheDataBuilder() {
        assertEquals(511, tileX(-0.1278, 10))
        assertEquals(340, tileY(51.5074, 10))
        assertEquals(504, tileX(-2.518, 10))
        assertEquals(332, tileY(53.259, 10))
    }

    @Test
    fun twentyMilesIsAHandfulOfSquares() {
        val tiles = tilesAround(53.259, -2.518, SEARCH_METRES, 10)
        assertTrue("504/332" in tiles)
        assertTrue(tiles.size.toString(), tiles.size in 9..25)
    }

    @Test
    fun watchesTheClosestShops() {
        val shops = (1..200).map { shop("n$it", "tesco", 53.0 + it * 0.001) }.shuffled()
        val plan = planFences(shops, 53.0, -2.5)
        assertEquals(99, plan.shops.size)
        assertEquals((1..99).map { "n$it" }, plan.shops.map { it.id })
        // The 99th is about 11 km away, so look again after 5 km.
        assertEquals(5_000f, plan.moveRadius)
    }

    @Test
    fun looksAgainSoonerWhereShopsAreDense() {
        val shops = (1..50).map { shop("n$it", "tesco", 53.0 + it * 0.001) }
        val plan = planFences(shops, 53.0, -2.5, max = 20)
        assertTrue(plan.moveRadius < 1_200f)
    }

    @Test
    fun nearestShopOfEachChain() {
        val found = nearestByBrand(
            listOf(shop("1", "tesco", 53.01), shop("2", "tesco", 53.001), shop("3", "aldi", 53.02)), 53.0, -2.5,
        )
        assertEquals("2", found.getValue("tesco").id)
        val distances = Refreshed(found, 53.0, -2.5, true).distances
        assertEquals(111.0, distances.getValue("tesco"), 1.0)
        assertEquals("111 m away", distanceLabel(distances["tesco"]))
        assertEquals("None within 20 miles", distanceLabel(distances["lidl"]))
    }

    @Test
    fun mapScaleMatchesDistances() {
        // One square east and one square south should both be as wide as metresPerSquare says.
        val lat = 53.0
        val x = mapX(-2.5, 17)
        val y = mapY(lat, 17)
        val metres = metresPerSquare(lat, 17)
        val east = metresBetween(lat, -2.5, lat, -2.5 + 360.0 / (1 shl 17))
        assertEquals(metres, east, 1.0)
        assertEquals(1.0, mapX(-2.5 + 360.0 / (1 shl 17), 17) - x, 1e-6)
        assertEquals(1.0, mapY(lat - Math.toDegrees(metres / 6_371_000), 17) - y, 0.01)
    }
}
