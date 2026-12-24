package ie.getmehome

import com.russhwolf.settings.MapSettings
import ie.getmehome.data.City
import ie.getmehome.data.JourneyPoint
import ie.getmehome.data.LatLon
import ie.getmehome.data.Prefs
import ie.getmehome.data.SavedJourney
import ie.getmehome.data.Time
import ie.getmehome.data.TimeMode
import ie.getmehome.data.TransitMode
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JourneysTest {
    private fun at(day: Int, hour: Int, minute: Int, month: Int = 12) = Time.epoch(LocalDate(2026, month, day), LocalTime(hour, minute))
    private val work = JourneyPoint(JourneyPoint.Kind.PLACE, "Work, Dublin 2", 53.34, -6.25)

    @Test fun pastTimesMoveToTheNextDayTheyAreAhead() {
        val j = SavedJourney(to = work, timeEpoch = at(1, 8, 15))
        assertEquals(at(1, 8, 15), j.effectiveTime(at(1, 8, 0)))
        assertEquals(at(24, 8, 15), j.effectiveTime(at(24, 7, 0)))
        assertEquals(at(25, 8, 15), j.effectiveTime(at(24, 9, 0)))
        assertNull(j.copy(timeMode = TimeMode.NOW).effectiveTime(at(24, 9, 0)))
    }

    @Test fun clockTimeSurvivesTheClocksChanging() {
        val summer = SavedJourney(to = work, timeEpoch = at(1, 8, 15, month = 7))
        assertEquals("Leave at 08:15 today", summer.whenText(at(24, 7, 0)))
    }

    @Test fun timesReadNaturally() {
        val now = at(24, 12, 0)
        assertEquals("18:00 today", Time.whenText(at(24, 18, 0), now))
        assertEquals("08:05 tomorrow", Time.whenText(at(25, 8, 5), now))
        assertEquals("08:05 Tue 29 Dec", Time.whenText(at(29, 8, 5), now))
    }

    @Test fun defaultTimeIsTheNextQuarterHour() {
        assertEquals(at(24, 12, 15), SavedJourney.defaultTime(at(24, 12, 5) + 30))
        assertEquals(at(24, 12, 30), SavedJourney.defaultTime(at(24, 12, 6)))
    }

    @Test fun journeysAreKeptPerCity() {
        val settings = MapSettings()
        val j = SavedJourney(name = "To work", from = JourneyPoint.HOME, to = work, timeMode = TimeMode.ARRIVE,
            timeEpoch = at(24, 9, 0), modes = setOf(TransitMode.LUAS))
        Prefs(settings).apply {
            setActiveCity(City.DUBLIN)
            saveJourney(j.copy(name = "Old name"))
            saveJourney(j)
        }
        val reopened = Prefs(settings)
        assertEquals(listOf(j), reopened.journeys.value)
        reopened.setActiveCity(City.CORK)
        assertTrue(reopened.journeys.value.isEmpty())
        reopened.setActiveCity(City.DUBLIN)
        reopened.deleteJourney(j.id)
        assertTrue(Prefs(settings).journeys.value.isEmpty())
    }

    @Test fun damagedJourneysAreSkipped() {
        assertTrue(SavedJourney.listFromJson("not json").isEmpty())
        assertTrue(SavedJourney.listFromJson("""[{"id":"a","from":{"kind":"HOME"}},{"from":{"kind":"PLACE"},"to":{"kind":"HOME"}}]""").isEmpty())
    }

    @Test fun planningReplacesTheScreensOpenOnTheSameJourney() {
        val nav = Navigator()
        val j = SavedJourney.fromMap(LatLon(53.3, -6.2), asStart = false)
        nav.open(Screen.EditJourney(j))
        nav.planJourney(j.copy(name = "A"))
        nav.open(Screen.EditJourney(j.copy(name = "A")))
        nav.planJourney(j.copy(name = "B"))
        assertEquals(listOf<Screen>(Screen.Journey(j.copy(name = "B"))), nav.stack.toList())
    }
}
