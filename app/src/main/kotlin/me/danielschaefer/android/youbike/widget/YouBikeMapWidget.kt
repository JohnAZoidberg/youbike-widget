package me.danielschaefer.android.youbike.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.text.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.danielschaefer.android.youbike.R
import me.danielschaefer.android.youbike.data.StationWithDistance
import me.danielschaefer.android.youbike.worker.WidgetUpdateWorker

class YouBikeMapReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = YouBikeMapWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetUpdateWorker.runOnce(context)
    }
}

class YouBikeMapWidget : YouBikeWidget(showMap = true)

@Composable
internal fun StationMap(stations: List<StationWithDistance>, dark: Boolean, updated: String) {
    val size = LocalSize.current
    val context = LocalContext.current
    val legend = context.getString(R.string.map_legend)
    var retry by remember { mutableIntStateOf(0) }
    val map by produceState<Bitmap?>(null, size, stations, dark, legend, updated, retry) {
        value = withContext(Dispatchers.Default) {
            drawMap(
                context,
                stations,
                dark,
                (size.width.value - 24).coerceAtLeast(140f),
                (size.height.value - 42).coerceAtLeast(88f)
            )
        }
    }
    val bitmap = map
    if (bitmap == null) {
        Text(context.getString(R.string.loading))
        return
    }
    Image(
        provider = ImageProvider(bitmap),
        contentDescription = legend + ". " + stations.take(5).joinToString { station ->
            "${station.station.getDisplayName()} ${station.directionArrow} ${station.formattedDistance}: " +
                "${context.getString(R.string.header_spots)} ${station.station.availableReturnBikes}, " +
                "${context.getString(R.string.header_bikes)} ${station.station.availableRentBikes}"
        },
        modifier = GlanceModifier.fillMaxSize().clickable {
            retry++
            WidgetUpdateWorker.runOnce(context)
        },
        contentScale = ContentScale.Fit
    )
}

