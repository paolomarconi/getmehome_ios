package ie.getmehome.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Clock times for the cities (Ireland and Britain keep the same clock all year). */
object Time {
    private val zone = TimeZone.of("Europe/Dublin")

    @OptIn(ExperimentalTime::class)
    fun nowEpoch(): Long = Clock.System.now().epochSeconds

    @OptIn(ExperimentalTime::class)
    fun local(epochSec: Long): LocalDateTime = Instant.fromEpochSeconds(epochSec).toLocalDateTime(zone)

    @OptIn(ExperimentalTime::class)
    fun epoch(date: LocalDate, time: LocalTime): Long = date.atTime(time).toInstant(zone).epochSeconds

    fun plusDays(date: LocalDate, days: Int): LocalDate = date.plus(days, DateTimeUnit.DAY)

    /** Tue 22 Dec */
    fun dateText(d: LocalDate): String = "${short(d.dayOfWeek.name)} ${d.day} ${short(d.month.name)}"

    private fun short(name: String) = name.take(1) + name.drop(1).take(2).lowercase()

    /** "08:15 today", "08:15 tomorrow", "08:15 Tue 22 Dec". */
    fun whenText(epochSec: Long, now: Long = nowEpoch()): String {
        val day = local(epochSec).date
        val today = local(now).date
        return clock(epochSec) + " " + when (day) {
            today -> "today"
            plusDays(today, 1) -> "tomorrow"
            else -> dateText(day)
        }
    }

    /** 14:05 */
    fun clock(epochSec: Long): String {
        val t = local(epochSec)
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
