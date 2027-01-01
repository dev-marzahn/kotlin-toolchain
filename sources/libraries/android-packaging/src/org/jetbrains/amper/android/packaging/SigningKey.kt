package org.jetbrains.amper.android.packaging

import com.android.ide.common.signing.KeystoreHelper
import com.android.ide.common.signing.KeytoolException
import com.android.utils.StdLogger
import java.io.FileNotFoundException
import java.nio.file.Path
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists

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

        fun loadOrCreateDebugKey(keystore: Path): SigningKey {
            if (!keystore.exists()) {
                keystore.createParentDirectories()
                KeystoreHelper.createDebugStore(
                    null, keystore.toFile(), DEBUG_PASSWORD, DEBUG_PASSWORD, DEBUG_ALIAS, StdLogger(StdLogger.Level.ERROR),
                )
            }
            return load(keystore, DEBUG_PASSWORD, DEBUG_ALIAS, DEBUG_PASSWORD)
        }
    }
}
