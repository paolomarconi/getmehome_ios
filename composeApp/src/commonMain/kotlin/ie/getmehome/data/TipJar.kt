package ie.getmehome.data

import ie.getmehome.platform.TipStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One tip as the App Store offers it, with its name there and the price in the user's currency. */
data class Tip(val productId: String, val title: String, val price: String)

/**
 * "Buy me a coffee" tips, paid through Apple's in-app purchase. Tips unlock nothing: each is a consumable, so it
 * can be bought again. The products must exist in App Store Connect (the app > In-App Purchases) with [PRODUCTS]' ids.
 */
class TipJar(openStore: (TipJar) -> TipStore = ::TipStore) {
    companion object {
        /** Smallest first, the order they're shown in. */
        val PRODUCTS = listOf("GetMeHomeSmall", "GetMeHomeMed", "GetMeHomeLge")
    }

    sealed interface Status {
        data object Idle : Status
        data object Loading : Status
        data class Unavailable(val reason: String) : Status
        data object Ready : Status
        /** Apple's payment sheet is open. */
        data object Paying : Status
        data object Thanks : Status
        /** Waiting for someone else's approval, e.g. a parent's (Ask to Buy). */
        data object Pending : Status
        data class Problem(val message: String) : Status
    }

    private val _tips = MutableStateFlow<List<Tip>>(emptyList())
    val tips: StateFlow<List<Tip>> = _tips.asStateFlow()

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()

    // Opened with the app, not with the card: Apple hands over payments left unfinished last time at launch.
    private val store = openStore(this)

    /** Loads the tips and prices. Called each time the card is shown, which also clears an old message. */
    fun load() {
        if (_status.value == Status.Loading || _status.value == Status.Paying) return
        if (_tips.value.isNotEmpty()) { _status.value = Status.Ready; return }
        _status.value = Status.Loading
        store.load(PRODUCTS)
    }

    /** Opens Apple's payment sheet for [tip]. */
    fun buy(tip: Tip) {
        if (_status.value == Status.Paying) return
        _status.value = Status.Paying
        store.buy(tip.productId)
    }

    // The store's answers.

    fun onLoaded(found: List<Tip>) {
        _tips.value = found.filter { it.productId in PRODUCTS }.sortedBy { PRODUCTS.indexOf(it.productId) }
        _status.value = if (_tips.value.isEmpty()) Status.Unavailable("Tips aren't available right now.") else Status.Ready
    }

    fun onUnavailable(reason: String) { _status.value = Status.Unavailable(reason) }
    fun onPaid() { _status.value = Status.Thanks }
    fun onPending() { _status.value = Status.Pending }
    fun onCancelled() { _status.value = Status.Ready }
    fun onFailed() { _status.value = Status.Problem("The payment didn't go through.") }
}
