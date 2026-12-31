package org.jetbrains.amper.cli.test.dependencies

import org.bouncycastle.openpgp.api.OpenPGPKey
import org.bouncycastle.openpgp.api.bc.BcOpenPGPApi
import org.jetbrains.amper.crypto.pgp.AsciiArmoredPgpKey
import org.jetbrains.amper.crypto.pgp.PgpSigner
import org.jetbrains.amper.stdlib.hashing.sha256String
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.name
import kotlin.io.path.outputStream
import kotlin.io.path.writeText

internal const val SIGNED_GROUP = "com.example.company"

internal class SignedRepository(private val root: Path, private val key: OpenPGPKey) {

    suspend fun publishCatalog(version: String, content: String) {
        publish(fileOf("company-catalog", version, "toml")) { it.writeText(content) }
    }

    suspend fun publishLibrary(name: String, version: String, text: String = name) {
        publish(fileOf(name, version, "pom")) { it.writeText(pomOf(name, version)) }
        publish(fileOf(name, version, "jar")) { it.writeJar(name, text) }
    }

    fun changeCatalog(version: String, content: String) {
        fileOf("company-catalog", version, "toml").changeWithChecksum { it.writeText(content) }
    }

    fun changeLibrary(name: String, version: String) {
        fileOf(name, version, "jar").changeWithChecksum { it.writeJar(name, text = "changed") }
    }

    fun changePom(name: String, version: String) {
        fileOf(name, version, "pom").changeWithChecksum { it.writeText(pomOf(name, version) + "\n") }
    }

    @OptIn(ExperimentalPathApi::class)
    fun deleteFolderOfLibrary(name: String, version: String) {
        fileOf(name, version, "jar").parent.deleteRecursively()
    }

    fun deleteSignature(name: String, version: String) {
        signatureOf(fileOf(name, version, "jar")).deleteExisting()
    }

    private suspend fun publish(file: Path, write: (Path) -> Unit) {
        file.createParentDirectories().changeWithChecksum(write)
        PgpSigner.bouncyCastle(AsciiArmoredPgpKey(key.toAsciiArmoredString()), keyPassphrase = null)
            .sign(file, signatureOf(file))
    }

    private fun signatureOf(file: Path): Path = file.resolveSibling("${file.name}.asc")

    private fun fileOf(name: String, version: String, extension: String): Path =
        root / SIGNED_GROUP.replace('.', '/') / name / version / "$name-$version.$extension"
}

internal fun generateSigningKey(): OpenPGPKey =
    BcOpenPGPApi().generateKey(4).signOnlyKey().addUserId("Test Key <test@example.com>").build(null)

internal fun OpenPGPKey.publicKeyText(): String = toCertificate().toAsciiArmoredString()

private fun Path.changeWithChecksum(write: (Path) -> Unit) {
    write(this)
    resolveSibling("$name.sha256").writeText(sha256String())
}

private fun Path.writeJar(name: String, text: String) {
    ZipOutputStream(outputStream()).use { jar ->
        jar.putNextEntry(ZipEntry("$name.txt"))
        jar.write(text.toByteArray())
        jar.closeEntry()
    }
}

private fun pomOf(name: String, version: String): String =
    """
    <project>
      <modelVersion>4.0.0</modelVersion>
      <groupId>$SIGNED_GROUP</groupId>
      <artifactId>$name</artifactId>
      <version>$version</version>
    </project>
    """.trimIndent()
