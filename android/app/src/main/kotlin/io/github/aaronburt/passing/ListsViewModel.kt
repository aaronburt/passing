package io.github.aaronburt.passing

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import java.io.File
import java.util.concurrent.Executors

class ListsViewModel(app: Application) : AndroidViewModel(app) {
    var lists by mutableStateOf(ListStore.load(app))
        private set
    var distances by mutableStateOf<Map<String, Double>?>(null)
        private set
    var status by mutableStateOf("")
        private set
    var brands by mutableStateOf<List<Brand>>(emptyList())
        private set
    var brandsFailed by mutableStateOf(false)
        private set
    var expanded by mutableStateOf<String?>(null)
    var checks by mutableIntStateOf(0)
        private set
    var removed by mutableStateOf<Pair<String, Item>?>(null)
        private set

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun locate() {
        checks++ // permissions may have changed
        val context = getApplication<Application>()
        if (!context.hasPreciseLocation()) {
            status = "Location is off for Passing"
            return
        }
        if (lists.isEmpty()) status = "Add a list to get started" else if (distances == null) status = "Finding shops"
        io.execute {
            val result = runCatching {
                val here = currentLocation(context) ?: error("Can't find where you are")
                refresh(context, here.latitude, here.longitude)
            }
            main.post {
                result.onSuccess { found ->
                    distances = found.distances
                    val near = sortByDistance(lists, found.distances).filter {
                        (found.distances[it.brand] ?: Double.MAX_VALUE) <= NEAR_METRES
                    }
                    status = when {
                        lists.isEmpty() -> "Add a list to get started"
                        !found.complete -> "Some shops couldn't be downloaded"
                        near.isEmpty() -> "No listed shops right by you"
                        else -> "Near " + near.joinToString(" and ") { it.name }
                    }
                    if (expanded == null) expanded = near.firstOrNull { it.toGet.isNotEmpty() }?.brand
                }.onFailure {
                    status = "Couldn't check for shops. Are you online?"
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

    private fun edit(brand: String, change: (List<Item>) -> List<Item>) =
        save(lists.map { if (it.brand == brand) it.copy(items = change(it.items)) else it })

    fun create(brand: Brand) {
        if (lists.none { it.brand == brand.key }) save(lists + ShoppingList(brand.key, brand.name))
        expanded = brand.key
        locate()
    }

    fun delete(brand: String) {
        save(lists.filter { it.brand != brand })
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
        edit(brand) { items -> items.filter { it.id != item.id } }
        removed = brand to item
    }

    fun undo() {
        val (brand, item) = removed ?: return
        edit(brand) { items -> (items.filter { it.id != item.id } + item).sortedBy { it.id } }
        removed = null
    }

    fun dismissUndo() {
        removed = null
    }

    override fun onCleared() {
        io.shutdown()
    }
}
