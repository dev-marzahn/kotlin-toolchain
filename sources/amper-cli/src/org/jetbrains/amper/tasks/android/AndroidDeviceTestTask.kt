/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.amper.tasks.android

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.amper.android.devicetests.Adb
import org.jetbrains.amper.android.devicetests.AndroidDeviceTestsException
import org.jetbrains.amper.android.devicetests.InstallableApp
import org.jetbrains.amper.android.devicetests.TestRun
import org.jetbrains.amper.android.devicetests.TestSetup
import org.jetbrains.amper.android.devicetests.writeJUnitReport
import org.jetbrains.amper.cli.context.AmperBuildOutputRoot
import org.jetbrains.amper.cli.logging.infoNoConsole
import org.jetbrains.amper.cli.userReadableError
import org.jetbrains.amper.engine.BuildVariantAware
import org.jetbrains.amper.engine.Compilation
import org.jetbrains.amper.engine.CompilationTaskName
import org.jetbrains.amper.engine.ExecutionPool
import org.jetbrains.amper.engine.TaskDependency
import org.jetbrains.amper.engine.TaskGraphExecutionContext
import org.jetbrains.amper.engine.TestTask
import org.jetbrains.amper.engine.result
import org.jetbrains.amper.frontend.AmperModule
import org.jetbrains.amper.frontend.Platform
import org.jetbrains.amper.frontend.schema.AndroidDeviceTestSettings
import org.jetbrains.amper.stdlib.io.path.clean
import org.jetbrains.amper.system.info.OsFamily
import org.jetbrains.amper.tasks.AndroidDeviceTestRunSettings
import org.jetbrains.amper.tasks.EmptyTaskResult
import org.jetbrains.amper.test.tagFiltersWouldMatchUntaggedTests
import org.jetbrains.amper.util.BuildVariant
import org.slf4j.LoggerFactory
import kotlin.io.path.div

internal class AndroidDeviceTestTask(
    override val taskName: Name,
    private val testApp: BuiltApp,
    private val testedApp: BuiltApp?,
    private val runSettings: AndroidDeviceTestRunSettings,
    private val buildOutputRoot: AmperBuildOutputRoot,
    private val oneRunAtATime: Mutex,
    private val platformTools: TaskDependency<GetAndroidPlatformFileFromPackageTask.Result>,
) : TestTask<EmptyTaskResult>, BuildVariantAware {
    override val module: AmperModule
        get() = testApp.app.module
    override val variant: BuildVariant
        get() = testApp.app.variant
    override val platform: Platform
        get() = Platform.ANDROID
    override val executionPool: ExecutionPool
        get() = ExecutionPool.IoIntensive

    private val logger = LoggerFactory.getLogger(javaClass)

    context(executionContext: TaskGraphExecutionContext)
    override suspend fun run(): EmptyTaskResult {
        val reportsDir = buildOutputRoot.path / "reports" / module.userReadableName / platform.schemaValue
        reportsDir.clean()
        if (!runSettings.testFilters.tagFiltersWouldMatchUntaggedTests()) {
            logger.debug("Skipping the device tests of '${module.userReadableName}': they are untagged, and the tag filters exclude untagged tests")
            return EmptyTaskResult
        }

        logger.infoNoConsole("Testing module '${module.userReadableName}' on an Android device...")
        val testRun = try {
            runTests()
        } catch (e: AndroidDeviceTestsException) {
            failTask(e.message)
        }
        testRun.writeJUnitReport(reportsDir, module.userReadableName)
        testRun.failure?.let { failTask(it.message) }
        return EmptyTaskResult
    }

    context(executionContext: TaskGraphExecutionContext)
    private suspend fun runTests(): TestRun {
        val reporter = DeviceTestReporter(executionContext.eventSink)
        val adb = platformTools.result.packageDirectory / if (OsFamily.current.isWindows) "adb.exe" else "adb"
        return oneRunAtATime.withLock {
            Adb(adb).chooseDevice(runSettings.deviceId).runTests(
                testApp = testApp.toInstallableApp(),
                testedApp = testedApp?.toInstallableApp(),
                selection = runSettings.testFilters.toDeviceTestSelection(),
                setup = testApp.app.settings.deviceTests.toTestSetup(),
                onEvent = reporter::report,
            )
        }
    }

    private fun failTask(reason: String): Nothing =
        userReadableError("Android device tests failed for module '${module.userReadableName}'. $reason")

    class BuiltApp(val app: AndroidApp, private val build: TaskDependency<AndroidApkTask.Result>) {
        context(_: TaskGraphExecutionContext)
        fun toInstallableApp() = InstallableApp(apk = build.result.apk, applicationId = app.identity.applicationId)
    }

    class Name(compilation: Compilation) : CompilationTaskName<EmptyTaskResult>(
        compilation = compilation,
        internalName = "test",
        operationMoniker = "testing",
    )
}

private fun AndroidDeviceTestSettings.toTestSetup() =
    TestSetup(runner = runner, insideTestedApp = insideApp, processPerTest = processPerTest)
