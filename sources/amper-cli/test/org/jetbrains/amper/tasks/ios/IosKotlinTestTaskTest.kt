package org.jetbrains.amper.tasks.ios

import org.apache.maven.artifact.versioning.ComparableVersion
import org.jetbrains.amper.ProcessRunner
import org.jetbrains.amper.cli.UserReadableError
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.ProvidedDependencies
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.aomBuilder.readProjectModel
import org.jetbrains.amper.frontend.project.AmperProjectContext
import org.jetbrains.amper.problems.reporting.NoopProblemReporter
import org.jetbrains.amper.tasks.AllRunSettings
import org.jetbrains.amper.tasks.android.testExecutionContext
import org.jetbrains.amper.tasks.native.NativeLinkTask
import org.jetbrains.amper.test.MacOnly
import org.jetbrains.amper.test.runTestWithMdc
import org.jetbrains.amper.util.BuildType
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectory
import kotlin.io.path.createParentDirectories
import kotlin.io.path.div
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class IosKotlinTestTaskTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    @MacOnly
    fun `a missing simulator is reported as an error the user can fix`() = runTestWithMdc {
        val module = readIosModule()
        val platform = Platform.IOS_SIMULATOR_ARM64
        val dependencies = ProvidedDependencies()
        val task = IosKotlinTestTask(
            taskName = IosKotlinTestTask.Name(Compilation(module, platform)),
            module = module,
            runSettings = AllRunSettings(),
            platform = platform,
            buildType = BuildType.Debug,
            processRunner = ProcessRunner(telemetryDir = tempDir),
            linkedTestBinaryDependency = dependencies.provide(
                NativeLinkTask.Name.Link(Compilation(module, platform, isTest = true, BuildType.Debug)),
                NativeLinkTask.Result(linkedBinary = tempDir / "test.kexe"),
            ),
            xcodeEnvironmentDependency = dependencies.provide(
                XcodeEnvironmentTask.Name,
                XcodeEnvironmentTask.Result(xcodeWithoutSimulators()),
            ),
        )

        val error = assertFailsWith<UserReadableError> {
            with(testExecutionContext(dependencies.results)) { task.run() }
        }

        assertEquals(
            "No iOS simulator is available to run the tests of module 'shared': " +
                    "install one in Xcode, or test another platform with `test --platform=<platform>`.",
            error.message,
        )
    }

    private suspend fun readIosModule(): AmperModule = with(NoopProblemReporter) {
        val projectRoot = (tempDir / "shared").createDirectory()
        (projectRoot / "module.yaml").writeText("product: { type: kmp/lib, platforms: [ iosSimulatorArm64 ] }")
        val projectContext = checkNotNull(AmperProjectContext.create(rootDir = projectRoot, buildDir = null))
        projectContext.readProjectModel(pluginData = [], mavenPluginXmls = []).modules.single()
    }

    private fun xcodeWithoutSimulators(): XcodeEnvironment {
        val developerDirectory = tempDir / "Xcode.app/Contents/Developer"
        val xcrun = (developerDirectory / "usr/bin/xcrun").createParentDirectories()
        xcrun.writeText("#!/bin/sh\necho '{ \"devices\" : { } }'\n")
        xcrun.setPosixFilePermissions(PosixFilePermissions.fromString("rwxr-xr-x"))
        return XcodeEnvironment(developerDirectory, version = ComparableVersion("27.0"))
    }
}
