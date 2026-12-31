package org.jetbrains.amper.wrapper

import org.jetbrains.amper.test.assertReleasedScriptsFindTheirFiles
import org.jetbrains.amper.test.filesStartedByReleasedScripts
import org.jetbrains.amper.test.launcherStartedByReleasedScripts
import org.jetbrains.amper.test.server.ForkReleaseServer
import org.jetbrains.amper.test.server.PublishedRelease
import org.jetbrains.amper.test.whatReleasedScriptsNeed
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.createFile
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

private val releasedScripts = Path("testResources/released-scripts")

private const val nextVersion = "998.0.0"
private const val laterVersion = "999.0.0"

private val neededArchives = mapOf(
    ReleaseArchive.MacosAarch64 to "kotlin-cli-$laterVersion-macos-aarch64.tgz",
    ReleaseArchive.LinuxX64 to "kotlin-cli-$laterVersion-linux-x64.tgz",
    ReleaseArchive.Jvm to "kotlin-cli-$laterVersion-jvm.tgz",
)
private const val neededTag = "v$laterVersion"
private const val neededWrapperPathVariable = "KOTLIN_CLI_WRAPPER_PATH"
private const val neededPinningScriptVariable = "KOTLIN_CLI_PINNING_SCRIPT"
private val neededVariables: List<String> = [neededWrapperPathVariable, neededPinningScriptVariable]

private val systems: List<String> = ["Darwin arm64", "Linux x86_64", "Darwin x86_64", "Linux aarch64"]

private const val checksum = "[0-9a-f]{64}"
private val pinsMovedByRenovate = mapOf(
    "kotlin_cli_version" to """\d+\.\d+\.\d+""",
    "kotlin_cli_sha256" to checksum,
    "kotlin_cli_release_tag" to """v\d+\.\d+\.\d+""",
    "kotlin_cli_macos_aarch64_sha256" to checksum,
    "kotlin_cli_linux_x64_sha256" to checksum,
)

private const val startStandInCli = "exec \"\$KOTLIN_TOOLCHAIN_DISTRIBUTION_DIR/lib/stand-in-cli\""

@DisabledOnOs(OS.WINDOWS, disabledReason = "the kotlin script needs a POSIX shell")
class ReleasedScriptsTest {

    @TempDir
    private lateinit var tempDir: Path

    private lateinit var releases: ForkReleaseServer

    @BeforeEach
    fun startServer() {
        releases = ForkReleaseServer(tempDir, ::fillLikeTheBuild)
    }

    @AfterEach
    fun stopServer() {
        releases.close()
    }

    @Test
    fun `a later release keeps the names that released scripts rely on`() {
        val distribution = (tempDir / "distribution").createDirectory()
        fillLikeTheBuild(distribution, releases.publish(laterVersion), ReleaseArchive.Jvm)

        assertEquals(neededTag, releaseTag(laterVersion), whatReleasedScriptsNeed("the tag v<version>"))
        neededArchives.forEach { [archive, name] ->
            assertEquals(name, archive.fileName(laterVersion), whatReleasedScriptsNeed("an archive with this name"))
        }
        assertReleasedScriptsFindTheirFiles(distribution)
        assertEquals(
            neededVariables,
            [wrapperPathVariable, pinningScriptVariable],
            whatReleasedScriptsNeed("a CLI that reads the variables they set"),
        )
    }

    @Test
    fun `a released script starts a later archive when only its pins move`() {
        val later = releases.publish(laterVersion)

        scriptsOfEachRelease().forEach { scripts ->
            val project = projectWithMovedPins(scripts, later)
            val script = (project / "kotlin").toRealPath().pathString
            systems.forEach { system ->
                val run = project.runScript(system)

                val moved = "The kotlin of ${scripts.name}, with the pins of $laterVersion on $system,"
                val need = whatReleasedScriptsNeed("$launcherStartedByReleasedScripts in the archive")
                assertEquals(0, run.exitCode, "$moved failed. $need\n${run.output}")
                val [archive, wrapperPath, pinningScript] = run.output.lines().takeLast(3)
                assertContains(neededArchives.values, archive, "$moved must start an archive of that version")
                assertEquals(script, wrapperPath, "$moved must pass its own path in $neededWrapperPathVariable")
                assertEquals(script, pinningScript, "$moved must pass its own path in $neededPinningScriptVariable")
            }
        }
    }

