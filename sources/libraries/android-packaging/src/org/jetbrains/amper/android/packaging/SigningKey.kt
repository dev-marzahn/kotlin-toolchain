package org.jetbrains.amper.android.packaging

import com.android.ide.common.signing.KeystoreHelper
import com.android.ide.common.signing.KeytoolException
import com.android.utils.StdLogger
import org.jetbrains.amper.concurrency.DelicateConcurrentApi
import org.jetbrains.amper.concurrency.FileMutexGroup
import org.jetbrains.amper.concurrency.getOrComputeWithDoubleLock
import java.io.FileNotFoundException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.name

private const val DEBUG_PASSWORD = "android"
private const val DEBUG_ALIAS = "AndroidDebugKey"

class SigningKey internal constructor(
    internal val name: String,
    internal val privateKey: PrivateKey,
    internal val certificate: X509Certificate,
) {
    val aliasAndCertificateFingerprint: String
        get() = "$name ${MessageDigest.getInstance("SHA-256").digest(certificate.encoded).toHexString()}"

    companion object {
        fun load(keystore: Path, storePassword: String, alias: String, keyPassword: String): SigningKey {
            if (!keystore.exists()) throw AndroidPackagingException("Keystore file '$keystore' not found")
            try {
                val certificate = KeystoreHelper.getCertificateInfo(null, keystore.toFile(), storePassword, keyPassword, alias)
                return SigningKey(alias, certificate.key, certificate.certificate)
            } catch (e: KeytoolException) {
                throw unreadableKey(alias, keystore, e)
            } catch (e: FileNotFoundException) {
                throw unreadableKey(alias, keystore, e)
            }
        }

        private fun unreadableKey(alias: String, keystore: Path, cause: Exception) =
            AndroidPackagingException("Cannot read key '$alias' from '$keystore': ${cause.message}", cause)

        @OptIn(DelicateConcurrentApi::class)
        suspend fun loadOrCreateDebugKey(keystore: Path): SigningKey {
            keystore.createParentDirectories()
            val completeKeystore = FileMutexGroup.Default.getOrComputeWithDoubleLock(
                lockFile = keystore.resolveSibling("${keystore.name}.lock"),
                getCached = { keystore.takeIf { it.exists() } },
                computeUnderLock = { createDebugKeystoreAtomically(keystore) },
            )
            return load(completeKeystore, DEBUG_PASSWORD, DEBUG_ALIAS, DEBUG_PASSWORD)
        }

        private fun createDebugKeystoreAtomically(keystore: Path): Path {
            val unfinished = keystore.resolveSibling("${keystore.name}.unfinished")
            unfinished.deleteIfExists()
            KeystoreHelper.createDebugStore(
                null, unfinished.toFile(), DEBUG_PASSWORD, DEBUG_PASSWORD, DEBUG_ALIAS, StdLogger(StdLogger.Level.ERROR),
            )
            return unfinished.moveTo(keystore, ATOMIC_MOVE)
        }
    }
}
