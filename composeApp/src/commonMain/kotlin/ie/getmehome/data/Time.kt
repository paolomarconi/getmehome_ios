package ie.getmehome.data

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Clock times for the cities (Ireland and Britain keep the same clock all year). */
object Time {
    private val zone = TimeZone.of("Europe/Dublin")

    @OptIn(ExperimentalTime::class)
    fun nowEpoch(): Long = Clock.System.now().epochSeconds

    /** 14:05 */
    @OptIn(ExperimentalTime::class)
    fun clock(epochSec: Long): String {
        val t = Instant.fromEpochSeconds(epochSec).toLocalDateTime(zone)
        return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
    }

    /** "Due", "4 min" or "14:05" for departures more than an hour away. */
    fun dueText(epochSec: Long, now: Long = nowEpoch()): String {
        val min = ((epochSec - now) / 60).toInt()
        return when {
            min <= 0 -> "Due"
            min < 60 -> "$min min"
            else -> clock(epochSec)
        }
    }
}

/** "€2.40" style money text with two decimals, without String.format (not available on iOS). */
fun money(amount: Double, sign: String = "€"): String {
    val cents = kotlin.math.round(amount * 100).toLong()
    return "$sign${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
}
