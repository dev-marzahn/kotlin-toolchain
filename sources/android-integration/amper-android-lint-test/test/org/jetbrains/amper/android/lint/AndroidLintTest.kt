package org.jetbrains.amper.android.lint

import org.jetbrains.amper.test.runTestWithMdc
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.fail
import kotlin.time.Duration.Companion.minutes

class AndroidLintTest {
    @TempDir
    lateinit var tempDir: Path

    private val app by lazy { SampleApp(tempDir / "project") }
    private val tools by lazy { LintTools(tempDir) }
    private val reports by lazy {
        LintReports(tempDir / "reports/lint.txt", tempDir / "reports/lint.html", tempDir / "reports/lint.xml")
    }

    @BeforeTest
    fun writeApp() = app.write()

    @Test
    fun `finds problems in code, resources, the manifest and the build file, also with the checks of an AAR`() = lintTest {
        val library = app.experimentalAnnotations(tools.aar(EXPERIMENTAL_ANNOTATIONS))

        val result = completedCheck(app.lintModule([library]))

        val places = result.findings.map { Place(it.id, it.severity, it.file, it.line) }
        assertContains(places, Place("SdCardPath", LintSeverity.Warning, app.kotlinFile, 3))
        assertContains(places, Place("NewApi", LintSeverity.Error, app.javaFile, 7))
        assertContains(places, Place("UnsafeOptInUsageError", LintSeverity.Error, app.javaFile, 8))
        assertContains(places, Place("HardcodedText", LintSeverity.Warning, app.layout, 4))
        assertContains(places, Place("HardcodedDebugMode", LintSeverity.Fatal, app.manifest, 3))
        assertContains(places, Place("GradleDynamicVersion", LintSeverity.Warning, app.buildFile, 3))
        assertNull(result.createdBaseline)
        assertEquals([], result.findings.filter { it.id in checksForNewerVersions })
        for (report in [reports.text, reports.html, reports.xml]) {
            assertContains(report.readText(), "SdCardPath")
        }
    }

