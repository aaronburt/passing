package io.github.aaronburt.passing

import android.app.Application
import android.content.Context
import android.location.Location
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import java.io.File
import java.util.concurrent.Executors

enum class Page { LISTS, SETTINGS, DELETED, PRIVACY }

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark") }

sealed interface Update {
    data object Unchecked : Update
    data object Checking : Update
    data object UpToDate : Update
    data object Failed : Update
    data class Ready(val release: Release) : Update
}

/** The bar offering to undo a delete. */
data class Undo(val id: Long, val text: String)

class ListsViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var lists by mutableStateOf(ListStore.load(app))
        private set
    var myShops by mutableStateOf(MyShopStore.load(app))
        private set
    var deleted by mutableStateOf(DeletedStore.load(app))
        private set
    var distances by mutableStateOf<Map<String, Double>?>(null)
        private set

    /** The nearest shop of each chain, for the map. */
    var nearest by mutableStateOf<Map<String, Shop>>(emptyMap())
        private set
    var position by mutableStateOf<Location?>(null)
        private set

    /** Only set when something is wrong. */
    var problem by mutableStateOf<String?>(null)
        private set
    var brands by mutableStateOf<List<Brand>>(emptyList())
        private set
    var brandsFailed by mutableStateOf(false)
        private set
    var page by mutableStateOf(Page.LISTS)
    var expanded by mutableStateOf<String?>(null)
    var checks by mutableIntStateOf(0)
        private set
    var undo by mutableStateOf<Undo?>(null)
        private set

    /** Where a shop of your own is about to be saved. */
    var here by mutableStateOf<Location?>(null)
        private set
    var finding by mutableStateOf(false)
        private set
    var findFailed by mutableStateOf(false)
        private set

    var themeMode by mutableStateOf(
        ThemeMode.entries.find { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM,
    )
        private set
    var wallpaper by mutableStateOf(prefs.getBoolean("wallpaper", true))
        private set
    var welcomed by mutableStateOf(prefs.getBoolean("welcomed", false))
        private set

    var update by mutableStateOf<Update>(Update.Unchecked)
        private set
    private val installed = app.packageManager.getPackageInfo(app.packageName, 0)
    val version: String = installed.versionName.orEmpty()

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun chooseTheme(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString("theme", mode.name).apply()
    }

    fun chooseWallpaper(on: Boolean) {
        wallpaper = on
        prefs.edit().putBoolean("wallpaper", on).apply()
    }

    /** The welcome screen is only for before you've answered it. */
    fun welcome() {
        welcomed = true
        prefs.edit().putBoolean("welcomed", true).apply()
    }

    fun locate() {
        checks++ // permissions may have changed
        saveDeleted(unexpired(deleted, System.currentTimeMillis()))
        val context = getApplication<Application>()
        if (!context.hasPreciseLocation()) {
            distances = null
            nearest = emptyMap()
            position = null
            problem = null // the permission card says why
            return
        }
        io.execute {
            val result = runCatching {
                currentLocation(context, precise = true)?.let {
                    main.post { position = it } // the map needn't wait for the shops
                    refresh(context, it.latitude, it.longitude)
                }
            }
            main.post {
                result.onSuccess { found ->
                    if (found == null) {
                        problem = "Couldn't find where you are"
                        return@onSuccess
                    }
                    distances = found.distances
                    nearest = found.nearest
                    problem = if (found.complete) null else "Some shops couldn't be downloaded"
                    if (expanded == null) {
                        expanded = sortByDistance(lists, found.distances).firstOrNull {
                            it.toGet.isNotEmpty() && (found.distances[it.brand] ?: Double.MAX_VALUE) <= NEAR_METRES
                        }?.brand
                    }
                }.onFailure {
                    problem = "Couldn't check for shops. Are you online?"
                }
            }
        }
    }

    fun loadBrands() {
        if (brands.isNotEmpty()) return
        brandsFailed = false
        val dir = File(getApplication<Application>().filesDir, "shops")
        io.execute {
            val result = runCatching { ShopData(dir).brands() }
            main.post {
                result.onSuccess { brands = it }.onFailure { brandsFailed = true }
            }
        }
    }

    private fun save(new: List<ShoppingList>) {
        lists = new
        ListStore.save(getApplication(), new)
    }

    private fun saveShops(new: List<MyShop>) {
        myShops = new
        MyShopStore.save(getApplication(), new)
    }

    private fun saveDeleted(new: List<Deleted>) {
        if (new == deleted) return
        deleted = new
        DeletedStore.save(getApplication(), new)
    }

    /** Call before removing anything, so it is never in neither place. */
    private fun keep(kind: Kind, list: ShoppingList?, shop: MyShop? = myShops.find { it.key == list?.brand }): Long {
        val id = (deleted.maxOfOrNull { it.id } ?: 0) + 1
        saveDeleted(listOf(Deleted(id, System.currentTimeMillis(), kind, list, shop)) + deleted)
        return id
    }

    private fun edit(brand: String, change: (List<Item>) -> List<Item>) =
        save(lists.map { if (it.brand == brand) it.copy(items = change(it.items)) else it })

    fun create(brand: String, name: String) {
        if (lists.none { it.brand == brand }) save(lists + ShoppingList(brand, name))
        expanded = brand
        page = Page.LISTS
        locate()
    }

    fun delete(brand: String) {
        val list = lists.find { it.brand == brand } ?: return
        val id = keep(Kind.LIST, list)
        save(lists - list)
        undo = Undo(id, "Deleted ${list.name} list")
        locate()
    }

    fun add(brand: String, text: String) {
        if (text.isBlank()) return
        edit(brand) { items ->
            items + Item((items.maxOfOrNull { it.id } ?: 0) + 1, text.trim())
        }
    }

    fun toggle(brand: String, id: Long) =
        edit(brand) { items -> items.map { if (it.id == id) it.copy(done = !it.done) else it } }

    fun remove(brand: String, item: Item) {
        val list = lists.find { it.brand == brand } ?: return
        val id = keep(Kind.ITEM, list.copy(items = listOf(item)))
        edit(brand) { items -> items.filter { it.id != item.id } }
        undo = Undo(id, "Removed ${item.text}")
    }

    fun findHere() {
        here = null
        findFailed = false
        finding = true
        val context = getApplication<Application>()
        io.execute {
            val result = runCatching { currentLocation(context, precise = true, orLast = false) }.getOrNull()
            main.post {
                here = result
                finding = false
                findFailed = result == null
            }
        }
    }

    fun forgetHere() {
        here = null
        findFailed = false
    }

    /** Saves a shop where [findHere] put you. */
    fun addShop(name: String, andList: Boolean) {
        val spot = here ?: return
        val shop = MyShop("$MY_SHOP${System.currentTimeMillis()}", name.trim(), spot.latitude, spot.longitude)
        saveShops(myShops + shop)
        forgetHere()
        if (andList) create(shop.key, shop.name) else locate()
    }

    fun deleteShop(shop: MyShop) {
        val list = lists.find { it.brand == shop.key }
        val id = keep(Kind.SHOP, list, shop)
        if (list != null) save(lists - list)
        saveShops(myShops - shop)
        undo = Undo(id, "Deleted ${shop.name}")
        locate()
    }

    fun restore(id: Long) {
        val entry = deleted.find { it.id == id } ?: return
        val back = restore(Kept(lists, myShops), entry)
        saveShops(back.shops)
        save(back.lists)
        saveDeleted(deleted - entry)
        undo = null
        locate()
    }

    fun clearHistory() {
        saveDeleted(emptyList())
        undo = null
    }

    fun dismissUndo() {
        undo = null
    }

    fun checkForUpdate() {
        if (update == Update.Checking) return
        update = Update.Checking
        io.execute {
            val result = runCatching { latestRelease() }
            main.post {
                update = result.fold(
                    { if (it != null && it.build > installed.longVersionCode) Update.Ready(it) else Update.UpToDate },
                    { Update.Failed },
                )
            }
        }
    }

    override fun onCleared() {
        io.shutdown()
    }
}
