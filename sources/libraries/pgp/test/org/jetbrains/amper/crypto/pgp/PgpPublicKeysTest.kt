package org.jetbrains.amper.crypto.pgp

import kotlinx.coroutines.test.runTest
import org.bouncycastle.bcpg.ArmoredInputStream
import org.bouncycastle.bcpg.ArmoredOutputStream
import org.bouncycastle.bcpg.HashAlgorithmTags
import org.bouncycastle.bcpg.PublicKeyAlgorithmTags
import org.bouncycastle.openpgp.PGPPublicKeyRing
import org.bouncycastle.openpgp.PGPSignature
import org.bouncycastle.openpgp.PGPSignatureGenerator
import org.bouncycastle.openpgp.api.OpenPGPKey
import org.bouncycastle.openpgp.operator.bc.BcKeyFingerprintCalculator
import org.bouncycastle.openpgp.operator.bc.BcPGPContentSignerBuilder
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

private const val KEY_ALGORITHM_INDEX = 4
private const val HASH_ALGORITHM_INDEX = 5

internal class PgpPublicKeysTest {

    @TempDir
    lateinit var tempDir: Path

    private val key = generateSignOnlyKey(PgpKeyVersion.V4)
    private val otherKey = generateSignOnlyKey(PgpKeyVersion.V4)
    private val file by lazy { (tempDir / "library.jar").apply { writeText("classes") } }

    @Test
    fun `each of several keys is accepted, in one block or in blocks of their own`() = runTest {
        val oneBlock = armored(key.toCertificate().encoded + otherKey.toCertificate().encoded)
        val ownBlocks = "The old key\n${key.publicKeyText()}\nThe new key\n${otherKey.publicKeyText()}"

        for (text in [oneBlock, ownBlocks]) {
            val keys = parseKeys(text)
            assertEquals([key.fingerprint(), otherKey.fingerprint()], keys.fingerprints)
            assertEquals(PgpSignatureCheck.Valid, keys.check(file, key.sign(file)))
            assertEquals(PgpSignatureCheck.Valid, keys.check(file, otherKey.sign(file)))
        }
    }

    @Test
    fun `a key without its own signatures and user is accepted`() = runTest {
        val bareKey = key.pgpPublicKeyRing.publicKey.copyMinimal(BcKeyFingerprintCalculator())
        val text = armored(PGPPublicKeyRing(listOf(bareKey)).encoded)

        assertEquals(PgpSignatureCheck.Valid, parseKeys(text).check(file, key.sign(file)))
    }

    @Test
    fun `a changed file is told apart`() = runTest {
        val signature = key.sign(file)
        file.writeText("other classes")

        assertEquals(PgpSignatureCheck.FileChanged, key.publicKeys().check(file, signature))
    }

    @Test
    fun `a signature by another key names that key`() = runTest {
        assertEquals(
            PgpSignatureCheck.MadeByOtherKey([otherKey.fingerprint()]),
            key.publicKeys().check(file, otherKey.sign(file)),
        )
    }

    @Test
    fun `a signature by a subkey is not one by the main key`() = runTest {
        val keyWithSubkey = generateCertOnlyKeyWithSigningSubkey(PgpKeyVersion.V4)

        assertEquals(
            PgpSignatureCheck.MadeByOtherKey([keyWithSubkey.signingSubkey.id]),
            keyWithSubkey.publicKeys().check(file, keyWithSubkey.sign(file)),
        )
    }

    @Test
    fun `a signature that the key made for something else than a file is refused`() {
        val signedContent = "Test Key".encodeToByteArray()
        file.writeBytes(signedContent)
        val signature = key.signAs(PGPSignature.POSITIVE_CERTIFICATION, signedContent)

        assertEquals(PgpSignatureCheck.Unreadable, key.publicKeys().check(file, signature))
    }

