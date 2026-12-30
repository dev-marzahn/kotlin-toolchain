package org.jetbrains.amper.tasks.android

import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.ProvidedDependencies
import org.jetbrains.amper.keystore.KeystoreGenerator
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.outputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidAppSigningTest {
    @TempDir
    lateinit var tempDir: Path

    private val keystore: Path
        get() = tempDir / "app" / "beta.jks"

    @Test
    fun `an app is signed again when its keystore is replaced behind the same properties file`() = runTestWithMdc {
        writeProject()
        createKeystore(owner = "CN=First")
        val buildTask = AndroidTestProject(tempDir).backend().taskGraph.tasks
            .filterIsInstance<AndroidApkTask>()
            .single { it.variant.name == "beta" }

        assertEquals("CN=First", signerOf(buildTask.buildApk()))

        keystore.deleteExisting()
        createKeystore(owner = "CN=Second")

        assertEquals("CN=Second", signerOf(buildTask.buildApk()))
    }

    private suspend fun AndroidApkTask.buildApk(): Path {
        val code = AndroidAppCode(
            dexArchives = [],
            javaResources = tempDir / "java-resources.zip",
            linkedResources = tempDir / "resources.zip",
        )
        val compilation = Compilation(module, platform, isTest = false, variant)
        val dependencies = ProvidedDependencies().apply {
            val _ = provide(AndroidDexTask.Name(compilation), AndroidDexTask.Result(code))
            val _ = provide(
                AndroidStaticContentTask.Name(compilation),
                AndroidStaticContentTask.Result(tempDir / "static-content.zip"),
            )
        }
        return with(testExecutionContext(dependencies.results)) { run() }.apk
    }

    private fun signerOf(apk: Path): String = ZipFile(apk.toFile()).use { zip ->
        val signature = zip.entries().asSequence().single { it.name.startsWith("META-INF/") && it.name.endsWith(".RSA") }
        val certificates = zip.getInputStream(signature).use(CertificateFactory.getInstance("X.509")::generateCertificates)
        certificates.filterIsInstance<X509Certificate>().single().subjectX500Principal.name
    }

    private fun createKeystore(owner: String) = KeystoreGenerator.createNewKeystore(
        storeFile = keystore,
        storePassword = "password",
        keyAlias = "beta",
        keyPassword = "password",
        dn = owner,
    )

    private fun writeProject() {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        project.write(
            "app/module.yaml",
            """
            product: android/app
            settings:
              android:
                applicationId: com.example.app
                minSdk: 21
            variants:
              beta:
                basedOn: debug
                signing:
                  enabled: true
                  propertiesFile: beta.properties
            """,
        )
        project.write(
            "app/beta.properties",
            """
            storeFile=beta.jks
            storePassword=password
            keyAlias=beta
            keyPassword=password
            """,
        )
        listOf("java-resources", "resources", "static-content").forEach { writeArchive(tempDir / "$it.zip", entryName = it) }
    }

    private fun writeArchive(archive: Path, entryName: String) {
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(entryName))
            zip.closeEntry()
        }
    }
}
