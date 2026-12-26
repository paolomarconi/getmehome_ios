package ie.getmehome

import ie.getmehome.data.Announcement
import ie.getmehome.data.Announcements
import ie.getmehome.data.FareEstimate
import ie.getmehome.data.JourneyOption
import ie.getmehome.data.LegView
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.StopInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

/** The Android app's tests for service announcements. */
class AnnouncementsTest {
    private val now = 1_798_265_000L // Saturday 26 December 2026, 06:03
    private val day = 86_400L

    private val city = Announcements.parse(Json.parseToJsonElement("""
        {"at": $now, "announcements": [
          {"id": "a", "title": "Diversion", "text": "Via the quays", "url": null, "periods": [[${now - 60}, ${now + 60}]]},
          {"id": "b", "title": "Stop closed", "text": "Use the next stop", "url": "https://example.org", "periods": []},
          {"id": "c", "title": "Sunday service", "text": "On New Year's Day", "periods": [[${now + 6 * day}, ${now + 7 * day}]]}],
         "routes": {"39": [0, 2]}, "stops": {"S1": [1]}}""").jsonObject)

    private fun titles(option: JourneyOption) = city.forJourney(option).map { it.announcement.title }

    private fun ride(dep: Long, own: List<Announcement> = emptyList(), stop: String = "S9") = LegView.Ride(
        route = RouteInfo("39", "39", "", "Dublin Bus", null, null), headsign = "Ongar",
        from = StopInfo(stop, "", "College Street", 0.0, 0.0), to = null,
        depEpoch = dep, arrEpoch = dep + 600, stops = 5, announcements = own,
    )

    private fun journey(vararg legs: LegView) =
        JourneyOption("x", emptyList(), now, now + 600, 10, 0, 0, 1, FareEstimate(2.0, false, "€2.00"), legs.toList())

    @Test fun aRouteShowsWhatAppliesNowNotWhatIsDaysAway() {
        assertEquals(listOf("Diversion"), city.forRoute("39", now).map { it.announcement.title })
        assertEquals(listOf("Sunday service"), city.forRoute("39", now + 5 * day + 3600).map { it.announcement.title })
        assertTrue(city.forRoute("40", now).isEmpty())
    }

    @Test fun noDatesMeansUntilFurtherNotice() {
        assertEquals("Stop closed", city.forStop("S1", now + 300 * day).single().announcement.title)
    }

    @Test fun aPlannedJourneyUsesTheTimeOfTheRide() {
        assertEquals(listOf("Diversion"), titles(journey(ride(now))))
        assertEquals(listOf("Sunday service"), titles(journey(ride(now + 6 * day + 60))))
        assertTrue(titles(journey(LegView.Walk(5, 300, "home"))).isEmpty())
    }

    @Test fun theSameNoticeFromThePlannerAndTheCityListIsShownOnceWithWhatItIsAbout() {
        val own = listOf(Announcement("Planned works", "Via the quays"), Announcement("Planned works", "Lift out of order"))
        val listed = city.forJourney(journey(ride(now, own, stop = "S1")))
        assertEquals(listOf("Via the quays", "Lift out of order", "Use the next stop"), listed.map { it.announcement.text })
        assertEquals(listOf(listOf("Route 39"), listOf("Route 39"), listOf("College Street")), listed.map { it.about })
    }

    @Test fun datesAreWrittenOut() {
        val end = 1_798_653_600L // Wednesday 30 December, 18:00
        assertEquals("Until Wed 30 Dec, 18:00", Announcement("", "", null, listOf(now - 60 to end)).datesText(now))
        assertEquals("From Wed 30 Dec, 18:00", Announcement("", "", null, listOf(end to null)).datesText(now))
        assertNull(Announcement("", "").datesText(now))
    }
}
