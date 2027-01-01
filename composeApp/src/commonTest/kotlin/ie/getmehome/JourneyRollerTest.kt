package ie.getmehome

import ie.getmehome.data.FareEstimate
import ie.getmehome.data.JourneyOption
import ie.getmehome.ui.comparedWithBest
import kotlin.test.Test
import kotlin.test.assertEquals

class JourneyRollerTest {
    private fun trip(leave: Int, arrive: Int) =
        JourneyOption("x", emptyList(), leave * 60L, arrive * 60L, arrive - leave, 0, 0, 1, FareEstimate(2.0, false, "€2.00"), emptyList())

    @Test fun saysHowMuchSoonerOrLaterItArrives() {
        val best = trip(904, 958)
        assertEquals("12 min earlier", comparedWithBest(trip(890, 946), best))
        assertEquals("8 min later", comparedWithBest(trip(910, 966), best))
        assertEquals("1 h later", comparedWithBest(trip(910, 1018), best))
        assertEquals("2 h 5 min later", comparedWithBest(trip(1030, 1083), best))
        assertEquals("Leaves later", comparedWithBest(trip(910, 958), best))
        // By the clock times shown, not by the seconds between them.
        val seconds = best.copy(arriveEpoch = best.arriveEpoch + 50)
        assertEquals("1 min later", comparedWithBest(best.copy(arriveEpoch = best.arriveEpoch + 60), seconds))
    }
}
