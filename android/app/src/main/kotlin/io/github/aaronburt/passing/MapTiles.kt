package io.github.aaronburt.passing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

// OpenStreetMap's own server, free for light use: https://operations.osmfoundation.org/policies/tiles/
// It asks apps to say who they are, keep what they download for a week, and only fetch what's on screen.
private const val TILE_URL = "https://tile.openstreetmap.org/"
private const val WEEK_MS = 7 * 24 * 60 * 60 * 1000L
private const val MONTH_MS = 30 * 24 * 60 * 60 * 1000L

/** Downloads the squares of the map and keeps them in [dir], which Android may empty. */
class MapTiles(private val dir: File, version: String) {
    private val userAgent = "Passing/$version (+https://github.com/aaronburt/passing)"

    /** One square, [key] being "zoom/x/y". Null if it can't be had. Blocks. */
    fun load(key: String): Bitmap? {
        val file = File(dir, "$key.png")
        if (System.currentTimeMillis() - file.lastModified() > WEEK_MS) {
            runCatching {
                val data = download("$TILE_URL$key.png", userAgent)
                if (BitmapFactory.decodeByteArray(data, 0, data.size) != null) store(file, data)
            }
        }
        // Without a connection, an old square is better than none.
        return BitmapFactory.decodeFile(file.path)
    }

    /** Forgets places you haven't been to for a month. */
    fun tidy() {
        val old = System.currentTimeMillis() - MONTH_MS
        dir.walkBottomUp().filter { it.isFile && it.lastModified() < old }.forEach { it.delete() }
    }
}
