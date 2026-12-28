package ie.getmehome.platform

import ie.getmehome.data.BackupProblem
import ie.getmehome.data.BackupStore
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import platform.CloudKit.accountStatusWithCompletionHandler
import platform.CloudKit.CKAccountStatusAvailable
import platform.CloudKit.CKContainer
import platform.CloudKit.CKErrorNetworkFailure
import platform.CloudKit.CKErrorNetworkUnavailable
import platform.CloudKit.CKErrorNotAuthenticated
import platform.CloudKit.CKErrorQuotaExceeded
import platform.CloudKit.CKErrorUnknownItem
import platform.CloudKit.CKRecord
import platform.CloudKit.CKRecordID
import platform.CloudKit.CKRecordValueProtocol
import platform.CloudKit.deleteRecordWithID
import platform.CloudKit.encryptedValues
import platform.CloudKit.fetchRecordWithID
import platform.CloudKit.privateCloudDatabase
import platform.CloudKit.saveRecord
import platform.Foundation.create
import platform.Foundation.NSError
import platform.Foundation.NSString

actual fun backupStore(): BackupStore = ICloud

/**
 * The backup as one record in the user's private iCloud database, which only they can read; its text is in an
 * encrypted field. Needs the iCloud capability and the "Backup" record type: see README, "Backup to iCloud".
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private object ICloud : BackupStore {
    private const val CONTAINER = "iCloud.ie.getmehome.app"
    private const val RECORD_TYPE = "Backup"
    private const val FIELD = "content"

    // Not opened until backup is used.
    private val container by lazy { CKContainer.containerWithIdentifier(CONTAINER) }
    private val database get() = container.privateCloudDatabase
    private val id = CKRecordID(recordName = "backup")

    override suspend fun read(): String? {
        checkSignedIn()
        val record = fetch() ?: return null
        // Any, because the text arrives as a Kotlin string although CloudKit declares its own type.
        val content: Any? = record.encryptedValues.objectForKey(FIELD)
        // A backup that can't be read isn't the same as none: saying "none" would let it be overwritten.
        return content as? String ?: throw BackupProblem("Couldn't read the backup in your iCloud. Try again later.")
    }

    override suspend fun write(text: String) {
        checkSignedIn()
        val record = fetch() ?: CKRecord(recordType = RECORD_TYPE, recordID = id)
        val content = NSString.create(string = text) as CKRecordValueProtocol
        record.encryptedValues.setObject(content, forKey = FIELD)
        ask<Unit> { done -> database.saveRecord(record) { _, error -> done(Unit, error) } }
    }

    override suspend fun delete() {
        checkSignedIn()
        ask<Unit> { done -> database.deleteRecordWithID(id) { _, error -> done(Unit, error.takeUnless { it.isMissing() }) } }
    }

    private suspend fun fetch(): CKRecord? =
        ask { done -> database.fetchRecordWithID(id) { record, error -> done(record, error.takeUnless { it.isMissing() }) } }

    private suspend fun checkSignedIn() {
        val status = ask<Long> { done -> container.accountStatusWithCompletionHandler { status, error -> done(status, error) } }
        if (status != CKAccountStatusAvailable) throw BackupProblem(SIGN_IN)
    }

    private fun NSError?.isMissing() = this?.code == CKErrorUnknownItem

    /** Turns one of CloudKit's callbacks into a result, or a problem in words. */
    private suspend fun <T> ask(start: ((T?, NSError?) -> Unit) -> Unit): T? = try {
        withTimeout(TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                start { value, error ->
                    if (cont.isActive) { if (error == null) cont.resume(value) else cont.resumeWithException(problem(error)) }
                }
            }
        }
    } catch (e: TimeoutCancellationException) {
        throw BackupProblem("iCloud isn't answering. Try again later.", e)
    }

    private fun problem(e: NSError) = BackupProblem(
        when (e.code) {
            CKErrorNotAuthenticated -> SIGN_IN
            CKErrorNetworkUnavailable, CKErrorNetworkFailure -> "Couldn't reach iCloud. Check your connection."
            CKErrorQuotaExceeded -> "Your iCloud storage is full."
            else -> "iCloud didn't accept the backup (code ${e.code}). Try again later."
        }
    )

    private const val SIGN_IN = "Sign in to iCloud in your iPhone's Settings first, and allow Get Me Home! to use it."
    private const val TIMEOUT_MS = 30_000L
}
