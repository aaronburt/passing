package io.github.aaronburt.passing

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Marks a list as being for one of your own shops rather than a chain. */
const val MY_SHOP = "mine:"

/** A shop OpenStreetMap doesn't list, saved where you stood when you added it. */
data class MyShop(val key: String, val name: String, val lat: Double, val lon: Double) {
    fun toShop() = Shop(key, key, name, lat, lon)
}

fun myShopToJson(shop: MyShop): JSONObject =
    JSONObject().put("key", shop.key).put("name", shop.name).put("lat", shop.lat).put("lon", shop.lon)

fun myShopFromJson(json: JSONObject) =
    MyShop(json.getString("key"), json.getString("name"), json.getDouble("lat"), json.getDouble("lon"))

fun myShopsToJson(shops: List<MyShop>): String = JSONArray(shops.map(::myShopToJson)).toString()

fun myShopsFromJson(text: String): List<MyShop> = JSONArray(text).objects().map(::myShopFromJson)

// Not "shops": that name is taken by the folder of downloaded squares.
object MyShopStore : JsonFile<List<MyShop>>("my-shops.json", ::myShopsToJson, ::myShopsFromJson) {
    fun load(context: Context): List<MyShop> = loadOrNull(context).orEmpty()
}
