package io.github.aaronburt.passing

import android.content.Context
import android.util.AtomicFile
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class Item(val id: Long, val text: String, val done: Boolean = false)

/** A list belongs to a chain, not one branch: any Tesco will do. */
data class ShoppingList(val brand: String, val name: String, val items: List<Item> = emptyList()) {
    val toGet: List<Item> get() = items.filter { !it.done }
}

/** Closest first; lists with no shop nearby keep their order at the end. */
fun sortByDistance(lists: List<ShoppingList>, distances: Map<String, Double>): List<ShoppingList> =
    lists.sortedBy { distances[it.brand] ?: Double.MAX_VALUE }

fun listsToJson(lists: List<ShoppingList>): String = JSONArray(
    lists.map { list ->
        JSONObject()
            .put("brand", list.brand)
            .put("name", list.name)
            .put("items", JSONArray(list.items.map {
                JSONObject().put("id", it.id).put("text", it.text).put("done", it.done)
            }))
    },
).toString()

fun listsFromJson(text: String): List<ShoppingList> = JSONArray(text).objects().map { list ->
    ShoppingList(
        list.getString("brand"),
        list.getString("name"),
        list.getJSONArray("items").objects().map {
            Item(it.getLong("id"), it.getString("text"), it.getBoolean("done"))
        },
    )
}

fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

object ListStore {
    private fun file(context: Context) = AtomicFile(File(context.filesDir, "lists.json"))

    @Synchronized
    fun load(context: Context): List<ShoppingList> =
        runCatching { listsFromJson(file(context).readFully().decodeToString()) }.getOrDefault(emptyList())

    @Synchronized
    fun save(context: Context, lists: List<ShoppingList>) {
        val file = file(context)
        val out = file.startWrite()
        try {
            out.write(listsToJson(lists).toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
