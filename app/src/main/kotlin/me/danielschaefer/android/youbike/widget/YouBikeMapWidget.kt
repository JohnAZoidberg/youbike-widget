package me.danielschaefer.android.youbike.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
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
                legend,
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
                station.station.availableRentBikes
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
    legend: String,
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
    caption(credit, width - paint.measureText(credit) - 5, height - 4)
    val heading = if (complete) legend else context.getString(R.string.map_unavailable)
    paint.textSize = minOf(10f, 10f * (width - 12) / paint.measureText(heading))
    caption(heading, 5f, 12f)
    val reserved = paint.measureText(heading) + 20

    paint.textAlign = Paint.Align.CENTER
    paint.isFakeBoldText = true
    paint.textSize = 11f
    val occupied = mutableListOf<Pair<Float, Float>>()
    for (item in stations) {
        val angle = Math.toRadians(item.bearingDegrees.toDouble())
        var x = streets.x(item.station.longitude)
        var y = streets.y(item.station.latitude)
        if (x !in 12f..(width - 12) || y !in 12f..(height - 27)) continue
        if (y < 28 && x < reserved) continue
        // Keep the count readable even when standing directly at a station.
        if (hypot(x - cx, y - cy) < 20f) {
            x = cx + 20f * sin(angle).toFloat()
            y = cy - 20f * cos(angle).toFloat()
        }
        // Keep the closest station when markers overlap.
        if (occupied.any { (a, b) -> hypot(x - a, y - b) < 24f }) continue
        occupied.add(x to y)
        val bikes = item.station.availableRentBikes
        paint.color = Color.WHITE
        canvas.drawCircle(x, y, 12f, paint)
        paint.color = when {
            bikes == 0 -> 0xffb73145.toInt()
            bikes <= 3 -> 0xffa45207.toInt()
            else -> 0xff007660.toInt()
        }
        canvas.drawCircle(x, y, 11f, paint)
        paint.color = Color.WHITE
        canvas.drawText(bikes.toString(), x, y + 4, paint)
    }
    paint.color = Color.WHITE
    canvas.drawCircle(cx, cy, 7f, paint)
    paint.color = 0xff2267ec.toInt()
    canvas.drawCircle(cx, cy, 5f, paint)
    return bitmap
}
