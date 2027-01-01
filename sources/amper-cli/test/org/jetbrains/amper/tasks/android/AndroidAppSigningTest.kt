package org.jetbrains.amper.tasks.android

import com.android.tools.build.bundletool.model.AndroidManifest
import com.android.tools.build.bundletool.model.version.BundleToolVersion
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.engine.ProvidedDependencies
import org.jetbrains.amper.incrementalcache.IncrementalCache
import org.jetbrains.amper.keystore.KeystoreGenerator
import org.jetbrains.amper.stdlib.hashing.hash
import org.jetbrains.amper.tasks.TaskOutputRoot
import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.outputStream
import kotlin.io.path.readText
import kotlin.io.path.walk
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

private const val STORE_PASSWORD = "password-of-store"
private const val KEY_PASSWORD = "password-of-key"

class AndroidAppSigningTest {
    @TempDir
    lateinit var tempDir: Path

    private val moduleDir: Path
        get() = tempDir / "app"
    private val buildDir: Path
        get() = tempDir / "build"

    private val environment = mutableMapOf<String, String>()
    private val dependencies = ProvidedDependencies()

    @Test
    fun `an app is signed again when its keystore is replaced behind the same properties file`() = runTestWithMdc {
        writeProjectWithPropertiesFile()
        createKeystore("beta.jks", owner = "CN=First")
        val buildTask = buildTask(variant = "beta")

        assertEquals(["CN=First"], signersOf(buildTask.buildApk()))

        replaceKeystore("beta.jks", owner = "CN=Second")

        assertEquals(["CN=Second"], signersOf(buildTask.buildApk()))
    }

    @Test
    fun `each build signs with the key that the environment names at that time`() = runTestWithMdc {
        writeProjectWithEnvironment()
        createKeystore("first.jks", owner = "CN=First")
        createKeystore("second.jks", owner = "CN=Second")
        val buildTask = buildTask(variant = "release")

        assertEquals([], signersOf(buildTask.buildApk()))

        nameKeyInEnvironment("first.jks")
        assertEquals(["CN=First"], signersOf(buildTask.buildApk()))

        environment["STORE_FILE"] = "second.jks"
        assertEquals(["CN=Second"], signersOf(buildTask.buildApk()))

        replaceKeystore("second.jks", owner = "CN=Third")
        assertEquals(["CN=Third"], signersOf(buildTask.buildApk()))

        environment.clear()
        assertEquals([], signersOf(buildTask.buildApk()))
    }

    @Test
    fun `another alias of the same key renames the signature in the next build`() = runTestWithMdc {
        writeProjectWithEnvironment()
        createKeystore("first.jks", owner = "CN=First")
        addAlias("store", "first.jks")
        nameKeyInEnvironment("first.jks")
        val buildTask = buildTask(variant = "release")

        assertEquals(["META-INF/UPLOAD.RSA"], signatureFilesOf(buildTask.buildApk()))

        environment["KEY_ALIAS"] = "store"

        assertEquals(["META-INF/STORE.RSA"], signatureFilesOf(buildTask.buildApk()))
    }

    @Test
    fun `an unsigned app is explained with the names of the variables`() = runTestWithMdc {
        writeProjectWithEnvironment()

        val _ = buildTask(variant = "release").buildApk()

        assertEquals(
            [
                "The app is not signed, because none of the environment variables with its key is set: " +
                        "STORE_FILE, STORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD",
            ],
            loggedWarnings<AndroidAppSigning>(),
        )
    }

    @Test
    fun `a build with only some of the variables fails with the names of the others`() = runTestWithMdc {
        writeProjectWithEnvironment()
        nameKeyInEnvironment("first.jks")
        environment -= "KEY_ALIAS"
        environment["KEY_PASSWORD"] = " "

        val error = assertThrows<UserReadableError> { buildTask(variant = "release").buildApk() }

        assertEquals(
            "Cannot sign the app, because some of the environment variables with its key are not set: " +
                    "KEY_ALIAS, KEY_PASSWORD",
            error.message,
        )
    }