    @Test
    fun `a released kotlin bat finds in a later archive what it starts`() {
        val later = releases.publish(laterVersion)
        val laterDownloads = "https://github.com/dev-marzahn/kotlin-toolchain/releases/download/$neededTag"

        scriptsOfEachRelease().forEach { scripts ->
            val script = BatScript((projectWithMovedPins(scripts, later) / "kotlin.bat").readLines())

            val moved = "The kotlin.bat of ${scripts.name}, with the pins of $laterVersion,"
            assertContains(
                neededArchives.values.map { "$laterDownloads/$it" },
                script.addressOfReleaseArchive(),
                "$moved must download an archive of that version",
            )
            val startedFiles = script.filesStartedFromArchive()
            assertTrue(startedFiles.isNotEmpty(), "$moved must start files of the archive")
            assertTrue(
                filesStartedByReleasedScripts.containsAll(startedFiles),
                "$moved starts $startedFiles, but only $filesStartedByReleasedScripts are sure to be in an archive",
            )
            assertContains(script.lines.assignedVariables(), neededWrapperPathVariable, "$moved must tell the CLI its path")
            assertContains(
                script.pins.assignedVariables(),
                neededPinningScriptVariable,
                "$moved must tell the CLI that it pins the version",
            )
            assertContains(
                script.function("parse_project_context").assignedVariables(),
                neededPinningScriptVariable,
                "$moved must tell the CLI when the script of a project pins the version",
            )
        }
    }

    private fun scriptsOfEachRelease(): List<Path> {
        val scriptsOfThisCode: List<Path> = [releases.publish(nextVersion).folder]
        return scriptsOfThisCode + releasedScriptFolders()
    }

    private fun projectWithMovedPins(scripts: Path, later: PublishedRelease): Path {
        val project = (tempDir / "project of ${scripts.name}").createDirectory()
        later.scripts.forEach { laterScript ->
            val script = project / laterScript.name
            script.writeText(movePins(scripts / laterScript.name, laterScript))
            script.toFile().setExecutable(true)
        }
        return project
    }

    private fun movePins(script: Path, laterScript: Path): String =
        pinsMovedByRenovate.entries.fold(script.readText()) { text, [name, form] ->
            val pin = Regex("""(?<=\b$name=)$form(?=\s)""")
            fun valueIn(scriptText: String, path: Path): String = pin.find(scriptText)?.value
                ?: fail("Renovate moves $name=$form, but ${path.parent.name}/${path.name} has no such pin")
            text.replaceFirst(valueIn(text, script), valueIn(laterScript.readText(), laterScript))
        }

    private fun Path.runScript(system: String): ScriptRun {
        val javaHome = tempDir / "java"
        writeScript(javaHome / "bin" / "java", startStandInCli)
        return startKotlinScript(
            script = this / "kotlin",
            workingDir = this,
            system = system,
            downloadRoot = releases.url,
            machineDir = this,
            tools = mapOf(
                "getconf" to "case \"$1\" in GNU_LIBC_VERSION) echo 'glibc 99.0' ;; *) echo 64 ;; esac",
                "linux64" to "exec \"$@\"",
            ),
            environment = mapOf("KOTLIN_CLI_JAVA_HOME" to javaHome.pathString),
        ).await()
    }
}

private fun releasedScriptFolders(): List<Path> {
    val folders = releasedScripts.listDirectoryEntries().filter { it.isDirectory() }
    assertTrue(folders.isNotEmpty(), "$releasedScripts has no folder with the scripts of a released version")
    folders.forEach { folder ->
        assertTrue((folder / "kotlin").exists(), "$folder lacks the release's kotlin")
        assertTrue((folder / "kotlin.bat").exists(), "$folder lacks the release's kotlin.bat")
    }
    return folders
}

private fun fillLikeTheBuild(distribution: Path, release: PublishedRelease, archive: ReleaseArchive) {
    val executables = distribution / executablesFolder
    AmperWrappers.generateLaunchers(executables)
    busyboxExecutables.forEach { (executables / it).createFile() }
    if (archive != ReleaseArchive.Jvm) writeScript(executables / "kotlin-cli", startStandInCli)
    writeScript(
        distribution / "lib" / "stand-in-cli",
        """
            echo "${archive.fileName(release.version)}"
            echo "$$wrapperPathVariable"
            echo "$$pinningScriptVariable"
        """.trimIndent(),
    )
}

private class BatScript(val lines: List<String>) {

    val pins: List<String> = lines.takeWhile { it != "goto :after_function_declarations" }

    fun function(label: String): List<String> =
        lines.dropWhile { it != ":$label" }.drop(1).takeWhile { !it.startsWith(":") }

    fun addressOfReleaseArchive(): String =
        (pins + function("select_release_archive")).mapNotNull(assignment::matchEntire)
            .fold(emptyMap<String, String>()) { known, match ->
                val [name, value] = match.destructured
                known + (name to value.replace(Regex("""%(\w+)%""")) { known[it.groupValues[1]] ?: it.value })
            }
            .getValue("kotlin_cli_url")

    fun filesStartedFromArchive(): Set<String> =
        lines.flatMap { Regex("""%kotlin_cli_target_dir%\\([\w\\.]+)""").findAll(it) }
            .map { it.groupValues[1].replace('\\', '/') }
            .toSet()
}

private val assignment = Regex("""set "?(\w+)=([^"]*)"?""")

private fun List<String>.assignedVariables(): List<String> =
    mapNotNull(assignment::matchEntire).map { it.groupValues[1] }
