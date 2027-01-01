package org.jetbrains.amper.cli.test.android

import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.getTaskOutputPath
import org.jetbrains.amper.cli.test.utils.javaHomeOfTestedDistribution
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.test.AmperCliResult
import org.jetbrains.amper.test.EXECUTABLES_TAG
import org.jetbrains.amper.test.android.AndroidTools
import org.jetbrains.amper.test.processes.checkExitCodeIsZero
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.pathString
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val PROFILE_ENTRY = "assets/dexopt/baseline.prof"
private const val PROFILE_METADATA_ENTRY = "assets/dexopt/baseline.profm"
private const val LIBRARY_CLASS_RULE = "Landroidx/startup/AppInitializer;"

private val rulesForEachVariant = setOf(
    "Lcom/example/profile/MainActivity;",
    "HSPLcom/example/profile/MainActivity;->onCreate(Landroid/os/Bundle;)V",
    "SPLcom/example/profile/common/Greeter;->greet()Ljava/lang/String;",
)
private const val RULE_OF_RELEASE = "PLcom/example/profile/Details;->describe()Ljava/lang/String;"
private const val RULE_OF_SMOKE = "HLcom/example/profile/Details;->describeAll()Ljava/util/List;"
private const val RULE_OF_DESUGARED_LIBRARY = "HSPLj$/time/LocalDate;->now()Lj$/time/LocalDate;"

@Tag("cli-test-group-android")
@Tag(EXECUTABLES_TAG)
class AndroidBaselineProfileTest : CliTestBase() {

    @Test
    fun `an APK that is not debuggable has the profile of the app, its variant and its libraries for the names in its dex files`() = runSlowTest {
        val result = build(testProject("android/baseline-profiles"), "debug", "release", "smoke")

        assertEquals([], profileEntriesOf(result.apkOf("app", "Debug")))
        assertEquals(
            mapOf(
                "Release" to (rulesForEachVariant + RULE_OF_RELEASE).withTheirClasses(),
                "Smoke" to (rulesForEachVariant + RULE_OF_SMOKE).withTheirClasses(),
            ),
            ["Release", "Smoke"].associateWith { result.profileOf(it).ofApp() },
        )
        ["Release", "Smoke"].forEach { variant ->
            val profile = result.profileOf(variant)
            assertTrue(LIBRARY_CLASS_RULE in profile, "No rule of a library in $profile")
            assertTrue(RULE_OF_DESUGARED_LIBRARY in profile, "No rule of the desugared library in $profile")
            assertRenamed("Lcom/example/profile/common/Greeter;", result.apkOf("app", variant))
        }
    }

    @Test
    fun `an APK is packed again only after a change of a profile, and then equals one from a clean build`() = runSlowTest {
        val projectDir = testProject("android/baseline-profiles")
        val profiles = projectDir / "app" / "baselineProfiles"
        val first = build(projectDir, "release").apkOf("app", "Release").getLastModifiedTime()
        assertEquals(first, build(projectDir, "release").apkOf("app", "Release").getLastModifiedTime())

        val hotGreeting = "HLcom/example/profile/common/Greeter;->greet()Ljava/lang/String;"
        (profiles / "start.txt").writeText("")
        (profiles / "greeting.txt").writeText(hotGreeting)
        assertBuiltLikeClean(projectDir, buildName = "edited", rules = setOf(hotGreeting, RULE_OF_RELEASE))

        val activity = "Lcom/example/profile/MainActivity;"
        (profiles / "added.txt").writeText(activity)
        assertBuiltLikeClean(projectDir, buildName = "added", rules = setOf(hotGreeting, activity, RULE_OF_RELEASE))

        (profiles / "greeting.txt").deleteExisting()
        assertBuiltLikeClean(projectDir, buildName = "removed", rules = setOf(activity, RULE_OF_RELEASE))
    }

    private suspend fun assertBuiltLikeClean(projectDir: Path, buildName: String, rules: Set<String>) {
        val incremental = build(projectDir, "release")
        val clean = build(projectDir, "release", buildOutputRoot = tempRoot / buildName)
        assertEquals(rules.withTheirClasses(), incremental.profileOf("Release").ofApp())
        assertContentEquals(clean.apkOf("app", "Release").readBytes(), incremental.apkOf("app", "Release").readBytes())
    }