private suspend fun drawMap(
    context: Context,
    stations: List<StationWithDistance>,
    dark: Boolean,
    width: Float,
    height: Float
): Bitmap {
    // Bound RemoteViews bitmap memory even for large launchers with multiple orientations.
    val density = minOf(2.5f, 900f / maxOf(width, height))
    val bitmap = Bitmap.createBitmap((width * density).toInt(), (height * density).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(density, density)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = width / 2
    val cy = height / 2
    val streets = StreetMap(width, height, stations)
    canvas.drawColor(0xffeff6f8.toInt())
    val complete = streets.draw(context, canvas)
    if (dark) canvas.drawColor(0x550f2030)
    paint.textSize = 10f
    fun caption(text: String, x: Float, baseline: Float) {
        paint.color = 0xeeffffff.toInt()
        canvas.drawRect(x - 4, baseline - 11, x + paint.measureText(text) + 4, baseline + 3, paint)
        paint.color = 0xff203345.toInt()
        canvas.drawText(text, x, baseline, paint)
    }
    val credit = "© OpenStreetMap contributors"
    val creditWidth = paint.measureText(credit)
    caption(credit, width - creditWidth - 5, height - 4)
    val reserved = if (complete) {
        0f
    } else {
        val warning = context.getString(R.string.map_unavailable)
        paint.textSize = minOf(10f, 10f * (width - 12) / paint.measureText(warning))
        caption(warning, 5f, 12f)
        paint.measureText(warning) + 20
    }

    paint.textAlign = Paint.Align.CENTER
    paint.isFakeBoldText = true
    paint.textSize = 11f
    val occupied = mutableListOf(
        RectF(cx - 8, cy - 8, cx + 8, cy + 8),
        RectF(width - creditWidth - 10, height - 16, width, height)
    )
    if (reserved > 0) occupied.add(RectF(0f, 0f, reserved, 16f))
    val offsets = listOf(0f to -29f, 0f to 29f, 32f to 0f, -32f to 0f)
    val anchors = stations.map { streets.x(it.station.longitude) to streets.y(it.station.latitude) }
    for ((index, item) in stations.withIndex()) {
        val (x, y) = anchors[index]
        if (x !in 5f..(width - 5) || y !in 5f..(height - 5)) continue
        // Move only the label. Reserve both the box and its short leader, nearest stations first.
        val dot = RectF(x - 5, y - 5, x + 5, y + 5)
        val box = offsets.map { (dx, dy) ->
            RectF(x + dx - 20, y + dy - 17, x + dx + 20, y + dy + 17)
        }.filter { bounds ->
            val leader = RectF(dot).apply { union(bounds.centerX(), bounds.centerY()) }
            bounds.left >= 0 && bounds.top >= 0 && bounds.right <= width && bounds.bottom <= height &&
                occupied.none { RectF.intersects(it, bounds) || RectF.intersects(it, leader) }
        }.minByOrNull { bounds ->
            // Prefer the side that obscures the fewest other stations.
            anchors.count { (a, b) -> bounds.contains(a, b) }
        } ?: continue
        dot.union(box.centerX(), box.centerY())
        occupied.add(dot)
        occupied.add(RectF(box).apply { inset(-2f, -2f) })

        paint.color = Color.WHITE
        paint.strokeWidth = 4f
        canvas.drawLine(x, y, box.centerX(), box.centerY(), paint)
        canvas.drawCircle(x, y, 5f, paint)
        paint.color = 0xff172536.toInt()
        paint.strokeWidth = 2f
        canvas.drawLine(x, y, box.centerX(), box.centerY(), paint)
        canvas.drawCircle(x, y, 3.5f, paint)
        canvas.save()
        canvas.translate(box.centerX(), box.centerY())
        drawMarker(canvas, paint, item.station.availableReturnBikes, item.station.availableRentBikes)
        canvas.restore()
    }
    paint.color = Color.WHITE
    canvas.drawCircle(cx, cy, 7f, paint)
    paint.color = 0xff2267ec.toInt()
    canvas.drawCircle(cx, cy, 5f, paint)
    return bitmap
}

private fun drawMarker(canvas: Canvas, paint: Paint, spots: Int, bikes: Int) {
    fun color(count: Int) = when {
        count == 0 -> 0xffb73145.toInt()
        count <= 3 -> 0xffa45207.toInt()
        else -> 0xff007660.toInt()
    }

    paint.color = Color.WHITE
    canvas.drawRoundRect(-20f, -17f, 20f, 17f, 7f, 7f, paint)
    paint.color = color(spots)
    canvas.drawRoundRect(-19f, -16f, -0.5f, 16f, 6f, 6f, paint)
    canvas.drawRect(-10f, -16f, -0.5f, 16f, paint)
    paint.color = color(bikes)
    canvas.drawRoundRect(0.5f, -16f, 19f, 16f, 6f, 6f, paint)
    canvas.drawRect(0.5f, -16f, 10f, 16f, paint)

    paint.color = Color.WHITE
    paint.textSize = 11f
    canvas.drawText("P", -10f, -3f, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1f
    canvas.drawCircle(5f, -6f, 2.6f, paint)
    canvas.drawCircle(14.5f, -6f, 2.6f, paint)
    canvas.drawLines(
        floatArrayOf(
            5f, -6f, 8f, -10f, 8f, -10f, 13f, -10f, 13f, -10f, 10f, -6f,
            10f, -6f, 5f, -6f, 10f, -6f, 7f, -12f, 6f, -12f, 9f, -12f,
            14.5f, -6f, 12.5f, -13f, 12.5f, -13f, 15f, -13f
        ),
        paint
    )
    paint.style = Paint.Style.FILL
    paint.textSize = if (maxOf(spots, bikes) >= 100) 9f else 12f
    canvas.drawText(spots.toString(), -10f, 11f, paint)
    canvas.drawText(bikes.toString(), 10f, 11f, paint)
}
