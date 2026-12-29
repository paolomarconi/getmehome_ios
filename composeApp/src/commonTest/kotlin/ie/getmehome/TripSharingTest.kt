package ie.getmehome

import ie.getmehome.data.LatLon
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.SharedTrip
import ie.getmehome.data.TransitRepository
import ie.getmehome.data.TripAbout
import ie.getmehome.data.dbl
import ie.getmehome.data.str
import ie.getmehome.data.TripCrypto
import ie.getmehome.data.TripSharing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.Test

class TripSharingTest {
    /** The same example as server/tests/test_trips.py and the Android app's tests, so the follow page can read all three. */
    @Test fun encryptsAsTheFollowPageExpects() {
        val key = ByteArray(32) { it.toByte() }
        val iv = ByteArray(16) { it.toByte() }
        assertEquals(
            "AAECAwQFBgcICQoLDA0OD68WLARyzvqgkD76A3GszaWpImPaV1vYnkvBpQaqV6tKvlPL9KuYheySJzAesCZg9g",
            TripCrypto.encrypt(key, "6b0000001234567890123456789012", "{\"lat\":53.35}", iv),
        )
    }

    @Test fun neverSendsTheSameThingTwiceTheSameWay() {
        val key = TripCrypto.newKey()
        assertEquals(43, TripCrypto.text(key).length)
        assertNotEquals(TripCrypto.encrypt(key, "id", "same"), TripCrypto.encrypt(key, "id", "same"))
    }

    @Test fun messageHasOnlyWhatIsKnown() {
        val plain = Json.parseToJsonElement(SharedTrip.message(LatLon(53.3498123, -6.2603456), 12, 1000, TripAbout())).jsonObject
        assertEquals(setOf("lat", "lon", "acc", "at"), plain.keys)
        assertEquals(53.34981, plain.dbl("lat"), 1e-9)
        val full = Json.parseToJsonElement(SharedTrip.message(LatLon(53.3, -6.2), 12, 1000, TripAbout("the 46A to Dún Laoghaire", "home", 2000))).jsonObject
        assertEquals("the 46A to Dún Laoghaire", full.str("title"))
    }

    @Test fun aTripSurvivesTheAppBeingClosed() {
        for (about in listOf(TripAbout(), TripAbout("the 7", "Work", 5000))) {
            val trip = SharedTrip("id", "token", "key", "https://example.org/trip/id#key", 9000, 2, about)
            assertEquals(trip, SharedTrip.fromJson(trip.toJson()))
            assertEquals(8998, trip.endsAtHere)
        }
        assertEquals(null, SharedTrip.fromJson("not json"))
        assertFalse(SharedTrip("a", "b", "c", "d", Long.MAX_VALUE, 0, TripAbout()).isOver)
    }

    @Test fun suggestsAnHourForLongerTrips() {
        assertEquals(30, TripSharing.suggestedMinutes(null, 0))
        assertEquals(30, TripSharing.suggestedMinutes(20 * 60, 0))
        assertEquals(60, TripSharing.suggestedMinutes(40 * 60, 0))
    }

    @Test fun saysWhatWasPutInThePanel() {
        val planned = TripAbout("the 46A to Dún Laoghaire", "home", 5000)
        assertEquals(planned, planned.with("the 46A to Dún Laoghaire", " Home "))
        assertEquals(TripAbout("the 7", "home"), planned.with("the 7", "home"))  // the due time was the 46A's
        assertEquals(TripAbout(null, "Aoife's house"), planned.with(null, "Aoife's house"))
        assertEquals(TripAbout(), TripAbout().with(null, " "))
    }

    @Test fun theMessageHasTheDestinationAndRoute() {
        fun said(title: String?, to: String?) = TripAbout(title, to).invitation("LINK", "16:39")
        assertEquals("I'm going home, taking the 46A. Follow me on a map until 16:39: LINK", said("the 46A", "home"))
        assertEquals("I'm going to Work. Follow me on a map until 16:39: LINK", said(null, "Work"))
        assertEquals("I'm taking the Green tram. Follow me on a map until 16:39: LINK", said("the Green tram", null))
        assertEquals("Follow my trip on a map until 16:39: LINK", said(null, null))
    }

    @Test fun aBusyStreetDoesNotHideTheTram() {
        fun route(name: String, type: Int, id: String = name) = RouteInfo(id, name, "", "", null, null, type)
        val offered = TransitRepository.offered((1..14).map { route("$it", 3) } + route("1", 3, "other way") + route("Green", 0))
        assertEquals((1..10).map { "$it" } + "Green", offered.map { it.shortName })
    }

    @Test fun theTitleSaysWhoAndHasNoLink() {
        assertEquals("Aoife is sharing their journey from Get Me Home!", TripSharing.subject(" Aoife "))
        assertEquals("I'm sharing my journey from Get Me Home!", TripSharing.subject(" "))
    }
}
