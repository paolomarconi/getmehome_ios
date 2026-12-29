package ie.getmehome.data

import ie.getmehome.platform.aesCbcEncrypt
import ie.getmehome.platform.hmacSha256
import ie.getmehome.platform.randomBytes
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Hides a shared trip's positions from everyone without its link, our server included: AES-256-CBC, then HMAC-SHA256
 * over the trip's id and the result. The key is made here and goes only into the link, after the "#", which browsers
 * keep to themselves. The follow page (server/app/site/trip/trip.js in the Android repository) and the Android app use
 * the same steps.
 */
@OptIn(ExperimentalEncodingApi::class)
object TripCrypto {
    private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    fun newKey(): ByteArray = randomBytes(32)
    fun text(bytes: ByteArray): String = base64.encode(bytes)
    fun bytes(text: String): ByteArray = base64.decode(text)

    fun encrypt(key: ByteArray, tripId: String, message: String, iv: ByteArray = randomBytes(16)): String {
        val body = iv + aesCbcEncrypt(hmacSha256(key, "encrypt".encodeToByteArray()), iv, message.encodeToByteArray())
        return text(body + hmacSha256(hmacSha256(key, "check".encodeToByteArray()), tripId.encodeToByteArray() + body))
    }
}
