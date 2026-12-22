package ie.getmehome.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Small, forgiving readers for the server's JSON: a missing or null field gives the default instead of failing. */

private fun JsonObject.prim(key: String): JsonPrimitive? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }

fun JsonObject.str(key: String, default: String = ""): String = prim(key)?.contentOrNull ?: default

fun JsonObject.strOrNull(key: String): String? = prim(key)?.contentOrNull

fun JsonObject.long(key: String, default: Long = 0L): Long =
    prim(key)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() } ?: default

fun JsonObject.longOrNull(key: String): Long? = prim(key)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }

fun JsonObject.int(key: String, default: Int = 0): Int = long(key, default.toLong()).toInt()

fun JsonObject.intOrNull(key: String): Int? = longOrNull(key)?.toInt()

fun JsonObject.dbl(key: String, default: Double = 0.0): Double = prim(key)?.doubleOrNull ?: default

fun JsonObject.dblOrNull(key: String): Double? = prim(key)?.doubleOrNull

fun JsonObject.bool(key: String, default: Boolean = false): Boolean = prim(key)?.booleanOrNull ?: default

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

fun JsonObject.arr(key: String): JsonArray = this[key] as? JsonArray ?: JsonArray(emptyList())

fun JsonObject.arrOrNull(key: String): JsonArray? = this[key] as? JsonArray

fun JsonArray.objects(): List<JsonObject> = mapNotNull { it as? JsonObject }

fun JsonArray.strings(): List<String> = mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

fun JsonElement.doubleAt(i: Int): Double? = ((this as? JsonArray)?.getOrNull(i) as? JsonPrimitive)?.doubleOrNull

/** [lat, lon] -> LatLon */
fun JsonArray?.latLon(): LatLon? {
    if (this == null || size != 2) return null
    val lat = doubleAt(0) ?: return null
    val lon = doubleAt(1) ?: return null
    return LatLon(lat, lon)
}
