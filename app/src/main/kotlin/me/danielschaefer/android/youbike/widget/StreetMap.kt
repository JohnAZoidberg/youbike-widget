package me.danielschaefer.android.youbike.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.danielschaefer.android.youbike.data.StationWithDistance
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request

private const val TILE = 256
private const val EARTH_RADIUS = 6371000.0

private object StreetTiles {
    private var client: OkHttpClient? = null
    private val locks = List(3) { Mutex() }

    @Synchronized
    private fun client(context: Context): OkHttpClient = client ?: OkHttpClient.Builder()
        .cache(Cache(context.cacheDir.resolve("osm-tiles"), 32L * 1024 * 1024))
        .callTimeout(10, TimeUnit.SECONDS)
        .build().also { client = it }

    // Serialize requests for the same tile across portrait and landscape compositions.
    suspend fun load(context: Context, zoom: Int, x: Int, y: Int): Bitmap? {
        val request = Request.Builder()
            .url("https://tile.openstreetmap.org/$zoom/$x/$y.png")
            .header("User-Agent", "YouBikeWidget/1.0 (+https://github.com/JohnAZoidberg/youbike-widget)")
            .build()
        return locks[(x + y) % locks.size].withLock {
            try {
                client(context).newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val bytes = response.body?.bytes() ?: return@use null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            } catch (_: IOException) {
                null
            }
        }
    }
}

// Coordinates are in 256-pixel Web Mercator tiles. Keep the fractional origin in Double
// precision to avoid rounding errors at street zoom levels.
internal class StreetMap(
    private val width: Float,
    private val height: Float,
    stations: List<StationWithDistance>
) {
    private val nearest = stations.first()
    private val lat = Math.toRadians(nearest.station.latitude)
    private val extent = stations.take(6).last().distanceMeters.coerceAtLeast(160)

    // Limit the area requested for unusually long, narrow launcher sizes.
    private val dpPerMeter = max((min(width, height) / 2 - 16) / extent, max(width, height) / 6000)
    private val circumference = 2 * PI * EARTH_RADIUS * cos(lat)
    private val zoom = log2(circumference * dpPerMeter * 1.4 / TILE).roundToInt().coerceIn(12, 18)
    private val world = (1 shl zoom).toDouble()
    private val tileSize = circumference * dpPerMeter / world

    private fun tileX(longitude: Double) = (longitude + 180) / 360 * world
    private fun tileY(latitude: Double) = (1 - asinh(tan(Math.toRadians(latitude))) / PI) / 2 * world

    // Recover the center from the existing distance and bearing without persisting a GPS fix.
    private val bearing = Math.toRadians(nearest.bearingDegrees.toDouble())
    private val offset = nearest.distanceMeters * dpPerMeter
    private val left = tileX(nearest.station.longitude) - (width / 2 + offset * sin(bearing)) / tileSize
    private val top = tileY(nearest.station.latitude) - (height / 2 - offset * cos(bearing)) / tileSize

    fun x(longitude: Double) = ((tileX(longitude) - left) * tileSize).toFloat()
    fun y(latitude: Double) = ((tileY(latitude) - top) * tileSize).toFloat()

    suspend fun draw(context: Context, canvas: Canvas): Boolean = coroutineScope {
        val tiles = buildList {
            for (x in floor(left).toInt() until ceil(left + width / tileSize).toInt()) {
                for (y in floor(top).toInt() until ceil(top + height / tileSize).toInt()) {
                    val bounds = RectF(
                        ((x - left) * tileSize).toFloat(),
                        ((y - top) * tileSize).toFloat(),
                        ((x + 1 - left) * tileSize).toFloat(),
                        ((y + 1 - top) * tileSize).toFloat()
                    )
                    add(async(Dispatchers.IO) { bounds to StreetTiles.load(context, zoom, x, y) })
                }
            }
        }.awaitAll()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        for ((bounds, tile) in tiles) {
            if (tile != null) canvas.drawBitmap(tile, null, bounds, paint)
        }
        tiles.all { it.second != null }
    }
}
