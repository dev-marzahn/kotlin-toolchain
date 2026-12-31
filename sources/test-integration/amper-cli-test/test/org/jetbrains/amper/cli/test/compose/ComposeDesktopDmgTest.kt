/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.cli.test.compose

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jetbrains.amper.cli.test.CliTestBase
import org.jetbrains.amper.cli.test.utils.assertFileContentEquals
import org.jetbrains.amper.cli.test.utils.assertStderrContains
import org.jetbrains.amper.cli.test.utils.assertStdoutContains
import org.jetbrains.amper.cli.test.utils.getTaskOutputPath
import org.jetbrains.amper.cli.test.utils.javaHomeOfTestedDistribution
import org.jetbrains.amper.cli.test.utils.runSlowTest
import org.jetbrains.amper.processes.output.ProcessOutputMode
import org.jetbrains.amper.processes.runProcess
import org.jetbrains.amper.system.info.SystemInfo
import org.jetbrains.amper.test.MacOnly
import org.jetbrains.amper.test.NeedsExecutables
import org.jetbrains.amper.test.processes.LineAwaitingProcessOutputListener
import org.jetbrains.amper.test.processes.TestReporterProcessOutputListener
import org.jetbrains.amper.test.processes.checkExitCodeIsZero
import org.junit.jupiter.api.Tag
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

@Tag("cli-test-group-compose")
class ComposeDesktopDmgTest : CliTestBase() {

    @Test
    @MacOnly
    @NeedsExecutables
    fun `package command makes a DMG without a JVM, and its app starts without an installed Java`() = runSlowTest {
        val projectDir = testProject("compose-desktop-dmg")

        val result = runCli(
            projectDir = projectDir,
            "package", "--format=dmg",
            amperJavaHomeMode = javaHomeOfTestedDistribution,
        )

        val dmg = result.getTaskOutputPath(":desktop-app:dmgJvm") / "Example App-1.2.0.dmg"
        result.assertStdoutContains("Package created at: $dmg")
        withMounted(dmg) { volume ->
            val app = volume / "Example App.app"
            assertDescribesTheApp(app / "Contents/Info.plist")
            assertFileContentEquals(
                expected = projectDir / "desktop-app/packaging/icon.icns",
                actual = app / "Contents/Resources/Example App.icns",
            )
            assertEquals(
                expected = [
                    "java.base", "java.datatransfer", "java.desktop", "java.instrument", "java.logging", "java.prefs",
                    "java.sql", "java.transaction.xa", "java.xml", "jdk.crypto.ec",
                ],
                actual = modulesOfRuntime(app),
            )
            assertEquals(
                expected = ["greeting.txt", "system.txt"],
                actual = (app / "Contents/app/resources").listDirectoryEntries().map { it.name }.sorted(),
            )
            assertEquals(
                expected = ["libskiko-${SystemInfo.CurrentHost.familyArch}.dylib"],
                actual = (app / "Contents/app").listDirectoryEntries().filter { it.extension == "dylib" }.map { it.name },
            )
            runTool("/usr/bin/codesign", "--verify", "--deep", "--strict", app.pathString)
            assertShowsItsWindow(app)
        }
    }

    @Test
    fun `dmg format is rejected for a module without desktopApp settings`() = runSlowTest {
        val result = runCli(
            projectDir = testProject("compose-desktop-dmg"),
            "package", "-f", "dmg", "--module=database",
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        )
        result.assertStderrContains(
            "The 'dmg' package format is only supported for modules with the 'settings.jvm.desktopApp' setting, " +
                    "but module 'database' doesn't have it."
        )
    }

    @Test
    fun `dmg format is rejected for a project without desktopApp settings`() = runSlowTest {
        val result = runCli(
            projectDir = testProject("jvm-hello-world"),
            "package", "-f", "dmg",
            expectedExitCode = 1,
            assertEmptyStdErr = false,
        )
        result.assertStderrContains(
            "The 'dmg' package format is only supported for modules with the 'settings.jvm.desktopApp' setting, " +
                    "but there are no such modules in the project."
        )
    }

    private suspend fun assertDescribesTheApp(infoPlist: Path) {
        val expected = mapOf(
            "CFBundleName" to "Example App",
            "CFBundleExecutable" to "Example App",
            "CFBundleIconFile" to "Example App.icns",
            "CFBundleIdentifier" to "com.example.app",
            "CFBundleShortVersionString" to "1.2.0",
            "CFBundleVersion" to "1.2.0",
        )
        val actual = expected.keys.associateWith { key ->
            runTool("/usr/bin/plutil", "-extract", key, "raw", infoPlist.pathString).trim()
        }
        assertEquals(expected, actual)
    }

    private fun modulesOfRuntime(app: Path): List<String> =
        (app / "Contents/runtime/Contents/Home/release").readText()
            .substringAfter("MODULES=\"").substringBefore('"').split(' ').sorted()

    private suspend fun assertShowsItsWindow(app: Path) {
        val expected: List<String> = [
            "Hello from a file for every system",
            "Hello from a file for macOS",
            "Channel: early access",
            "SQLite 3.55.0",
            "Java from ${app / "Contents/runtime/Contents/Home"}",
            "Window shown",
        ]
        val output = outputWithoutEnvironmentUntil("Window shown", executable = app / "Contents/MacOS/Example App")
        assertEquals(expected, output.filter { it in expected }, "The app printed:\n${output.joinToString("\n")}")
    }

    private suspend fun outputWithoutEnvironmentUntil(lastLine: String, executable: Path): List<String> {
        val listener = LineAwaitingProcessOutputListener { it == lastLine }
        withContext(Dispatchers.IO) {
            val process = launch {
                runProcess(
                    command = [executable.pathString],
                    configureEnvironment = { clear() },
                    outputMode = ProcessOutputMode.listen(
                        TestReporterProcessOutputListener(executable.name, testReporter) + listener
                    ),
                )
            }
            withTimeout(1.minutes) { listener.awaitLine() }
            process.cancel()
        }
        return listener.outputLines
    }

    private suspend fun withMounted(dmg: Path, block: suspend (volume: Path) -> Unit) {
        val volume = tempRoot / "volume"
        runTool("/usr/bin/hdiutil", "attach", "-nobrowse", "-readonly", "-mountpoint", volume.pathString, dmg.pathString)
        try {
            block(volume)
        } finally {
            withContext(NonCancellable) {
                runTool("/usr/bin/hdiutil", "detach", "-force", volume.pathString)
            }
        }
    }

    @IgnorableReturnValue
    private suspend fun runTool(vararg command: String): String =
        runProcess(command = command.toList(), outputMode = ProcessOutputMode.capture()).checkExitCodeIsZero().stdout
}
