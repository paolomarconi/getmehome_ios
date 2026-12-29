package ie.getmehome.platform

import ie.getmehome.data.Tip
import ie.getmehome.data.TipJar

/** A pretend shop with example prices, so the tip card can be tried. Nothing is charged. */
actual class TipStore actual constructor(private val jar: TipJar) {
    actual fun load(productIds: List<String>) = jar.onLoaded(
        listOf(Tip("GetMeHomeSmall", "Coffee Tip", "€2.99"), Tip("GetMeHomeMed", "Sandwich Tip", "€5.99"), Tip("GetMeHomeLge", "Lunch Tip", "€9.99")),
    )

    actual fun buy(productId: String) = jar.onPaid()
}
