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

fun listToJson(list: ShoppingList): JSONObject = JSONObject()
    .put("brand", list.brand)
    .put("name", list.name)
    .put("items", JSONArray(list.items.map {
        JSONObject().put("id", it.id).put("text", it.text).put("done", it.done)
    }))

fun listFromJson(list: JSONObject): ShoppingList = ShoppingList(
    list.getString("brand"),
    list.getString("name"),
    list.getJSONArray("items").objects().map {
        Item(it.getLong("id"), it.getString("text"), it.getBoolean("done"))
    },
)

fun listsToJson(lists: List<ShoppingList>): String = JSONArray(lists.map(::listToJson)).toString()

fun listsFromJson(text: String): List<ShoppingList> = JSONArray(text).objects().map(::listFromJson)

fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

/** One JSON file in the app's private storage, replaced whole so a crash can't half write it. */
open class JsonFile<T>(private val name: String, private val write: (T) -> String, private val read: (String) -> T) {
    private fun file(context: Context) = AtomicFile(File(context.filesDir, name))

    @Synchronized
    fun loadOrNull(context: Context): T? =
        runCatching { read(file(context).readFully().decodeToString()) }.getOrNull()

    @Synchronized
    fun save(context: Context, value: T) {
        val file = file(context)
        val out = file.startWrite()
        try {
            out.write(write(value).toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}

object ListStore : JsonFile<List<ShoppingList>>("lists.json", ::listsToJson, ::listsFromJson) {
    fun load(context: Context): List<ShoppingList> = loadOrNull(context).orEmpty()
}