    @Test
    fun `a wrong password fails a build that was up to date, and no password is written`() = runTestWithMdc {
        writeProjectWithEnvironment()
        createKeystore("first.jks", owner = "CN=First")
        nameKeyInEnvironment("first.jks")
        val buildTask = buildTask(variant = "release")
        val _ = buildTask.buildApk()
        assertNoPasswordIn(everythingBuilt())

        environment["STORE_PASSWORD"] = KEY_PASSWORD
        val error = assertThrows<UserReadableError> { buildTask.buildApk() }

        assertContains(error.message, "Cannot read key 'upload' from '${moduleDir.toRealPath() / "first.jks"}'")
        assertNoPasswordIn(error.stackTraceToString())
        assertNoPasswordIn(everythingBuilt())
    }

    @Test
    fun `a keystore path that names a folder is explained`() = runTestWithMdc {
        writeProjectWithEnvironment()
        nameKeyInEnvironment(".")

        val error = assertThrows<UserReadableError> { buildTask(variant = "release").buildApk() }

        assertContains(error.message, "Cannot read key 'upload' from '${moduleDir.toRealPath() / "."}'")
    }

    @Test
    fun `each bundle is signed with the key that the environment names at that time`() = runTestWithMdc {
        writeProjectWithEnvironment()
        createKeystore("first.jks", owner = "CN=First")
        createKeystore("second.jks", owner = "CN=Second")
        val bundleTask = bundleTask()

        assertEquals([], signersOf(bundleTask.buildBundle()))

        nameKeyInEnvironment("first.jks")
        assertEquals(["CN=First"], signersOf(bundleTask.buildBundle()))

        environment["STORE_FILE"] = "second.jks"
        assertEquals(["CN=Second"], signersOf(bundleTask.buildBundle()))

        environment.clear()
        assertEquals([], signersOf(bundleTask.buildBundle()))
    }

    @Test
    fun `a wrong password fails a bundle that was up to date, and no password is written`() = runTestWithMdc {
        writeProjectWithEnvironment()
        createKeystore("first.jks", owner = "CN=First")
        nameKeyInEnvironment("first.jks")
        val bundleTask = bundleTask()
        val _ = bundleTask.buildBundle()

        environment["STORE_PASSWORD"] = KEY_PASSWORD
        val error = assertThrows<UserReadableError> { bundleTask.buildBundle() }

        assertContains(error.message, "Cannot read key 'upload' from '${moduleDir.toRealPath() / "first.jks"}'")
        assertNoPasswordIn(everythingBuilt())
    }

    private fun everythingBuilt(): String = buildDir.walk().joinToString("\n") { it.readText(Charsets.ISO_8859_1) }

    private fun assertNoPasswordIn(text: String) {
        val traces = [STORE_PASSWORD, KEY_PASSWORD].flatMap { password ->
            listOf(password) + listOf("MD5", "SHA-1", "SHA-256").map { password.hash(it).toHexString() }
        }
        assertEquals([], traces.filter { it in text })
    }

    private suspend fun buildTask(variant: String): AndroidApkTask {
        val app = app(variant)
        return AndroidApkTask(
            taskName = AndroidApkTask.Name(app.compilation),
            app = app,
            incrementalCache = incrementalCache(),
            taskOutputRoot = TaskOutputRoot(buildDir / "apk"),
            code = dependencies.provide(AndroidDexTask.Name(app.compilation), AndroidDexTask.Result(appCode())),
            staticContent = staticContent(app),
            readEnvironment = environment::get,
        )
    }

    private suspend fun bundleTask(): AndroidAppBundleTask {
        val app = app("release")
        return AndroidAppBundleTask(
            taskName = AndroidAppBundleTask.Name(app.compilation),
            app = app,
            incrementalCache = incrementalCache(),
            taskOutputRoot = TaskOutputRoot(buildDir / "bundle"),
            shrunkCode = dependencies.provide(
                AndroidShrinkTask.Name(app.compilation),
                AndroidShrinkTask.Result(
                    code = appCode(),
                    protoResources = archive("AndroidManifest.xml", manifestWithoutCode()),
                    mapping = tempDir / "mapping.txt",
                ),
            ),
            staticContent = staticContent(app),
            readEnvironment = environment::get,
        )
    }

    private suspend fun app(variant: String): AndroidApp {
        val module = AndroidTestProject(tempDir).modules().single()
        return AndroidApp(module, module.androidVariants.single { it.name == variant })
    }

