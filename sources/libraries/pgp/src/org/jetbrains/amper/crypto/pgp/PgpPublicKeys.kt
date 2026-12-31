package org.jetbrains.amper.crypto.pgp

import org.bouncycastle.bcpg.ArmoredInputStream
import org.bouncycastle.bcpg.HashAlgorithmTags
import org.bouncycastle.bcpg.SignaturePacket
import org.bouncycastle.bcpg.UnsupportedPacketVersionException
import org.bouncycastle.openpgp.PGPException
import org.bouncycastle.openpgp.PGPPublicKey
import org.bouncycastle.openpgp.PGPPublicKeyRing
import org.bouncycastle.openpgp.PGPSecretKeyRing
import org.bouncycastle.openpgp.PGPSignature
import org.bouncycastle.openpgp.PGPSignatureList
import org.bouncycastle.openpgp.bc.BcPGPObjectFactory
import org.bouncycastle.openpgp.operator.bc.BcPGPContentVerifierBuilderProvider
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.inputStream

class PgpPublicKeys private constructor(private val mainKeys: List<PGPPublicKey>) {

    val fingerprints: List<PgpKeyId>
        get() = mainKeys.map { it.keyIdentifier.toPgpKeyId() }

    fun check(file: Path, asciiArmoredSignature: String): PgpSignatureCheck {
        val signatures = try {
            parseFileSignatures(asciiArmoredSignature)
        } catch (_: IOException) {
            return PgpSignatureCheck.Unreadable
        }
        if (signatures.isEmpty()) return PgpSignatureCheck.Unreadable

        val checksWithMainKeys = signatures.flatMap { signature ->
            mainKeys.filter { signature.hasKeyIdentifier(it.keyIdentifier) }.map { signature.check(file, it) }
        }
        return when {
            checksWithMainKeys.isEmpty() -> PgpSignatureCheck.MadeByOtherKey(signatures.mapNotNull { it.signingKey })
            PgpSignatureCheck.Valid in checksWithMainKeys -> PgpSignatureCheck.Valid
            PgpSignatureCheck.FileChanged in checksWithMainKeys -> PgpSignatureCheck.FileChanged
            else -> PgpSignatureCheck.Unreadable
        }
    }

    companion object {
        fun parse(asciiArmoredKeys: AsciiArmoredPgpKey): PgpPublicKeys = try {
            val mainKeys = readPgpObjects(asciiArmoredKeys.text).map { it.toMainPublicKey() }
            if (mainKeys.isEmpty()) throw IOException("it contains no key")
            PgpPublicKeys(mainKeys)
        } catch (e: IOException) {
            throw PgpKeyParsingException(cause = e)
        }
    }
}

sealed interface PgpSignatureCheck {
    data object Valid : PgpSignatureCheck
    data object FileChanged : PgpSignatureCheck
    data class MadeByOtherKey(val signingKeys: List<PgpKeyId>) : PgpSignatureCheck
    data object Unreadable : PgpSignatureCheck
}

private fun Any.toMainPublicKey(): PGPPublicKey = when (this) {
    is PGPPublicKeyRing -> publicKey
    is PGPSecretKeyRing -> throw IOException("it contains a private key")
    else -> throw IOException("it contains something other than public keys")
}

private fun parseFileSignatures(asciiArmoredSignature: String): List<PGPSignature> =
    readPgpObjects(asciiArmoredSignature)
        .filterIsInstance<PGPSignatureList>()
        .flatten()
        .filter { it.signatureType == PGPSignature.BINARY_DOCUMENT }

private fun readPgpObjects(asciiArmoredText: String): List<Any> = try {
    ArmoredInputStream(asciiArmoredText.byteInputStream()).use { blocks ->
        buildList {
            while (!blocks.isEndOfStream) {
                val block = BcPGPObjectFactory(blocks)
                addAll(generateSequence { block.nextObject() })
            }
        }
    }
} catch (e: UnsupportedPacketVersionException) {
    throw IOException("it has an unsupported version", e)
}

private val PGPSignature.signingKey: PgpKeyId?
    get() = (keyIdentifiers.firstOrNull { it.fingerprint != null } ?: keyIdentifiers.firstOrNull())?.toPgpKeyId()

private fun PGPSignature.check(file: Path, key: PGPPublicKey): PgpSignatureCheck {
    if (keyAlgorithm != key.algorithm || !hasHashAlgorithmOfItsVersion) return PgpSignatureCheck.Unreadable

    return try {
        init(BcPGPContentVerifierBuilderProvider(), key)
        file.inputStream().use { content ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            generateSequence { content.read(buffer).takeIf { it >= 0 } }.forEach { update(buffer, 0, it) }
        }
        if (verify()) PgpSignatureCheck.Valid else PgpSignatureCheck.FileChanged
    } catch (_: PGPException) {
        PgpSignatureCheck.Unreadable
    }
}

private val PGPSignature.hasHashAlgorithmOfItsVersion: Boolean
    get() = version != SignaturePacket.VERSION_6 || hashAlgorithm in VERSION_6_HASH_ALGORITHMS

private val VERSION_6_HASH_ALGORITHMS: Set<Int> = [
    HashAlgorithmTags.SHA224,
    HashAlgorithmTags.SHA256,
    HashAlgorithmTags.SHA384,
    HashAlgorithmTags.SHA512,
    HashAlgorithmTags.SHA3_256,
    HashAlgorithmTags.SHA3_512,
]
