package ie.getmehome

import ie.getmehome.data.Tip
import ie.getmehome.data.TipJar
import ie.getmehome.data.TipJar.Status
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TipJarTest {
    private val jar = TipJar()
    private val small = Tip("GetMeHomeSmall", "Coffee Tip", "€1")
    private val large = Tip("GetMeHomeLge", "Lunch Tip", "€3")

    @Test fun showsTipsSmallestFirstAndSkipsMissingOnes() {
        jar.onLoaded(listOf(large, Tip("something_else", "Other", "€9"), small))
        assertEquals(listOf(small, large), jar.tips.value)
        assertEquals(Status.Ready, jar.status.value)
    }

    @Test fun saysSoWhenTheStoreHasNoTips() {
        jar.onLoaded(emptyList())
        assertIs<Status.Unavailable>(jar.status.value)
    }

    @Test fun openingTheCardAgainClearsAnOldMessage() {
        jar.onLoaded(listOf(small))
        jar.onFailed()
        assertIs<Status.Problem>(jar.status.value)
        jar.load()
        assertEquals(Status.Ready, jar.status.value)
    }

    @Test fun aLatePaymentBeforeTheCardOpensStillLetsTipsLoad() {
        jar.onPaid()
        jar.load()
        assertEquals(Status.Ready, jar.status.value)
        assertEquals(3, jar.tips.value.size)
    }
}
