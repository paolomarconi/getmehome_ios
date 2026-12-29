package ie.getmehome.platform

import ie.getmehome.data.LatLon
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.CCRandomGenerateBytes
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCHmacAlgSHA256
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCSuccess
import platform.CoreLocation.CLActivityTypeOtherNavigation
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.Foundation.NSError
import platform.Foundation.timeIntervalSinceNow
import platform.LinkPresentation.LPLinkMetadata
import platform.UIKit.UIActivityItemSourceProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowLevelNormal
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import platform.posix.size_tVar

/** What "Share my trip" needs from the iPhone: following the position in the background, encryption and the share sheet. */

/**
 * Follows the position while a trip is shared. With "While Using the App" permission, iOS lets this go on in the background
 * because it starts on screen, the app has the location background mode (Info.plist) and the blue sign shows.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class Follower(private val onFix: (Fix) -> Unit, private val onRefused: () -> Unit) : NSObject(), CLLocationManagerDelegateProtocol {
    private val manager = CLLocationManager()

    fun start() {
        manager.delegate = this
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.activityType = CLActivityTypeOtherNavigation
        manager.pausesLocationUpdatesAutomatically = false  // a bus stuck in traffic must not end the trip
        manager.allowsBackgroundLocationUpdates = true
        manager.showsBackgroundLocationIndicator = true
        manager.startUpdatingLocation()
    }

    fun stop() {
        manager.stopUpdatingLocation()
        manager.allowsBackgroundLocationUpdates = false
        manager.delegate = null
    }

    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        when (manager.authorizationStatus) {
            kCLAuthorizationStatusNotDetermined, kCLAuthorizationStatusAuthorizedWhenInUse, kCLAuthorizationStatusAuthorizedAlways -> Unit
            else -> onRefused()
        }
    }

    @ObjCSignatureOverride
    override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
        val loc = didUpdateLocations.lastOrNull() as? CLLocation ?: return
        if (loc.horizontalAccuracy < 0) return  // iOS's way of saying it isn't valid
        val age = (-loc.timestamp.timeIntervalSinceNow).toLong().coerceAtLeast(0)
        loc.coordinate.useContents { onFix(Fix(LatLon(latitude, longitude), loc.horizontalAccuracy.toInt(), age)) }
    }

    /** No position just now, as in a tunnel. iOS keeps trying. */
    @ObjCSignatureOverride
    override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) = Unit
}

private var follower: Follower? = null

actual fun followLocation(onFix: (Fix) -> Unit, onRefused: () -> Unit) {
    stopFollowing()
    follower = Follower(onFix, onRefused).also { it.start() }
}

actual fun stopFollowing() {
    follower?.stop()
    follower = null
}

/** The message, with a title for the apps that have one (Mail's subject) and for the top of the share sheet. */
private class Message(private val text: String, private val subject: String) : NSObject(), UIActivityItemSourceProtocol {
    override fun activityViewControllerPlaceholderItem(activityViewController: UIActivityViewController): Any = text

    @ObjCSignatureOverride
    override fun activityViewController(activityViewController: UIActivityViewController, itemForActivityType: String?): Any? = text

    @ObjCSignatureOverride
    override fun activityViewController(activityViewController: UIActivityViewController, subjectForActivityType: String?): String = subject

    @OptIn(ExperimentalForeignApi::class)
    override fun activityViewControllerLinkMetadata(activityViewController: UIActivityViewController): objcnames.classes.LPLinkMetadata? =
        LPLinkMetadata().apply { setTitle(subject) } as objcnames.classes.LPLinkMetadata  // UIKit's name for the same class
}

/**
 * Shown from the app's main window, not the key window: Compose puts panels and dialogs in a window of their own, above the
 * normal level, and takes it away when they close. A share sheet opened from there would vanish with the panel.
 */
actual fun shareText(text: String, subject: String): Boolean {
    val main = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>()
        .flatMap { it.windows.filterIsInstance<UIWindow>() }
        .firstOrNull { it.windowLevel == UIWindowLevelNormal && !it.hidden && it.rootViewController != null }
    var top = main?.rootViewController ?: return false
    while (true) top = top.presentedViewController ?: break
    top.presentViewController(UIActivityViewController(activityItems = listOf(Message(text, subject)), applicationActivities = null), animated = true, completion = null)
    return true
}

@OptIn(ExperimentalForeignApi::class)
actual fun randomBytes(count: Int): ByteArray = ByteArray(count).also { bytes ->
    val status = bytes.usePinned { CCRandomGenerateBytes(it.addressOf(0), count.convert()) }
    check(status == kCCSuccess) { "No random numbers ($status)" }
}

@OptIn(ExperimentalForeignApi::class)
actual fun aesCbcEncrypt(key: ByteArray, iv: ByteArray, message: ByteArray): ByteArray = memScoped {
    val out = ByteArray(message.size + 16)
    val written = alloc<size_tVar>()
    val status = key.usePinned { k ->
        iv.usePinned { i ->
            message.usePinned { m ->
                out.usePinned { o ->
                    CCCrypt(
                        kCCEncrypt, kCCAlgorithmAES, kCCOptionPKCS7Padding, k.addressOf(0), key.size.convert(), i.addressOf(0),
                        m.addressOf(0), message.size.convert(), o.addressOf(0), out.size.convert(), written.ptr,
                    )
                }
            }
        }
    }
    check(status == kCCSuccess) { "Couldn't encrypt ($status)" }
    out.copyOf(written.value.toInt())
}

@OptIn(ExperimentalForeignApi::class)
actual fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray = ByteArray(32).also { out ->
    key.usePinned { k ->
        message.usePinned { m ->
            out.usePinned { o ->
                CCHmac(kCCHmacAlgSHA256, k.addressOf(0), key.size.convert(), m.addressOf(0), message.size.convert(), o.addressOf(0))
            }
        }
    }
}
