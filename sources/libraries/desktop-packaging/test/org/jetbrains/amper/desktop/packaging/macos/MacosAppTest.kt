package org.jetbrains.amper.desktop.packaging.macos

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.amper.desktop.packaging.DesktopApp
import org.jetbrains.amper.desktop.packaging.DesktopPackagingException
import org.jetbrains.amper.processes.ProcessResult
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.stdlib.hashing.sha256String
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.text.Normalizer
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.walk
import kotlin.io.path.writeText
import kotlin.jvm.optionals.getOrNull
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.milliseconds

@EnabledOnOs(OS.MAC)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MacosAppTest {

    private val jdkHome = Path(System.getProperty("java.home"))
    private lateinit var output: Path
    private lateinit var app: DesktopApp
    private lateinit var bundle: Path

    @BeforeAll
    fun buildApp(@TempDir directory: Path) {
        output = directory.toRealPath() / "packaged app"
        app = createExampleApp(
            directory = directory / "example",
            jvmArgs = ["-Xmx64m", """-Dexample.quotes=it's "a\'b" \\ c""", """-Dexample.folder=C:\my apps\"""],
            jdkModules = ["java.instrument"],
            appResources = createAppResources(
                directory / "app-resources",
                "common/nested/all.txt", "macos/mac.txt", "linux/linux.txt",
                "common/.DS_Store", "macos/.DS_Store", "common/nested/.DS_Store", "common/.git/config",
            ),
        )
        bundle = build(app, output)
    }

    @Test
    fun `starts without an installed Java, with its JVM arguments and Compose's properties`() {
        val appFolder = bundle / "Contents/app"

        val expected = mapOf(
            "java.home" to (bundle / "Contents/runtime/Contents/Home").pathString,
            "example.quotes" to """it's "a\'b" \\ c""",
            "example.folder" to """C:\my apps\""",
            "compose.application.resources.dir" to (appFolder / "resources").pathString,
            "compose.application.configure.swing.globals" to "true",
            "skiko.library.path" to appFolder.pathString,
        )
        val properties = runApp().valuesOf("property").associate { it.substringBefore('=') to it.substringAfter('=') }

        assertEquals(expected, properties.filterKeys { it in expected })
    }

    @Test
    fun `its Java runtime has the modules of Compose, those the app names and what they require`() {
        assertEquals(
            expected = [
                "java.base", "java.datatransfer", "java.desktop", "java.instrument", "java.logging", "java.prefs",
                "java.xml", "jdk.crypto.ec",
            ],
            actual = (bundle / "Contents/runtime/Contents/Home/release").readText()
                .substringAfter("MODULES=\"").substringBefore('"').split(' ').sorted(),
        )
    }

    @Test
    fun `finds its resources for macOS without those of Finder and Git, and the content of two jars with the same name`() {
        val appOutput = runApp()

        assertEquals(["mac.txt", "nested/all.txt"], appOutput.valuesOf("resource").sorted())
        assertEquals(["data.txt=true", "ui.txt=true"], appOutput.valuesOf("classpath").sorted())
    }

    @Test
    fun `has only the Skiko library of this Mac, outside the jars`() {
        val nativeLibraries = (bundle / "Contents/app").listDirectoryEntries().map { it.name }.filter { "libskiko" in it }

        assertEquals([skikoLibraryOfThisMac], nativeLibraries)
    }

    @Test
    fun `shows its name, version, bundle id and Java's icon`() {
        assertEquals(app.name, Normalizer.normalize(infoPlistValue("CFBundleName"), Normalizer.Form.NFC))
        assertEquals("1.2.0", infoPlistValue("CFBundleShortVersionString"))
        assertEquals("com.example.app", infoPlistValue("CFBundleIdentifier"))
        assertEquals(true, (bundle / "Contents/Resources" / infoPlistValue("CFBundleIconFile")).exists())
    }

    @Test
    fun `has a valid signature, also with a composed letter in its name`() {
        assertEquals("", run("/usr/bin/codesign", "--verify", "--deep", "--strict", bundle.pathString).stderr)
    }

    @Test
    fun `is the same when made over an earlier and a half-made one`() {
        val firstFiles = bundle.contentHashes()
        (bundle / "Contents/app/old.jar").writeText("old")
        (output / "${app.name}.app.unfinished/files/old.jar").createParentDirectories().writeText("old")

        val _ = build(app, output)

        assertEquals(firstFiles, bundle.contentHashes())
        assertEquals([bundle], output.listDirectoryEntries())
    }

    @Test
    fun `names a module that the JDK does not have`(@TempDir directory: Path) {
        val app = createExampleApp(directory, jdkModules = ["java.missing"])

        val exception = assertFailsWith<DesktopPackagingException> { build(app, directory / "output") }

        assertContains(exception.message, "Module java.missing not found")
        assertEquals([], (directory / "output").listDirectoryEntries())
    }

    @Test
    fun `refuses an app resource that two folders hold`(@TempDir directory: Path) {
        val resources = createAppResources(directory / "app-resources", "common/settings.txt", "macos/settings.txt")
        val app = createExampleApp(directory, appResources = resources)

        val exception = assertFailsWith<DesktopPackagingException> { build(app, directory / "output") }

        assertContains(exception.message, "The app resource 'settings.txt' is in '${resources / "macos"}'")
    }

    @Test
    fun `leaves no process and no files behind when cancelled`(@TempDir directory: Path) = runBlocking {
        val processIds = directory / "process-ids"
        val jdkWithEndlessTool = directory / "jdk"
        val jlink = (jdkWithEndlessTool / "bin/jlink").createParentDirectories()
        jlink.writeText("#!/bin/sh\nsleep 600 &\necho $$ $! > '$processIds.tmp'\nmv '$processIds.tmp' '$processIds'\nwait\n")
        jlink.toFile().setExecutable(true)
        val app = createExampleApp(directory)

        val build = launch { build(app, jdkWithEndlessTool, directory / "output") }
        while (!processIds.exists()) delay(10.milliseconds)
        build.cancelAndJoin()

        val processes = processIds.readText().trim().split(' ').map { it.toLong() }
        assertEquals([], processes.filter { ProcessHandle.of(it).getOrNull()?.isAlive == true })
        assertEquals([], (directory / "output").listDirectoryEntries())
    }

    private fun build(app: DesktopApp, output: Path): Path = runBlocking { build(app, jdkHome, output) }

    private suspend fun build(app: DesktopApp, jdkHome: Path, output: Path): Path =
        buildMacosApp(app, MacosSettings(bundleId = "com.example.app"), jdkHome, output)

    private fun createAppResources(root: Path, vararg files: String): Path {
        files.forEach { (root / it).createParentDirectories().writeText(it) }
        return root.createDirectories()
    }

    private fun runApp(): List<String> = run((bundle / "Contents/MacOS" / app.name).pathString).stdout.lines()

    private fun List<String>.valuesOf(kind: String): List<String> =
        filter { it.startsWith("$kind ") }.map { it.removePrefix("$kind ") }

    private fun infoPlistValue(key: String): String =
        run("/usr/bin/plutil", "-extract", key, "raw", (bundle / "Contents/Info.plist").pathString).stdout.trim()

    private fun Path.contentHashes(): Map<String, String> =
        walk().associate { it.relativeTo(this).pathString to it.sha256String() }

    private fun run(vararg command: String): ProcessResult.WithOutputs = runBlocking {
        val result = runProcess(
            command = command.toList(),
            configureEnvironment = { clear() },
            outputMode = ProcessOutputMode.capture(),
        )
        assertEquals(0, result.exitCode.value, "${command.first()} should succeed:\n${result.stderr}")
        result
    }
}