    @Test
    fun `gives each of two problems on one line its column`() = lintTest {
        app.kotlinFile.write("""val folders = "/sdcard/Download" to "/sdcard/Music"""")

        val findings = completedCheck(app.lintModule()).findings.filter { it.id == "SdCardPath" }

        assertEquals([1 to 16, 1 to 38], findings.map { it.line to it.column })
    }

    @Test
    fun `a problem in the merged manifest is found on the line of its attribute in the source`() = lintTest {
        app.manifest.write(
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application
                    android:label="App"
                    android:allowBackup="false" />
            </manifest>
            """,
        )

        val finding = completedCheck(app.lintModuleWithMergedManifest()).findings.single { it.id == "DataExtractionRules" }

        assertEquals(app.manifest to 4, finding.file to finding.line)
    }

    @Test
    fun `writes a missing baseline, then returns only what is not in it`() = lintTest {
        val settings = LintSettings(baseline = app.directory / "lint-baseline.xml")

        val first = completedCheck(app.lintModule(), settings)
        val newFile = app.directory / "src/com/example/app/Cache.kt"
        newFile.write("""val cache = "/sdcard/Cache"""")
        val second = completedCheck(app.lintModule(), settings)

        assertEquals(settings.baseline, first.createdBaseline)
        assertContains(first.findings.map { it.file }, app.kotlinFile)
        assertNull(second.createdBaseline)
        assertEquals([newFile], second.withoutHints().map { it.file })
    }

    @Test
    fun `a baseline recorded in Gradle's folders hides the same findings in the toolchain's folders, and no others`() = lintTest {
        val recorded = recordBaselineInFoldersOfGradle(filesOfAndroidApp)
        assertContains(recorded.readText(), "id=\"IconXmlAndPng\"")
        assertContains(recorded.readText(), "Missing density variation folders in `src/smoke/res`")

        val movedApp = SampleApp(tempDir / "R&D")
        val module = movedApp.writeInFoldersOfToolchain(filesOfAndroidApp)
        val baseline = recorded.copyTo(movedApp.directory / "lint-baseline.xml")

        assertEquals([], completedCheck(module, LintSettings(baseline = baseline)).withoutHints())

        val sameNameInOtherSourceSet = movedApp.directory / "src@smoke/com/example/Main.kt"
        sameNameInOtherSourceSet.createParentDirectories()
        (movedApp.directory / "src/com/example/Main.kt").moveTo(sameNameInOtherSourceSet)
        val sameNameInOtherFolder = movedApp.directory / "generated/res/layout/main.xml"
        sameNameInOtherFolder.createParentDirectories()
        (movedApp.directory / "res/layout/main.xml").moveTo(sameNameInOtherFolder)
        val otherFindings = movedApp.directory / "res@smoke/layout/smoke.xml"
        otherFindings.write(layoutWithFindings("Bye", textSize = "8sp"))

        assertEquals(
            setOf(
                "SdCardPath" to sameNameInOtherSourceSet,
                "HardcodedText" to sameNameInOtherFolder,
                "SpUsage" to sameNameInOtherFolder,
                "UnusedResources" to sameNameInOtherFolder,
                "HardcodedText" to otherFindings,
                "SmallSp" to otherFindings,
            ),
            completedCheck(module, LintSettings(baseline = baseline)).withoutHints().map { it.id to it.file }.toSet(),
        )
        assertEquals(recorded.readText(), baseline.readText())
    }

    @Test
    fun `a baseline of a multiplatform module in Gradle's folders hides the same findings in an app and in a library`() = lintTest {
        val settings = LintSettings(baseline = recordBaselineInFoldersOfGradle(filesOfMultiplatformApp))

        val movedToApp = SampleApp(tempDir / "moved-app").writeInFoldersOfToolchain(filesOfMultiplatformApp)
        val movedToLibrary =
            SampleApp(tempDir / "moved-library").writeLibraryInFoldersOfToolchain(filesOfMultiplatformLibrary)

        assertEquals([], completedCheck(movedToApp, settings).withoutHints())
        assertEquals([], completedCheck(movedToLibrary, settings).withoutHints())
    }

    @Test
    fun `follows a lint_xml above the module, unless a config is named`() = lintTest {
        (tempDir / "project/lint.xml").write(
            """<lint><issue id="HardcodedDebugMode" severity="ignore" /></lint>""",
        )
        val config = tempDir / "config/lint.xml"
        config.write("<lint />")

        val severities = completedCheck(app.lintModule()).severities()
        val severitiesWithNamedConfig = completedCheck(app.lintModule(), LintSettings(config)).severities()

        assertNull(severities["HardcodedDebugMode"])
        assertEquals(LintSeverity.Warning, severities["SdCardPath"])
        assertEquals(LintSeverity.Fatal, severitiesWithNamedConfig["HardcodedDebugMode"])
    }

    @Test
    fun `finds a problem on a line that XML can't represent, and matches it with the baseline`() = lintTest {
        app.kotlinFile.write("val downloads = \"/sdcard/\u001B[1mDownload\u001B[0m\"")
        val settings = LintSettings(baseline = app.directory / "lint-baseline.xml")

        val first = completedCheck(app.lintModule(), settings)
        val second = completedCheck(app.lintModule(), settings)

        assertContains(first.findings.map { it.id to it.file }, "SdCardPath" to app.kotlinFile)
        assertNull(second.severities()["SdCardPath"])
    }

    @Test
    fun `says that the checks of an AAR could not be loaded`() = lintTest {
        val library = app.experimentalAnnotations(tools.aar(EXPERIMENTAL_ANNOTATIONS))
        val checks = library.directory / "lint.jar"
        checks.writeText("not a jar")

        assertContains(completedCheck(app.lintModule([library])).messages, checks.pathString)
        assertEquals("", completedCheck(app.lintModule()).messages)
    }

    @Test
    fun `disable wins over the module's lint_xml, which wins over warningsAsErrors and the named config`() = lintTest {
        (app.directory / "lint.xml").write(
            """
            <lint>
                <issue id="MissingApplicationIcon" severity="error" />
                <issue id="SdCardPath" severity="informational" />
                <issue id="UnusedResources" severity="warning" />
            </lint>
            """,
        )
        val config = tempDir / "config/lint.xml"
        config.write(
            """
            <lint>
                <issue id="HardcodedDebugMode" severity="ignore" />
                <issue id="SdCardPath" severity="error" />
            </lint>
            """,
        )

        val severities = completedCheck(
            app.lintModule(),
            LintSettings(config, warningsAsErrors = true, disable = ["MissingApplicationIcon"]),
        ).severities()

        assertNull(severities["MissingApplicationIcon"])
        assertEquals(LintSeverity.Error, severities["HardcodedText"])
        assertEquals(LintSeverity.Warning, severities["UnusedResources"])
        assertEquals(LintSeverity.Hint, severities["SdCardPath"])
        assertNull(severities["HardcodedDebugMode"])
    }

    @Test
    fun `checks that Lint could not run are a failure, whatever the settings ignore`() = lintTest {
        val baseline = app.directory / "lint-baseline.xml"
        (app.directory / "lint.xml").write(
            """
            <lint>
                <issue id="all" severity="ignore" />
                <issue id="LintError" severity="ignore" />
                <issue id="NewApi" severity="error" />
            </lint>
            """,
        )

        val result = check(
            app.lintModule(classes = []),
            LintSettings(baseline = baseline, disable = ["Lint", "LintError"]),
        )

        assertIs<LintResult.Failed>(result)
        assertContains(result.reason, "No `.class` files were found")
        assertEquals(["NewApi"], result.findings.map { it.id })
        assertFalse(baseline.exists(), "A failed check should not write a baseline")
    }

    private fun lintTest(body: suspend () -> Unit) = runTestWithMdc(timeout = 10.minutes) { body() }

    private suspend fun recordBaselineInFoldersOfGradle(files: List<MovedFile>): Path {
        val gradleApp = SampleApp(tempDir / "gradle")
        val baseline = gradleApp.directory / "lint-baseline.xml"
        val recording = completedCheck(gradleApp.writeInFoldersOfGradle(files), LintSettings(baseline = baseline))
        val filesWithFindings = recording.findings.map { it.file }.toSet()
        assertEquals([], files.map { gradleApp.directory / it.inGradle } - filesWithFindings)
        return baseline
    }

    private suspend fun completedCheck(
        module: LintModule,
        settings: LintSettings = LintSettings(),
    ): LintResult.Completed = when (val result = check(module, settings)) {
        is LintResult.Completed -> result
        is LintResult.Failed -> fail(result.reason)
    }

    private suspend fun check(module: LintModule, settings: LintSettings): LintResult =
        tools.androidLint().check(module, settings, reports, workDirectory = tempDir / "work")
}

private val checksForNewerVersions = ["GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion"]

private fun LintResult.Completed.severities(): Map<String, LintSeverity> = findings.associate { it.id to it.severity }

private fun LintResult.Completed.withoutHints(): List<LintFinding> = findings.filter { it.severity != LintSeverity.Hint }

private data class Place(val id: String, val severity: LintSeverity, val file: Path, val line: Int?)
