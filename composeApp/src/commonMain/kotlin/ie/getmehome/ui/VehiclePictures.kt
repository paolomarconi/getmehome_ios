package ie.getmehome.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import ie.getmehome.data.City
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.TransitMode
import kotlin.math.roundToInt

/** How one route's live vehicles look on the map. */
data class VehicleLook(val label: String, val kind: Kind, val color: Color = Color.Unspecified, val textColor: Color = Color.White) {
    /** A yellow and blue double-decker, a red London one, or a carriage in the line's own colour. */
    enum class Kind { BUS, LONDON_BUS, TRAIN }

    companion object {
        fun of(route: RouteInfo, city: City): VehicleLook = when {
            city.hasTimetables -> VehicleLook(route.shortName, Kind.BUS)
            route.mode == TransitMode.BUS -> VehicleLook(route.shortName, Kind.LONDON_BUS)
            else -> VehicleLook(trainLabel(route.shortName), Kind.TRAIN, Color(route.color ?: 0xFF00796B), Color(route.textColor ?: 0xFFFFFFFF))
        }

        /** Short label that fits on a train: "Victoria" -> "VIC", "Hammersmith & City" -> "H&C". */
        fun trainLabel(name: String): String {
            val words = name.split(' ', '-').filter { it.isNotBlank() }
            return if ("&" in words && words.size >= 3) "${words.first().first()}&${words.last().first()}".uppercase()
            else name.filter { it.isLetter() }.take(3).uppercase()
        }
    }
}

/**
 * The Android app's pictures of live vehicles: a side view facing the way it's going, with the route number on it, and
 * an arrowhead outside it pointing along its heading. Each is a square of [SIZE] points with the vehicle in the middle.
 */
class VehiclePictures(private val text: TextMeasurer) {
    private val made = HashMap<String, ImageBitmap>()
    private var madeFor: VehicleLook? = null // only one route is shown at a time, so only its pictures are kept

    /** [bearing] is in degrees clockwise from north, or null if not known. [scale] shrinks the vehicle when zoomed out. */
    fun get(look: VehicleLook, bearing: Float?, scale: Float): ImageBitmap {
        val heading = bearing?.let { ((it / TURN).roundToInt() * TURN).mod(360) } // nearby headings share a picture
        if (look != madeFor) { made.clear(); madeFor = look }
        return made.getOrPut("$heading $scale") {
            val px = (SIZE * PIXELS).roundToInt()
            ImageBitmap(px, px).also { bitmap ->
                CanvasDrawScope().draw(Density(PIXELS), LayoutDirection.Ltr, Canvas(bitmap), Size(px.toFloat(), px.toFloat())) {
                    scale(PIXELS * scale, pivot = Offset.Zero) {
                        val middle = SIZE / 2 / scale
                        translate(middle, middle) {
                            if (heading != null) rotate(heading.toFloat(), pivot = Offset.Zero) { arrowhead() }
                            if (look.kind == VehicleLook.Kind.TRAIN) carriage(look)
                            else bus(look, facingLeft = heading != null && heading > 180)
                        }
                    }
                }
            }
        }
    }

    // Everything below is drawn around (0, 0), in points.

    private fun DrawScope.arrowhead() {
        val path = Path().apply { moveTo(0f, -33.5f); lineTo(8.5f, -23f); lineTo(0f, -26.5f); lineTo(-8.5f, -23f); close() }
        drawPath(path, BLUE)
        drawPath(path, Color.White, style = Stroke(1.5f, join = StrokeJoin.Round))
    }

    private fun DrawScope.bus(look: VehicleLook, facingLeft: Boolean) {
        val london = look.kind == VehicleLook.Kind.LONDON_BUS
        val body = if (london) Color(0xFFDC241F) else Color(0xFFFFC72C)
        val panel = if (london) Color(0xFF1E1E1E) else BLUE
        val edge = if (london) Color(0xFF7A0E0A) else BLUE
        fun box(color: Color, left: Float, top: Float, right: Float, bottom: Float, corner: Float) =
            drawRoundRect(color, Offset(left, top), Size(right - left, bottom - top), CornerRadius(corner))

        scale(if (facingLeft) -1f else 1f, 1f, pivot = Offset.Zero) {
            translate(-22f, -17f) {
                box(body, 2f, 2f, 42f, 28f, 5f)
                box(WINDOW, 5f, 5f, 40f, 11.5f, 1.5f) // the upper deck, with pillars
                for (x in listOf(13.5f, 22f, 30.5f)) drawRect(body, Offset(x, 5f), Size(1.4f, 6.5f))
                box(panel, 4f, 13.5f, 35.5f, 25.5f, 2f) // the route number goes here
                box(WINDOW, 37f, 13.5f, 41f, 21f, 1f) // windscreen
                drawCircle(Color.White, 1.1f, Offset(40f, 24.5f)) // headlight
                drawRoundRect(edge, Offset(2f, 2f), Size(40f, 26f), CornerRadius(5f), Stroke(1.2f))
                for (x in listOf(11f, 33f)) {
                    drawCircle(Color(0xFF222222), 3.4f, Offset(x, 28.5f))
                    drawCircle(Color(0xFFBBBBBB), 1.3f, Offset(x, 28.5f))
                }
            }
        }
        label(look.label, Color.White, Offset(if (facingLeft) 2.25f else -2.25f, 2.5f), 29.5f) // never mirrored
    }

    private fun DrawScope.carriage(look: VehicleLook) {
        drawRoundRect(look.color, Offset(-19.5f, -10.5f), Size(39f, 21f), CornerRadius(9f))
        drawRoundRect(Color.White, Offset(-19.5f, -10.5f), Size(39f, 21f), CornerRadius(9f), Stroke(1.5f))
        label(look.label, look.textColor, Offset.Zero, 34f)
    }

    /** [name] centred on [at], made smaller if need be to fit [width]. */
    private fun DrawScope.label(name: String, color: Color, at: Offset, width: Float) {
        fun measure(size: Float) = text.measure(name, TextStyle(color, size.sp, FontWeight.Bold), maxLines = 1, softWrap = false, density = Density(1f))
        var size = 10.5f
        var line = measure(size)
        while (line.size.width > width && size > 6f) { size -= 0.5f; line = measure(size) }
        drawText(line, topLeft = Offset(at.x - line.size.width / 2f, at.y - line.size.height / 2f))
    }

    companion object {
        const val SIZE = 70f
        const val PIXELS = 3f // drawn for the sharpest iPhone screens
        private const val TURN = 10
        private val BLUE = Color(0xFF0050A0)
        private val WINDOW = Color(0xFF0B2545)

        /** Smaller when zoomed out, so a city isn't a wall of buses. [latSpan]: degrees of latitude on screen. */
        fun scaleFor(latSpan: Double): Float = if (latSpan <= 0.02) 1f else if (latSpan <= 0.085) 0.75f else 0.5f
    }
}