    @Test
    fun `text without a readable signature is told apart`() = runTest {
        val signature = key.sign(file)
        val texts = ["", "<html>Not found</html>", key.publicKeyText(), signature.take(signature.length / 2)]

        for (text in texts) {
            assertEquals(PgpSignatureCheck.Unreadable, key.publicKeys().check(file, text), text)
        }
    }

    @Test
    fun `a signature that names another algorithm than its key's is unreadable`() {
        val ecdsaKey = generateEcdsaKey()
        val signature = ecdsaKey.signAs(PGPSignature.BINARY_DOCUMENT, file.readBytes())
        assertEquals(PgpSignatureCheck.Valid, ecdsaKey.publicKeys().check(file, signature))

        val otherAlgorithms = (0..255) - PublicKeyAlgorithmTags.ECDSA
        for (algorithm in otherAlgorithms) {
            assertEquals(
                PgpSignatureCheck.Unreadable,
                ecdsaKey.publicKeys().check(file, signature.withByte(KEY_ALGORITHM_INDEX, algorithm)),
                "algorithm $algorithm",
            )
        }
    }

    @Test
    fun `a signature with an unknown hash algorithm is unreadable, not a sign of a changed file`() = runTest {
        val signature = key.sign(file).withByte(HASH_ALGORITHM_INDEX, 99)

        assertEquals(PgpSignatureCheck.Unreadable, key.publicKeys().check(file, signature))
    }

    @Test
    fun `a version 6 signature with a hash algorithm that this version forbids is unreadable`() = runTest {
        val version6Key = generateSignOnlyKey(PgpKeyVersion.V6)
        val signature = version6Key.sign(file)
        assertEquals(PgpSignatureCheck.Valid, version6Key.publicKeys().check(file, signature))

        assertEquals(
            PgpSignatureCheck.Unreadable,
            version6Key.publicKeys().check(file, signature.withByte(HASH_ALGORITHM_INDEX, HashAlgorithmTags.SHA1)),
        )
    }

    @Test
    fun `text that is not only public keys is refused`() = runTest {
        val publicKey = key.publicKeyText()
        val texts = ["", "some text", key.sign(file), publicKey.take(publicKey.length / 2)]

        for (text in texts) {
            assertFailsWith<PgpKeyParsingException>(text) { parseKeys(text) }
        }
        val privateKey = assertFailsWith<PgpKeyParsingException> {
            parseKeys(publicKey + "\n" + otherKey.toAsciiArmoredString())
        }
        assertContains(assertIs<String>(privateKey.message), "private key")
    }

    private fun parseKeys(text: String) = PgpPublicKeys.parse(AsciiArmoredPgpKey(text))

    private fun OpenPGPKey.publicKeyText() = toCertificate().toAsciiArmoredString()

    private fun OpenPGPKey.publicKeys() = parseKeys(publicKeyText())

    private fun OpenPGPKey.fingerprint() = primaryComponentKey.id

    private suspend fun OpenPGPKey.sign(file: Path): String {
        val signature = tempDir / "signature.asc"
        PgpSigner.bouncyCastle(asciiArmored(), keyPassphrase = null).sign(file, signature)
        return signature.readText()
    }

    private fun OpenPGPKey.signAs(signatureType: Int, content: ByteArray): String {
        val secretKey = primarySecretKey.pgpSecretKey
        val signer = BcPGPContentSignerBuilder(secretKey.publicKey.algorithm, HashAlgorithmTags.SHA512)
        val generator = PGPSignatureGenerator(signer, secretKey.publicKey)
        generator.init(signatureType, primarySecretKey.unlock(null as CharArray?).keyPair.privateKey)
        generator.update(content)
        return armored(generator.generate().encoded)
    }

    private fun String.withByte(index: Int, value: Int): String {
        val content = ArmoredInputStream(byteInputStream()).use { it.readBytes() }
        content[index] = value.toByte()
        return armored(content)
    }

    private fun armored(content: ByteArray): String {
        val text = ByteArrayOutputStream()
        ArmoredOutputStream.builder().build(text).use { it.write(content) }
        return text.toString(Charsets.US_ASCII)
    }
}
