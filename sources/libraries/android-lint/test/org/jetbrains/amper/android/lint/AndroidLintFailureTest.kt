package org.jetbrains.amper.android.lint

import com.android.tools.lint.CRASH_OF_STAND_IN
import com.android.tools.lint.Main
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.RandomAccessFile
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.pathString
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.toPath
import kotlin.io.path.writeText
import kotlin.jvm.optionals.getOrNull
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

private const val PLATFORM = "android-36"

class AndroidLintFailureTest {
    @TempDir
    lateinit var tempDir: Path

    private val project by lazy { tempDir / "project" }
    private val manifest by lazy { project / "app/AndroidManifest.xml" }
    private val sources by lazy { project / "app/src/main/kotlin" }
    private val sdkHome by lazy { tempDir / "sdk" }
    private val reports by lazy { LintReports(tempDir / "lint.txt", tempDir / "lint.html", tempDir / "lint.xml") }

    @BeforeTest
    fun writeManifestAndSdk() {
        manifest.write("<manifest/>")
        (sdkHome / "platforms" / PLATFORM / "android.jar").write("")
        (sdkHome / "platforms" / PLATFORM / "data/api-versions.xml").write("<api/>")
    }

    @Test
    fun `a Lint that does not start is a failure`() = runTest {
        assertContains(failureOf(), "com.android.tools.lint.Main")
    }

    @Test
    fun `a crash of Lint is a failure, also when its other threads live on`() = runTest {
        val standIn = [Main::class, Unit::class].map { it.java.protectionDomain.codeSource.location.toURI().toPath() }

        assertContains(failureOf(lint(classpath = standIn)), CRASH_OF_STAND_IN)
    }

    @Test
    fun `a missing Android platform is a failure`() = runTest {
        val missing = tempDir / "nowhere"

        assertContains(failureOf(lint(sdkHome = missing)), missing.pathString)
    }

    @Test
    fun `a missing or broken config is a failure`() = runTest {
        val config = tempDir / "config.xml"

        assertContains(failureOf(settings = LintSettings(config = config)), config.pathString)
        config.writeText("<lint>")
        assertContains(failureOf(settings = LintSettings(config = config)), config.pathString)
    }

    @Test
    fun `a broken lint_xml above the module or in its folders is a failure`() = runTest {
        for (folder in [project, project / "app", project / "app/src", sources, sources / "com/example", project / "shared"]) {
            val config = folder / "lint.xml"
            config.write("<lint>")

            assertContains(failureOf(), config.pathString)
            config.deleteExisting()
        }
    }

    @Test
    fun `a failed check leaves no reports of an earlier one`() = runTest {
        val earlierReports = [reports.text, reports.html, reports.xml]
        earlierReports.forEach { it.writeText("") }

        failureOf(lint(sdkHome = tempDir / "nowhere"))

        assertEquals([], earlierReports.filter { it.exists() })
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    fun `an unreadable report is a failure`() = runTest {
        assertContains(failureOf(lint(javaHome = javaHomeRunning("exit 0"))), reports.xml.pathString)
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    fun `a crash after Lint wrote the baseline leaves no baseline`() = runTest {
        val baseline = project / "app/lint-baseline.xml"
        val javaHome = javaHomeRunning("case \"$*\" in *--report-only*) echo '<issues/>' > '$baseline'; exit 1;; esac")

        assertContains(failureOf(lint(javaHome = javaHome), LintSettings(baseline = baseline)), "exit code 1")

        assertFalse(baseline.exists())
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    fun `cancelling a check ends its process`() = runBlocking(Dispatchers.IO) {
        val startedProcess = tempDir / "started"
        assertEquals(0, ProcessBuilder("mkfifo", startedProcess.pathString).start().waitFor())
        val javaHome = javaHomeRunning("echo $$ > '$startedProcess'; exec sleep 600")

        RandomAccessFile(startedProcess.toFile(), "rw").use { pipe ->
            val check = async { check(lint(javaHome = javaHome)) }
            check.invokeOnCompletion { pipe.writeBytes("no process\n") }
            val process = ProcessHandle.of(pipe.readLine().toLong()).getOrNull()
            check.cancelAndJoin()

            assertNotEquals(true, process?.isAlive, "The process should end with the check")
        }
    }

    private suspend fun failureOf(lint: AndroidLint = lint(), settings: LintSettings = LintSettings()): String =
        assertIs<LintResult.Failed>(check(lint, settings)).reason

    private suspend fun check(lint: AndroidLint, settings: LintSettings = LintSettings()): LintResult =
        lint.check(appModule(), settings, reports, workDirectory = tempDir / "work")

    private fun lint(
        classpath: List<Path> = [tempDir],
        sdkHome: Path = this.sdkHome,
        javaHome: Path = Path(System.getProperty("java.home")),
    ) = AndroidLint(version = "32.5.3", classpath, javaHome, sdkHome)

    private fun appModule() = LintModule(
        name = "app",
        type = LintModuleType.Application,
        directory = project / "app",
        buildDirectory = project / "build",
        variant = "debug",
        namespace = "com.example.app",
        applicationId = "com.example.app",
        sdkLevels = LintSdkLevels(min = 24, target = 36, compilePlatform = PLATFORM),
        javaVersion = 17,
        sources = LintSources(manifests = [manifest], code = [sources], resources = [project / "shared/res"]),
        mergedManifest = manifest,
        manifestOrigins = null,
        classes = [],
        compileClasspath = [],
        runtimeClasspath = [],
    )

    private fun javaHomeRunning(script: String): Path {
        val javaHome = tempDir / "jdk"
        val java = (javaHome / "bin").createDirectories() / "java"
        java.writeText("#!/bin/sh\n$script\n")
        java.setPosixFilePermissions(PosixFilePermissions.fromString("rwxr-xr-x"))
        return javaHome
    }
}

private fun Path.write(text: String) {
    createParentDirectories()
    writeText(text)
}
