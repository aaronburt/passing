package io.github.aaronburt.passing

import org.junit.Assert.assertEquals
import org.junit.Test

class DeletedTest {
    private val butcher = MyShop("${MY_SHOP}1", "Village Butcher", 53.0, -2.5)
    private val milk = Item(1, "Milk")

    @Test
    fun deletedThingsSurviveSaving() {
        val deleted = listOf(
            Deleted(1, 100, Kind.ITEM, ShoppingList("tesco", "Tesco", listOf(milk))),
            Deleted(2, 200, Kind.SHOP, null, butcher),
        )
        assertEquals(deleted, deletedFromJson(deletedToJson(deleted)))
        assertEquals(listOf(butcher), myShopsFromJson(myShopsToJson(listOf(butcher))))
    }

    @Test
    fun aRestoredItemDoesNotOverwriteANewerOne() {
        val now = Kept(listOf(ShoppingList("tesco", "Tesco", listOf(Item(1, "Eggs")))), emptyList())
        val back = restore(now, Deleted(1, 0, Kind.ITEM, ShoppingList("tesco", "Tesco", listOf(milk))))
        assertEquals(listOf(Item(1, "Eggs"), Item(2, "Milk")), back.lists.single().items)
    }

    @Test
    fun restoringAListBringsItsShopBack() {
        val list = ShoppingList(butcher.key, butcher.name, listOf(milk))
        val back = restore(Kept(emptyList(), emptyList()), Deleted(1, 0, Kind.LIST, list, butcher))
        assertEquals(Kept(listOf(list), listOf(butcher)), back)
    }

    @Test
    fun thingsGoAfterADay() {
        val old = Deleted(1, 0, Kind.SHOP, null, butcher)
        assertEquals(listOf(old), unexpired(listOf(old), KEEP_MS - 1))
        assertEquals(emptyList<Deleted>(), unexpired(listOf(old), KEEP_MS))
        assertEquals("24 hours left", timeLeft(0, 0))
        assertEquals("under an hour left", timeLeft(0, KEEP_MS - 1))
    }
}
