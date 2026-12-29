package ie.getmehome.platform

import ie.getmehome.data.Tip
import ie.getmehome.data.TipJar
import platform.Foundation.NSError
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.StoreKit.SKErrorDomain
import platform.StoreKit.SKErrorCode
import platform.StoreKit.SKPayment
import platform.StoreKit.SKPaymentQueue
import platform.StoreKit.SKPaymentTransaction
import platform.StoreKit.SKPaymentTransactionObserverProtocol
import platform.StoreKit.SKPaymentTransactionState
import platform.StoreKit.SKProduct
import platform.StoreKit.SKProductsRequest
import platform.StoreKit.SKProductsRequestDelegateProtocol
import platform.StoreKit.SKProductsResponse
import platform.StoreKit.SKRequest
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Tips through StoreKit's original API: the newer one (StoreKit 2) can only be called from Swift. */
actual class TipStore actual constructor(private val jar: TipJar) {
    private var products = emptyMap<String, SKProduct>()

    // StoreKit holds its delegates weakly, so these must stay referenced here.
    private var request: SKProductsRequest? = null
    private val answers = ProductAnswers(::loaded) {
        request = null
        jar.onUnavailable("The App Store couldn't load the tips. Check your connection and try again.")
    }
    private val payments = PaymentObserver(jar)

    init {
        SKPaymentQueue.defaultQueue().addTransactionObserver(payments)
    }

    actual fun load(productIds: List<String>) {
        if (!SKPaymentQueue.canMakePayments()) {
            jar.onUnavailable("In-app purchases are turned off on this iPhone.")
            return
        }
        request = SKProductsRequest(productIdentifiers = productIds.toSet()).also {
            it.delegate = answers
            it.start()
        }
    }

    actual fun buy(productId: String) {
        val product = products[productId] ?: return jar.onFailed()
        SKPaymentQueue.defaultQueue().addPayment(SKPayment.paymentWithProduct(product))
    }

    private fun loaded(found: List<SKProduct>) {
        request = null
        products = found.associateBy { it.productIdentifier }
        jar.onLoaded(found.map { Tip(it.productIdentifier, it.localizedTitle, it.priceText()) })
    }

    private fun SKProduct.priceText(): String {
        val format = NSNumberFormatter()
        format.numberStyle = NSNumberFormatterCurrencyStyle
        format.locale = priceLocale
        return format.stringFromNumber(price).orEmpty()
    }
}

/** StoreKit may answer on any thread; the answers are passed on on the main one. */
private class ProductAnswers(
    private val loaded: (List<SKProduct>) -> Unit,
    private val failed: () -> Unit,
) : NSObject(), SKProductsRequestDelegateProtocol {
    override fun productsRequest(request: SKProductsRequest, didReceiveResponse: SKProductsResponse) {
        val found = didReceiveResponse.products.filterIsInstance<SKProduct>()
        dispatch_async(dispatch_get_main_queue()) { loaded(found) }
    }

    override fun request(request: SKRequest, didFailWithError: NSError) {
        dispatch_async(dispatch_get_main_queue()) { failed() }
    }
}

/** Every finished payment must be marked as finished, or Apple hands it over again at each launch. */
private class PaymentObserver(private val jar: TipJar) : NSObject(), SKPaymentTransactionObserverProtocol {
    override fun paymentQueue(queue: SKPaymentQueue, updatedTransactions: List<*>) {
        updatedTransactions.filterIsInstance<SKPaymentTransaction>().forEach { t ->
            when (t.transactionState) {
                SKPaymentTransactionState.SKPaymentTransactionStatePurchased -> {
                    queue.finishTransaction(t)
                    jar.onPaid()
                }
                SKPaymentTransactionState.SKPaymentTransactionStateFailed -> {
                    val error = t.error
                    queue.finishTransaction(t)
                    if (error?.domain == SKErrorDomain && error.code == SKErrorCode.SKErrorPaymentCancelled.value) jar.onCancelled() else jar.onFailed()
                }
                SKPaymentTransactionState.SKPaymentTransactionStateDeferred -> jar.onPending()
                // Tips are consumables, which are never restored; finished in case one arrives.
                SKPaymentTransactionState.SKPaymentTransactionStateRestored -> queue.finishTransaction(t)
                else -> Unit // on its way
            }
        }
    }
}
