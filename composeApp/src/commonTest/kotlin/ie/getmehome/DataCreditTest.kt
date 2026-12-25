package ie.getmehome

import ie.getmehome.data.City
import kotlin.test.Test
import kotlin.test.assertTrue

/** The data licences ask for this wording in the app. */
class DataCreditTest {
    @Test
    fun londonCarriesTfLsWording() {
        for (text in listOf(
            "Powered by TfL Open Data",
            "Contains OS data © Crown copyright and database rights 2016",
            "Geomni UK Map data © and database rights 2019",
        )) assertTrue(text in City.LONDON.dataCredit, text)
    }

    @Test
    fun irishCitiesCreditAndLinkTheNta() {
        for (c in listOf(City.DUBLIN, City.CORK, City.LIMERICK, City.GALWAY, City.WATERFORD)) {
            assertTrue("National Transport Authority / Transport for Ireland, CC BY 4.0" in c.dataCredit, c.label)
            assertTrue("\"as is\" and isn't responsible for any errors or inaccuracies" in c.dataCredit, c.label)
            assertTrue(c.dataLink?.second == "https://www.nationaltransport.ie/", c.label)
        }
    }
}