    private fun incrementalCache() = IncrementalCache(buildDir / "incremental.state", codeVersion = "1")

    private fun staticContent(app: AndroidApp) = dependencies.provide(
        AndroidStaticContentTask.Name(app.compilation),
        AndroidStaticContentTask.Result(archive("assets/static-content")),
    )

    private fun appCode() = AndroidAppCode(
        dexArchives = [],
        javaResources = archive("java-resources"),
        linkedResources = archive("resources"),
        baselineProfile = null,
    )

    private fun manifestWithoutCode(): ByteArray =
        AndroidManifest.create(AndroidManifest.createMinimalManifestTag(), BundleToolVersion.getCurrentVersion())
            .toEditor()
            .setPackage("com.example.app")
            .setVersionCode(1)
            .setHasCode(false)
            .save()
            .manifestRoot
            .proto
            .toByteArray()

    private fun archive(entryName: String, content: ByteArray = byteArrayOf()): Path {
        val archive = tempDir / "${entryName.substringAfterLast('/')}.zip"
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(entryName))
            zip.write(content)
            zip.closeEntry()
        }
        return archive
    }

    private suspend fun AndroidApkTask.buildApk(): Path =
        with(testExecutionContext(dependencies.results)) { run() }.apk

    private suspend fun AndroidAppBundleTask.buildBundle(): Path =
        with(testExecutionContext(dependencies.results)) { run() }.packagePaths.single()

    private fun signersOf(app: Path): List<String> = ZipFile(app.toFile()).use { zip ->
        zip.signatureFiles().map { signature ->
            val certificates = zip.getInputStream(signature).use(CertificateFactory.getInstance("X.509")::generateCertificates)
            certificates.filterIsInstance<X509Certificate>().single().subjectX500Principal.name
        }
    }

    private fun signatureFilesOf(apk: Path): List<String> =
        ZipFile(apk.toFile()).use { zip -> zip.signatureFiles().map { it.name } }

    private fun ZipFile.signatureFiles(): List<ZipEntry> =
        entries().asSequence().filter { it.name.startsWith("META-INF/") && it.name.endsWith(".RSA") }.toList()

    private fun nameKeyInEnvironment(keystore: String) {
        environment["STORE_FILE"] = keystore
        environment["STORE_PASSWORD"] = STORE_PASSWORD
        environment["KEY_ALIAS"] = "upload"
        environment["KEY_PASSWORD"] = KEY_PASSWORD
    }

    private fun createKeystore(name: String, owner: String) = KeystoreGenerator.createNewKeystore(
        storeFile = moduleDir / name,
        storePassword = STORE_PASSWORD,
        keyAlias = "upload",
        keyPassword = KEY_PASSWORD,
        dn = owner,
    )

    private fun replaceKeystore(name: String, owner: String) {
        (moduleDir / name).deleteExisting()
        createKeystore(name, owner)
    }

    private fun addAlias(alias: String, keystore: String) {
        val file = moduleDir / keystore
        val keyPassword = KEY_PASSWORD.toCharArray()
        val keys = KeyStore.getInstance(file.toFile(), STORE_PASSWORD.toCharArray())
        keys.setKeyEntry(alias, keys.getKey("upload", keyPassword), keyPassword, keys.getCertificateChain("upload"))
        file.outputStream().use { keys.store(it, STORE_PASSWORD.toCharArray()) }
    }

    private fun writeProjectWithPropertiesFile() {
        writeProject(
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
        AndroidTestProject(tempDir).write(
            "app/beta.properties",
            """
            storeFile=beta.jks
            storePassword=$STORE_PASSWORD
            keyAlias=upload
            keyPassword=$KEY_PASSWORD
            """,
        )
    }

    private fun writeProjectWithEnvironment() = writeProject(
        """
        product: android/app
        settings:
          android:
            applicationId: com.example.app
            minSdk: 21
            signing:
              environment:
                storeFile: STORE_FILE
                storePassword: STORE_PASSWORD
                keyAlias: KEY_ALIAS
                keyPassword: KEY_PASSWORD
        """,
    )

    private fun writeProject(moduleFile: String) {
        val project = AndroidTestProject(tempDir)
        project.write("project.yaml", "modules: [ app ]")
        project.write("app/module.yaml", moduleFile)
    }
}
