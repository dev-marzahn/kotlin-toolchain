package org.jetbrains.amper.trusted.keys

import kotlinx.coroutines.test.runTest
import org.bouncycastle.openpgp.api.OpenPGPKey
import org.bouncycastle.openpgp.api.bc.BcOpenPGPApi
import org.jetbrains.amper.crypto.pgp.AsciiArmoredPgpKey
import org.jetbrains.amper.crypto.pgp.PgpSigner
import org.jetbrains.amper.dependency.resolution.MavenCoordinates
import org.jetbrains.amper.dependency.resolution.MavenLocal
import org.jetbrains.amper.dependency.resolution.MavenRepository
import org.jetbrains.amper.dependency.resolution.Repository
import org.jetbrains.amper.dependency.resolution.trust.FileToCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustCheck
import org.jetbrains.amper.dependency.resolution.trust.TrustDecision
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectory
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.readText
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TrustedKeysTest {

    @TempDir
    lateinit var projectRoot: Path

    private val keysFolder by lazy { (projectRoot / "trusted-keys").createDirectory() }
    private val jar by lazy { (projectRoot / "library-1.0.0.jar").apply { writeText("classes") } }

    private val key = generateKey()
    private val otherKey = generateKey()

    @Test
    fun `a project without the folder has no check`() {
        assertEquals(TrustedKeys.Usable(trustCheck = null), readTrustedKeys(projectRoot))
    }

    @Test
    fun `only the group that the file is named after is checked`() {
        trust(key)

        val check = readCheck()

        assertTrue(check.checksGroup("com.example"))
        assertFalse(check.checksGroup("com.example.other"))
        assertFalse(check.checksGroup("com"))
    }

    @Test
    fun `a file signed with any key of its group is trusted`() = runTest {
        trust(key, otherKey)
        val check = readCheck()

        assertEquals(TrustDecision.Trusted, check.check(jarWith(key.sign(jar))))
        assertEquals(TrustDecision.Trusted, check.check(jarWith(otherKey.sign(jar))))
    }

    @Test
    fun `a key counts only for its own group`() = runTest {
        trust(key)
        trust(otherKey, group = "com.example.other")

        assertIs<TrustDecision.Refused>(readCheck().check(jarWith(otherKey.sign(jar))))
    }

    @Test
    fun `a changed file is refused`() = runTest {
        trust(key)
        val signature = key.sign(jar)
        jar.writeText("other classes")

        assertRefused(
            """
                library-1.0.0.jar of com.example:library:1.0.0 from https://repo.example.com was changed after it was signed.
                Its signature names a key in trusted-keys/com.example.asc, but doesn't match the file. This can be an attack.
                Don't use the file. Ask the publisher of com.example for the right one, or use another version.
            """,
            jarWith(signature),
        )
    }

    @Test
    fun `a file signed with another key is refused with both fingerprints`() = runTest {
        trust(key)

        assertRefused(
            """
                library-1.0.0.jar of com.example:library:1.0.0 from https://repo.example.com is signed with another key than this project expects. This can be an attack.
                Expected: ${key.fingerprintText} (trusted-keys/com.example.asc)
                Found: ${otherKey.fingerprintText}
                Don't use the file until the publisher of com.example confirms the new key somewhere other than in this repository. Then add the key to trusted-keys/com.example.asc.
            """,
            jarWith(otherKey.sign(jar)),
        )
    }

    @Test
    fun `a file without a signature is refused`() = runTest {
        trust(key)

        assertRefused(
            """
                library-1.0.0.jar of com.example:library:1.0.0 from the local Maven repository ($projectRoot) has no signature.
                This project expects every file of com.example to be signed with a key in trusted-keys/com.example.asc.
                Publish the file with its signature (library-1.0.0.jar.asc), ask its publisher to do so, or use a version that is signed.
            """,
            jarWith(signature = null, repository = MavenLocal),
        )
    }

    @Test
    fun `a file whose signature cannot be read is refused`() = runTest {
        trust(key)

        assertRefused(
            """
                library-1.0.0.jar of com.example:library:1.0.0 from https://repo.example.com has a signature that can't be read.
                This project expects every file of com.example to be signed with a key in trusted-keys/com.example.asc.
                Ask the publisher for a valid signature (library-1.0.0.jar.asc) as text, or use another version.
            """,
            jarWith("<html>Not found</html>"),
        )
    }

    @Test
    fun `every file that is not a group's public key is an error`() {
        trust(key)
        (keysFolder / "README.md").writeText("Our keys")
        (keysFolder / "com.example.folder.asc").createDirectory()
        (keysFolder / "com.example.private.asc").writeText(key.toAsciiArmoredString())
        (keysFolder / "com.example.text.asc").writeText("some text")

        val rule = "For each group whose files are checked, the folder trusted-keys holds a file <group>.asc " +
                "with the group's public keys as text"
        assertEquals(
            [
                "trusted-keys/README.md is not named <group>.asc. $rule",
                "trusted-keys/com.example.folder.asc is not a file. $rule",
                "trusted-keys/com.example.private.asc is not a public key: it contains a private key. $rule",
                "trusted-keys/com.example.text.asc is not a public key: it contains no key. $rule",
            ],
            assertIs<TrustedKeys.Unusable>(readTrustedKeys(projectRoot)).errors,
        )
    }

    @Test
    fun `a hidden file is ignored`() {
        trust(key)
        (keysFolder / ".DS_Store").writeText("Bud1")

        assertTrue(readCheck().checksGroup("com.example"))
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "Windows has no POSIX file permissions")
    fun `a key file that cannot be read is an error that names it`() {
        trust(key)
        val keyFile = keysFolder / "com.example.asc"
        keyFile.setPosixFilePermissions([])

        assertEquals(
            ["trusted-keys/com.example.asc can't be read: java.nio.file.AccessDeniedException: $keyFile"],
            assertIs<TrustedKeys.Unusable>(readTrustedKeys(projectRoot)).errors,
        )
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "Windows has no POSIX file permissions")
    fun `a folder that cannot be read is an error that names it`() {
        trust(key)
        keysFolder.setPosixFilePermissions([])

        try {
            assertEquals(
                ["trusted-keys can't be read: java.nio.file.AccessDeniedException: $keysFolder"],
                assertIs<TrustedKeys.Unusable>(readTrustedKeys(projectRoot)).errors,
            )
        } finally {
            keysFolder.setPosixFilePermissions(PosixFilePermissions.fromString("rwx------"))
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "Creating symlinks requires privileges on Windows")
    fun `a link to a missing folder does not turn the check off`() {
        (projectRoot / "trusted-keys").createSymbolicLinkPointingTo(projectRoot / "missing")

        assertIs<TrustedKeys.Unusable>(readTrustedKeys(projectRoot))
    }

    @Test
    fun `the fingerprint changes with a key and with a group`() {
        trust(key)
        val first = readCheck().keysFingerprint
        assertEquals(first, readCheck().keysFingerprint)

        trust(otherKey)
        val withOtherKey = readCheck().keysFingerprint
        (keysFolder / "com.example.asc").deleteExisting()
        trust(key, group = "com.example.other")
        val withOtherGroup = readCheck().keysFingerprint

        assertEquals(3, setOf(first, withOtherKey, withOtherGroup).size)
    }

    private suspend fun assertRefused(message: String, file: FileToCheck) =
        assertEquals(TrustDecision.Refused(message.trimIndent()), readCheck().check(file))

    private fun readCheck(): TrustCheck =
        assertNotNull(assertIs<TrustedKeys.Usable>(readTrustedKeys(projectRoot)).trustCheck)

    private fun trust(vararg keys: OpenPGPKey, group: String = "com.example") {
        (keysFolder / "$group.asc").writeText(keys.joinToString("\n") { it.toCertificate().toAsciiArmoredString() })
    }

    private fun jarWith(signature: String?, repository: Repository = MavenRepository("https://repo.example.com")) =
        FileToCheck(MavenCoordinates("com.example", "library", "1.0.0"), "library-1.0.0.jar", repository, jar, signature)

    private suspend fun OpenPGPKey.sign(file: Path): String {
        val signature = projectRoot / "signature.asc"
        PgpSigner.bouncyCastle(AsciiArmoredPgpKey(toAsciiArmoredString()), keyPassphrase = null).sign(file, signature)
        return signature.readText()
    }

    private val OpenPGPKey.fingerprintText: String
        get() = keyIdentifier.fingerprint.toHexString(HexFormat.UpperCase)

    private fun generateKey(): OpenPGPKey =
        BcOpenPGPApi().generateKey(4).signOnlyKey().addUserId("Test Key <test@example.com>").build(null)
}
