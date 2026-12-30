package ie.getmehome.data

/** What "Share the app" in Settings sends. Not to be confused with [TripSharing], which shares where you are. */
object AppInvite {
    const val SUBJECT = "Get Me Home! app"
    /** The Irish listing, as on the website. Without a country the link means the US store, where the app isn't listed: page not found. */
    const val APP_STORE = "https://apps.apple.com/ie/app/id6851111853"

    /**
     * Friends with another kind of phone get the website, which links to every store: Apple's review rules
     * (2.3.10) don't want other phone systems named in an iPhone app.
     */
    val message: String =
        "I use Get Me Home! for live buses and trains and the quickest way home. It's free:\n\n" +
            "iPhone: $APP_STORE\n" +
            "Any other phone: ${AppConfig.WEBSITE_URL}"
}
