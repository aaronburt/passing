package io.github.aaronburt.passing

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** How long a deleted thing can be restored. */
const val KEEP_MS = 24 * 60 * 60 * 1000L
private const val HOUR_MS = 60 * 60 * 1000L

enum class Kind { ITEM, LIST, SHOP }

/**
 * Something deleted. [list] holds the one item for an ITEM, the whole list for a LIST, and the
 * shop's list, if it had one, for a SHOP. [shop] is set whenever it involves one of your own shops,
 * so restoring a list never leaves it without its shop.
 */
data class Deleted(val id: Long, val at: Long, val kind: Kind, val list: ShoppingList?, val shop: MyShop? = null) {
    val title: String
        get() = when (kind) {
            Kind.ITEM -> list!!.items.single().text
            Kind.LIST -> "${list!!.name} list"
            Kind.SHOP -> shop!!.name
        }

    val detail: String
        get() = when (kind) {
            Kind.ITEM -> "From ${list!!.name}"
            Kind.LIST -> when (val n = list!!.items.size) {
                0 -> "Empty"
                1 -> "1 thing"
                else -> "$n things"
            }
            Kind.SHOP -> "Your shop"
        }
}

/** What restoring changes. */
data class Kept(val lists: List<ShoppingList>, val shops: List<MyShop>)

fun restore(kept: Kept, deleted: Deleted): Kept {
    val shop = deleted.shop
    val shops = if (shop == null || kept.shops.any { it.key == shop.key }) kept.shops else kept.shops + shop
    val back = deleted.list ?: return Kept(kept.lists, shops)
    val current = kept.lists.find { it.brand == back.brand } ?: return Kept(kept.lists + back, shops)
    val items = back.items.fold(current.items) { items, item ->
        // A newer item may have taken the number since.
        items + if (items.any { it.id == item.id }) item.copy(id = items.maxOf { it.id } + 1) else item
    }
    val merged = current.copy(items = items.sortedBy { it.id })
    return Kept(kept.lists.map { if (it.brand == back.brand) merged else it }, shops)
}

fun unexpired(deleted: List<Deleted>, now: Long): List<Deleted> = deleted.filter { now - it.at < KEEP_MS }

fun timeLeft(at: Long, now: Long): String {
    val hours = (KEEP_MS - (now - at) + HOUR_MS - 1) / HOUR_MS
    return if (hours <= 1) "under an hour left" else "$hours hours left"
}

fun deletedToJson(deleted: List<Deleted>): String = JSONArray(
    deleted.map {
        JSONObject()
            .put("id", it.id)
            .put("at", it.at)
            .put("kind", it.kind.name)
            .putOpt("list", it.list?.let(::listToJson))
            .putOpt("shop", it.shop?.let(::myShopToJson))
    },
).toString()

fun deletedFromJson(text: String): List<Deleted> = JSONArray(text).objects().map {
    Deleted(
        it.getLong("id"),
        it.getLong("at"),
        Kind.valueOf(it.getString("kind")),
        it.optJSONObject("list")?.let(::listFromJson),
        it.optJSONObject("shop")?.let(::myShopFromJson),
    )
}

object DeletedStore : JsonFile<List<Deleted>>("deleted.json", ::deletedToJson, ::deletedFromJson) {
    fun load(context: Context): List<Deleted> = unexpired(loadOrNull(context).orEmpty(), System.currentTimeMillis())
}
