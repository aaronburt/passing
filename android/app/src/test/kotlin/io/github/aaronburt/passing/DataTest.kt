package io.github.aaronburt.passing

import org.junit.Assert.assertEquals
import org.junit.Test

class DataTest {
    @Test
    fun listsSurviveSaving() {
        val lists = listOf(ShoppingList("tesco", "Tesco", listOf(Item(1, "Tiger \"bread\"", true))))
        assertEquals(lists, listsFromJson(listsToJson(lists)))
    }

    @Test
    fun closestListComesFirst() {
        val lists = listOf(ShoppingList("boots", "Boots"), ShoppingList("aldi", "Aldi"), ShoppingList("tesco", "Tesco"))
        val sorted = sortByDistance(lists, mapOf("tesco" to 40.0, "aldi" to 900.0))
        assertEquals(listOf("tesco", "aldi", "boots"), sorted.map { it.brand })
    }

    @Test
    fun readsThePublishedFormat() {
        val index = parseIndex("""{"version":1,"zoom":10,"tiles":{"504/332":{"count":1,"hash":"abc"}}}""")
        assertEquals("abc", index.hashes["504/332"])
        val shops = parseTile("""{"shops":[{"id":"n1","b":"tesco","n":"Tesco Express","lat":53.2,"lon":-2.5}]}""")
        assertEquals(Shop("n1", "tesco", "Tesco Express", 53.2, -2.5), shops.single())
    }

    @Test
    fun hashMatchesTheDataBuilder() {
        // First six bytes of SHA-256, as hex.
        assertEquals("ba7816bf8f01", shortHash("abc".toByteArray()))
    }
}