    @Test
    fun `an app without rules has the profile of its libraries`() = runSlowTest {
        val projectDir = testProject("android/baseline-profiles")
        projectDir.deleteProfiles()

        val profile = build(projectDir, "release").profileOf("Release")

        assertEquals(setOf(), profile.ofApp())
        assertTrue(LIBRARY_CLASS_RULE in profile, "No rule of a library in $profile")
    }

    @Test
    fun `rules that name none of the app's own classes fail the build`() = runSlowTest {
        val projectDir = testProject("android/baseline-profiles")
        val start = projectDir / "app" / "baselineProfiles" / "start.txt"
        projectDir.deleteProfiles(except = start)
        start.writeText("Lcom/example/profile/Renamed;\nLandroidx/startup/AppInitializer;\n")

        val result = build(projectDir, "release", expectedExitCode = 1)

        result.assertStderrContains("The baseline profile of the app has none of the app's own classes")
        result.assertStderrContains(start.pathString)
    }

    @Test
    fun `a rule that can't be read fails the build`() = runSlowTest {
        val projectDir = testProject("android/baseline-profiles")
        val start = projectDir / "app" / "baselineProfiles" / "start.txt"
        start.writeText("Lcom/example/profile/MainActivity;\ncom.example.profile.Details\n")

        val result = build(projectDir, "release", expectedExitCode = 1)

        result.assertStderrContains("${start.pathString}:2: com.example.profile.Details")
    }

    private suspend fun build(
        projectDir: Path,
        vararg variants: String,
        expectedExitCode: Int = 0,
        buildOutputRoot: Path = tempRoot / "build",
    ): AmperCliResult = runCli(
        projectDir,
        "build", *variants.map { "--variant=$it" }.toTypedArray(),
        expectedExitCode = expectedExitCode,
        assertEmptyStdErr = expectedExitCode == 0,
        amperJavaHomeMode = javaHomeOfTestedDistribution,
        configureAndroidHome = true,
        buildOutputRoot = buildOutputRoot,
    )

    private fun Path.deleteProfiles(except: Path? = null) {
        ["baselineProfiles@release", "baselineProfiles@smoke"].forEach { (this / "app" / it).deleteRecursively() }
        ["start.txt", "greeting.txt"].map { this / "app" / "baselineProfiles" / it }
            .filter { it != except }
            .forEach { it.deleteExisting() }
    }

    private fun profileEntriesOf(apk: Path): List<String> = ZipFile(apk.toFile()).use { zip ->
        [PROFILE_ENTRY, PROFILE_METADATA_ENTRY].filter { zip.getEntry(it) != null }
    }

    private suspend fun AmperCliResult.profileOf(variant: String): Set<String> {
        val apk = apkOf("app", variant)
        assertEquals([PROFILE_ENTRY, PROFILE_METADATA_ENTRY], profileEntriesOf(apk))
        val profile = tempRoot / "$variant.prof"
        val rules = tempRoot / "$variant-rules.txt"
        ZipFile(apk.toFile()).use { zip ->
            profile.writeBytes(zip.getInputStream(zip.getEntry(PROFILE_ENTRY)).use { it.readBytes() })
        }
        AndroidTools.prepareForTests().profgen(
            "dumpProfile",
            "--profile", profile.pathString,
            "--apk", apk.pathString,
            "--map", (getTaskOutputPath(":app:codeAndroid$variant") / "mapping.txt").pathString,
            "--output", rules.pathString,
        ).checkExitCodeIsZero()
        return rules.readLines().toSet()
    }

    private fun Set<String>.withTheirClasses(): Set<String> =
        this + map { rule -> "L" + rule.substringAfter('L').substringBefore("->") }

    private fun Set<String>.ofApp(): Set<String> = filterTo(mutableSetOf()) { "Lcom/example/" in it.substringBefore("->") }

    private fun assertRenamed(type: String, apk: Path) =
        assertTrue(dexFilesOf(apk).none { dex -> dex.classes.any { it.type == type } }, "R8 didn't rename $type")
}
