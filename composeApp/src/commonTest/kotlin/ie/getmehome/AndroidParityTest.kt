package ie.getmehome

import ie.getmehome.data.BikeStation
import ie.getmehome.data.City
import ie.getmehome.data.Cycling
import ie.getmehome.data.FareCategory
import ie.getmehome.data.FavouriteRoutes
import ie.getmehome.data.LatLon
import ie.getmehome.data.RouteInfo
import ie.getmehome.data.Stadia
import ie.getmehome.ui.VehicleLook
import ie.getmehome.ui.formatDistance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** The Android app's tests for the logic both apps share, so the two keep giving the same answers. */
class AndroidParityTest {
    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test fun routeIsReadInMetresAndSeconds() {
        // The line is Google's documented example, whose five decimals become six here.
        val r = Stadia.parseRoute(json(
            """{"trip":{"status":0,"summary":{"length":1.234,"time":601.4},"legs":[{"shape":"_p~iF~ps|U_ulLnnqC","maneuvers":[
                {"type":1,"instruction":"Walk north.","length":0.2,"time":100},
                {"type":40,"instruction":"Take the stairs.","length":0.01,"time":20},
                {"type":15,"instruction":"Turn left onto Pearse Street.","length":1.024,"time":481},
                {"type":4,"instruction":"You have arrived at your destination.","length":0,"time":0}]}]}}""",
        ))!!
        assertEquals(1234, r.distanceM)
        assertEquals(11, r.minutes)
        assertTrue(r.hasSteps)
        assertEquals(listOf("depart", "steps", "left", "arrive"), r.steps.map { it.maneuver })
        assertEquals("Turn left onto Pearse Street", r.steps[2].text)
        assertEquals(1024, r.steps[2].distanceM)
        assertEquals(listOf(LatLon(3.85, -12.02), LatLon(4.07, -12.095)), r.line)
        assertNull(Stadia.parseRoute(json("""{"error":"No path"}""")))
    }

    @Test fun instructionsReadNaturally() {  // real replies from Stadia
        assertEquals("Turn left onto Merrion Square North", Stadia.plainer("Turn left onto Merrion Square North/R118. Continue on R118."))
        assertEquals("Keep right to take Merrion Street Lower", Stadia.plainer("Keep right to take Merrion Street Lower/R815."))
        assertEquals("Turn left onto the crossing", Stadia.plainer("Turn left onto the crosswalk."))
        assertEquals("Keep right to take the path", Stadia.plainer("Keep right to take the walkway."))
        assertEquals("Cycle north on New Square", Stadia.plainer("Bike north on New Square."))
        assertEquals("Turn right onto R118", Stadia.plainer("Turn right onto R118."))
    }

    private fun dock(id: String, lat: Double, bikes: Int, spaces: Int, open: Boolean = true) =
        BikeStation(id, id, lat, -6.2600, bikes, spaces, open)

    @Test fun docksNeedABikeAtOneEndAndASpaceAtTheOther() {
        val from = LatLon(53.3400, -6.2600)
        val to = LatLon(53.3600, -6.2600)
        val stations = listOf(
            dock("empty", 53.3401, 0, 20), dock("closed", 53.3402, 5, 5, open = false), dock("start", 53.3420, 4, 0),
            dock("full", 53.3599, 20, 0), dock("end", 53.3580, 0, 6),
        )
        val d = Cycling.docks(stations, from, to)!!
        assertEquals("start" to "end", d.start.id to d.end.id)
        assertEquals(4, d.walkStartMin)  // 221 m in a straight line
        assertNull(Cycling.docks(stations.filter { it.id != "end" }, from, to))
        assertNull(Cycling.docks(listOf(dock("far", 53.3500, 5, 5)), from, to))
    }

    @Test fun cyclingIsOfferedOnlyForSensibleDistances() {
        val home = LatLon(53.3498, -6.2603)
        assertFalse(Cycling.isSensible(home, LatLon(53.3510, -6.2603)))
        assertTrue(Cycling.isSensible(home, LatLon(53.3850, -6.2603)))
        assertFalse(Cycling.isSensible(home, LatLon(53.6000, -6.2603)))
        assertEquals(19, Cycling.roughMinutes(home, LatLon(53.3850, -6.2603)))
    }

    @Test fun sameNumberFromTwoOperatorsIsTwoFavourites() {
        val goAhead = RouteInfo("03C_120_e_a", "120", "", "Go-Ahead Ireland", null, null)
        val dublinBus = RouteInfo("1_120_c_a", "120", "", "Dublin Bus", null, null)
        assertNotEquals(FavouriteRoutes.key(goAhead), FavouriteRoutes.key(dublinBus))
        assertEquals(FavouriteRoutes.key(dublinBus), FavouriteRoutes.key(dublinBus.copy(gtfsId = "2_120_x_b")))  // a new timetable
        assertEquals("120", FavouriteRoutes.number(FavouriteRoutes.key(goAhead)))
        assertEquals("Go-Ahead Ireland", FavouriteRoutes.operator(FavouriteRoutes.key(goAhead)))
    }

    private val birmingham1 = RouteInfo("a", "1", "Acocks Green – City", "West Midlands Bus", null, null,
        alsoAgencies = listOf("National Express"), sharesNumber = true)
    private val wolverhampton1 = RouteInfo("b", "1", "Dudley – Wolverhampton", "West Midlands Bus", null, null, sharesNumber = true)
    private val both = listOf(birmingham1, wolverhampton1)

    @Test fun differentRoutesWithOneNumberAndOperatorAreTwoFavourites() {
        val saved = FavouriteRoutes.key(birmingham1)
        assertNotEquals(saved, FavouriteRoutes.key(wolverhampton1))
        assertEquals("1", FavouriteRoutes.number(saved))
        assertEquals("West Midlands Bus", FavouriteRoutes.operator(saved))
        assertEquals(listOf(saved), FavouriteRoutes.upgrade(listOf(saved), both))
    }

    @Test fun favouritesFollowRoutesThatAreJoinedOrSplit() {
        assertEquals(listOf(FavouriteRoutes.key(birmingham1)), FavouriteRoutes.upgrade(listOf("1\tNational Express"), both))
        assertEquals(both.map(FavouriteRoutes::key), FavouriteRoutes.upgrade(listOf("1\tWest Midlands Bus"), both))
        for (kept in listOf("1\tWest Midlands Bus\tSomewhere else", "999\tDublin Bus")) {
            assertEquals(listOf(kept), FavouriteRoutes.upgrade(listOf(kept), both))
        }
    }

    @Test fun londonPlansJourneysWithAdultFares() {
        assertTrue(City.LONDON.hasJourneyPlanner)
        assertEquals("Adult pay as you go fares", City.LONDON.fareLabel(FareCategory.CHILD))
        assertEquals("Child Leap fares", City.DUBLIN.fareLabel(FareCategory.CHILD))
        assertEquals(setOf("bus", "tube", "rail"), City.LONDON.modes.map { it.serverName }.toSet())
    }

    @Test fun trainLabelsFitOnATrain() {
        assertEquals(listOf("VIC", "H&C", "DLR"), listOf("Victoria", "Hammersmith & City", "DLR").map(VehicleLook::trainLabel))
    }

    @Test fun distances() {
        assertEquals(listOf("850 m", "1.0 km", "1.2 km", "12.0 km"), listOf(850, 1000, 1234, 11_960).map(::formatDistance))
    }
}
